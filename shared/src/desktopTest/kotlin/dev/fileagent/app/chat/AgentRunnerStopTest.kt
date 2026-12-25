package dev.fileagent.app.chat

import dev.fileagent.agent.FileAgent
import dev.fileagent.agent.Plan
import dev.fileagent.agent.PlannedAction
import dev.fileagent.fs.FileEntry
import dev.fileagent.fs.FileSystemGateway
import dev.fileagent.llm.AssistantTurn
import dev.fileagent.llm.LlmClient
import dev.fileagent.llm.ToolCall
import dev.fileagent.llm.ToolSpec
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AgentRunnerStopTest {
    /** Looks in a folder, then thinks forever. After a stop it answers at once. */
    private class Slow : LlmClient {
        val sent = mutableListOf<List<JsonObject>>()
        val thinking = CompletableDeferred<Unit>()
        override suspend fun complete(system: String, messages: List<JsonObject>, tools: List<ToolSpec>): AssistantTurn {
            sent += messages.toList()
            if (sent.size == 1) {
                val call = buildJsonObject {
                    put("type", "tool_use")
                    put("id", "l1")
                    put("name", "list_dir")
                    put("input", buildJsonObject { put("path", "Downloads") })
                }
                val args = JsonObject(mapOf("path" to JsonPrimitive("Downloads")))
                return AssistantTurn("", listOf(ToolCall("l1", "list_dir", args)), JsonArray(listOf(call)), "tool_use")
            }
            if (sent.size == 2) {
                thinking.complete(Unit)
                awaitCancellation()
            }
            val done = ToolCall("f", "finish", JsonObject(mapOf("summary" to JsonPrimitive("ok"))))
            return AssistantTurn("", listOf(done), JsonArray(emptyList()), "tool_use")
        }
    }

    private fun AgentRunner.waitFor(what: (RunState) -> Boolean) = runBlocking { withTimeout(10_000) { state.first(what) } }

    private fun runner(llm: LlmClient, store: ChatStore = ChatStore(Files.createTempDirectory("chats").toFile())) = AgentRunner(
        newAgent = { FileAgent(llm, NoFiles) },
        store = store,
        defaultPlaces = { listOf("Downloads") },
        onPlacesChosen = {},
    )

    @Test
    fun stoppingEndsTheAnswerWithoutAnErrorAndTheChatGoesOn() {
        val llm = Slow()
        val r = runner(llm)
        r.send("what is in here", lookingAt = "Downloads/Work")
        runBlocking { withTimeout(10_000) { llm.thinking.await() } }
        r.stop()
        val stopped = r.waitFor { !it.busy }
        assertEquals(null, stopped.error)
        assertFalse(stopped.items.any { it.kind == ChatKind.Error }, "${stopped.items}")
        assertEquals(ChatStatus.Failed, stopped.items.last { it.kind == ChatKind.Activity }.status)
        assertTrue("Downloads/Work open beside the chat" in llm.sent.first().toString())

        assertTrue(r.send("try again"))
        r.waitFor { !it.busy }
        assertEquals("ok", r.state.value.items.last { it.kind == ChatKind.Assistant }.text)
        val last = llm.sent.last()
        assertTrue("stopped you" in last.toString())
        assertEquals("user", (last.last()["role"] as JsonPrimitive).content)
        val roles = last.map { (it["role"] as JsonPrimitive).content }
        assertTrue(roles.zipWithNext().none { (a, b) -> a == b }, "the AI needs turns to alternate: $roles")
    }

    @Test
    fun stoppingWhenNothingIsHappeningDoesNothing() {
        val r = runner(Slow())
        r.stop()
        assertFalse(r.state.value.busy)
    }

    @Test
    fun closingTheAppWhileTheAiAnswersKeepsTheQuestion() {
        val llm = Slow()
        val folder = Files.createTempDirectory("chats").toFile()
        val r = runner(llm, ChatStore(folder))
        r.send("what is in here")
        runBlocking {
            withTimeout(10_000) {
                llm.thinking.await()
                assertTrue(ChatStore(folder).list().isEmpty(), "a chat is only saved once it is answered")
                r.close()
            }
        }
        // As the app finds it when it opens again.
        val chat = ChatStore(folder).let { it.load(it.list().single().id)!! }
        assertEquals("what is in here", chat.items.first { it.kind == ChatKind.User }.text)
        assertFalse(chat.items.any { it.status == ChatStatus.Running }, "${chat.items}")
    }

    @Test
    fun closingWaitsForANoteToBeSaved() {
        val folder = Files.createTempDirectory("chats").toFile()
        val r = runner(Slow(), ChatStore(folder))
        r.showQuickPlan("Quick sort", Plan("Quick sort", "", emptyList()))
        r.planDone(ChatStatus.Applied, "Moved 2 files")
        runBlocking { withTimeout(10_000) { r.close() } }
        val chat = ChatStore(folder).let { it.load(it.list().single().id)!! }
        assertEquals("Moved 2 files", chat.items.last().text)
    }

    /**
     * Each change is saved on a thread of its own. Saving a long plan takes longer than saving the
     * chat once it is carried out, and that older save must not end up on top.
     */
    @Test
    fun aSlowOlderSaveNeverReplacesANewerOne() {
        val moves = List(5_000) { PlannedAction.Move("Downloads/$it.pdf", "Downloads/Sorted/$it.pdf", "Quick sort") }
        repeat(10) { round ->
            val folder = Files.createTempDirectory("chats").toFile()
            val r = runner(Slow(), ChatStore(folder))
            r.showQuickPlan("Quick sort", Plan("Quick sort", "Sorted by type", moves))
            Thread.sleep(2) // the first save has begun, and is still busy with the plan
            r.planDone(ChatStatus.Applied, "Moved 5000 files")
            runBlocking { withTimeout(10_000) { r.close() } }
            val chat = ChatStore(folder).let { it.load(it.list().single().id)!! }
            assertEquals("Moved 5000 files", chat.items.last().text, "round $round")
            assertEquals(null, chat.pendingPlan)
            folder.deleteRecursively()
        }
    }

    /** Ends every message with finish and this summary, and no other words. */
    private class OnlyFinishes : LlmClient {
        override suspend fun complete(system: String, messages: List<JsonObject>, tools: List<ToolSpec>): AssistantTurn {
            val done = ToolCall("f", "finish", JsonObject(mapOf("summary" to JsonPrimitive("There are 40 photos"))))
            return AssistantTurn("", listOf(done), JsonArray(emptyList()), "tool_use")
        }
    }

    @Test
    fun anAnswerWhileAPlanWaitsShowsUnderTheQuestionAndLeavesTheCardAlone() {
        val r = runner(OnlyFinishes())
        val move = PlannedAction.Move("Downloads/a.pdf", "Downloads/Sorted/a.pdf", "")
        r.showQuickPlan("Quick sort", Plan("Quick sort", "Sorted 1 file", listOf(move)))
        assertTrue(r.send("how many photos are there?"))
        val st = r.waitFor { !it.busy }
        assertEquals(ChatKind.Assistant to "There are 40 photos", st.items.last().let { it.kind to it.text })
        assertEquals("Sorted 1 file", st.items.single { it.kind == ChatKind.Plan }.text)
        assertEquals(listOf(move), st.plan?.actions)
    }

    private object NoFiles : FileSystemGateway {
        override val root = "/"
        override fun list(path: String) = emptyList<FileEntry>()
        override fun info(path: String): FileEntry? = null
        override fun exists(path: String) = path == "Downloads"
        override fun mkdirs(path: String) = Unit
        override fun move(from: String, to: String) = Unit
    }
}
