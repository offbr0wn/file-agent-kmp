package dev.fileagent.app.chat

import android.app.Application
import dev.fileagent.agent.FileAgent
import dev.fileagent.agent.Plan
import dev.fileagent.agent.PlannedAction
import dev.fileagent.app.AgentRunner
import dev.fileagent.fs.FileEntry
import dev.fileagent.fs.FileSystemGateway
import dev.fileagent.llm.AssistantTurn
import dev.fileagent.llm.LlmClient
import dev.fileagent.llm.ToolCall
import dev.fileagent.llm.ToolSpec
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A plan shown without the AI (Quick sort, Free up space, Bin picked), then a message about it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class QuickPlanFollowUpTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val quick = Plan(
        "Quick sort Download",
        "Sorted by type, no AI",
        listOf(
            PlannedAction.Mkdir("Download/Sorted/PDFs", "kind"),
            PlannedAction.Move("Download/a.pdf", "Download/Sorted/PDFs/a.pdf", "kind"),
            PlannedAction.Move("Download/b.pdf", "Download/Sorted/PDFs/b.pdf", "kind"),
        ),
    )

    /** Answers every message with finish, and keeps what it was sent. */
    private class Answers(private val unpropose: String? = null) : LlmClient {
        val sent = mutableListOf<String>()
        override suspend fun complete(system: String, messages: List<JsonObject>, tools: List<ToolSpec>): AssistantTurn {
            sent += messages.last().toString()
            val calls = listOfNotNull(
                unpropose?.let { ToolCall("u", "unpropose", JsonObject(mapOf("path" to JsonPrimitive(it)))) },
                ToolCall("f", "finish", JsonObject(mapOf("summary" to JsonPrimitive("ok")))),
            )
            return AssistantTurn("", calls, JsonArray(emptyList()), "tool_use")
        }
    }

    private fun runner(llm: LlmClient) = AgentRunner(
        newAgent = { FileAgent(llm, NoFiles) },
        store = ChatStore(tmp.newFolder("chats")),
        defaultPlaces = { listOf("Download") },
        onPlacesChosen = {},
    )

    private fun AgentRunner.waitIdle() = runBlocking { withTimeout(10_000) { state.first { !it.busy } } }

    @Test
    fun aQuestionAboutAQuickSortKeepsItsPlan() {
        val llm = Answers()
        val r = runner(llm)
        r.showQuickPlan(quick.request, quick)
        assertTrue(r.send("what will this do?"))
        r.waitIdle()
        val st = r.state.value
        assertEquals("the plan is still waiting for Apply", quick.actions, st.plan?.actions)
        assertEquals(ChatStatus.Pending, st.items.last { it.kind == ChatKind.Plan }.status)
        assertTrue("the AI was told about the plan: ${llm.sent}", llm.sent.first().contains("Download/a.pdf"))
    }

    @Test
    fun aFollowUpCanChangeAQuickSort() {
        val r = runner(Answers(unpropose = "Download/a.pdf"))
        r.showQuickPlan(quick.request, quick)
        r.send("leave a.pdf")
        r.waitIdle()
        assertEquals(listOf(quick.actions[0], quick.actions[2]), r.state.value.plan?.actions)
    }

    @Test
    fun aNewQuickPlanClosesTheOneWaiting() {
        val r = runner(Answers())
        r.showQuickPlan(quick.request, quick)
        val bin = Plan("Move 1 picked file to the bin", "1 picked file to the bin", listOf(PlannedAction.Delete("Download/b.pdf", "You picked it")))
        r.showQuickPlan(bin.request, bin)
        val cards = r.state.value.items.filter { it.kind == ChatKind.Plan }
        assertEquals(listOf(ChatStatus.Discarded, ChatStatus.Pending), cards.map { it.status })
        assertEquals(bin, r.state.value.plan)
    }

    @Test
    fun theAiHearsAboutAQuickSortThatFoundNothing() {
        val llm = Answers()
        val r = runner(llm)
        r.showQuickPlan("Quick sort Download", Plan("Quick sort Download", "", emptyList()), "Download is already tidy.\n::choices Tidy inside the folders | Show folder sizes")
        r.send("yes")
        r.waitIdle()
        val first = llm.sent.first()
        assertTrue(first, first.contains("Quick sort Download"))
        assertTrue(first, first.contains("Download is already tidy."))
        assertTrue(first, first.contains("offered: Tidy inside the folders | Show folder sizes."))
        assertTrue(first, first.contains("only folder is Download"))
        assertEquals("the chat shows only what the user typed", "yes", r.state.value.items.last { it.kind == ChatKind.User }.text)

        // The next message doesn't repeat what the AI has now seen.
        r.send("thanks")
        r.waitIdle()
        assertTrue(llm.sent.last(), !llm.sent.last().contains("In the app since your last reply"))
    }

    @Test
    fun whatTheAiHasSeenSurvivesReopeningTheChat() {
        val store = ChatStore(tmp.newFolder("saved"))
        val llm = Answers()
        fun open() = AgentRunner(newAgent = { FileAgent(llm, NoFiles) }, store = store, defaultPlaces = { listOf("Download") }, onPlacesChosen = {})
        val first = open()
        first.send("hello")
        first.waitIdle()
        val id = first.state.value.chatId!!
        first.addNote("Moved 3 files")
        // Saving runs on another thread: wait until the note and the AI's place in the chat are on disk.
        runBlocking {
            withTimeout(10_000) {
                while (store.load(id)?.let { c -> c.aiSeen != null && c.items.any { it.kind == ChatKind.Note } } != true) kotlinx.coroutines.delay(20)
            }
        }
        val again = open()
        again.openChat(id)
        again.send("ok")
        again.waitIdle()
        assertTrue(llm.sent.last(), llm.sent.last().contains("Note in the chat: Moved 3 files"))
        assertTrue(llm.sent.last(), !llm.sent.last().contains("The user tapped: \"hello\""))
    }

    private object NoFiles : FileSystemGateway {
        override val root = "/"
        override fun list(path: String) = emptyList<FileEntry>()
        override fun info(path: String): FileEntry? = null
        override fun exists(path: String) = false
        override fun mkdirs(path: String) = Unit
        override fun move(from: String, to: String) = Unit
    }
}
