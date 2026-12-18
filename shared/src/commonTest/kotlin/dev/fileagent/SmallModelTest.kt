package dev.fileagent

import dev.fileagent.agent.AgentEvent
import dev.fileagent.agent.FileAgent
import dev.fileagent.agent.NoReplyException
import dev.fileagent.llm.AssistantTurn
import dev.fileagent.llm.LlmClient
import dev.fileagent.llm.ToolSpec
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Answers with fixed text replies and keeps what it was sent. */
private class TextLlm(private val replies: List<String>) : LlmClient {
    val systems = mutableListOf<String>()
    val sent = mutableListOf<List<JsonObject>>()
    val toolNames = mutableListOf<List<String>>()
    private var i = 0
    override suspend fun complete(system: String, messages: List<JsonObject>, tools: List<ToolSpec>): AssistantTurn {
        systems += system
        sent += messages.toList()
        toolNames += tools.map { it.name }
        val text = replies.getOrElse(i++) { "" }
        val raw = if (text.isBlank()) {
            JsonArray(emptyList())
        } else {
            JsonArray(
                listOf(
                    buildJsonObject {
                        put("type", "text")
                        put("text", text)
                    },
                ),
            )
        }
        return AssistantTurn(text, emptyList(), raw, "end_turn")
    }
}

/** The on-phone model echoed its instructions ("I will follow those instructions") or replied with nothing. */
class SmallModelTest {
    private val fs = FakeFs(listOf("Download/a.zip"))

    private fun lastUserText(messages: List<JsonObject>): String = when (val c = messages.last()["content"]) {
        is JsonPrimitive -> c.content
        is JsonArray -> c.mapNotNull { (it as? JsonObject)?.get("text") as? JsonPrimitive }.joinToString("\n") { it.content }
        else -> ""
    }

    @Test
    fun echoIsAskedAgainAndNotShown() = runTest {
        val llm = TextLlm(listOf("I understand. I will use the tools as you instructed.", "Download has 1 zip you could delete."))
        val replies = mutableListOf<String>()
        val plan = FileAgent(llm, fs, small = true).plan("what can you clean up") { if (it is AgentEvent.Thinking) replies += it.text }
        assertEquals(listOf("Download has 1 zip you could delete."), replies)
        assertEquals("Download has 1 zip you could delete.", plan.summary)
        assertTrue("what can you clean up" in lastUserText(llm.sent[1]))
    }

    @Test
    fun noAnswerTwiceIsAnError() = runTest {
        val llm = TextLlm(listOf("Okay. I will follow those instructions.", ""))
        assertFailsWith<NoReplyException> { FileAgent(llm, fs, small = true).plan("what can you clean up") }
    }

    @Test
    fun followUpSendsTheUsersWordsOnly() = runTest {
        val llm = TextLlm(listOf("Hi! I sort and clean files.", "Download has 1 zip."))
        val agent = FileAgent(llm, fs, small = true)
        val session = agent.newSession("hi")
        agent.run(session)
        agent.followUp(session, "okay then tell me")
        assertEquals("okay then tell me", lastUserText(llm.sent[1]))
    }

    @Test
    fun smallModelGetsShortInstructionsAndFewerTools() = runTest {
        val llm = TextLlm(listOf("Hi!"))
        FileAgent(llm, fs, small = true).plan("hi")
        assertTrue(llm.systems[0].length < FileAgent.SYSTEM_PROMPT.length / 3)
        assertTrue("list_dir" in llm.toolNames[0] && "finish" in llm.toolNames[0])
        assertFalse("look_at" in llm.toolNames[0])
    }

    @Test
    fun bigModelsKeepTheirPromptAndTools() = runTest {
        val llm = TextLlm(listOf("Hi!"))
        FileAgent(llm, fs).plan("hi")
        assertEquals(FileAgent.TOOLS.size, llm.toolNames[0].size)
    }

    @Test
    fun aReplyThatDrawsNothingIsNotABubble() = runTest {
        val llm = TextLlm(listOf("::stat", "::stat"))
        val replies = mutableListOf<String>()
        // Nothing the user could read, even after asking again, is a plain "didn't answer" error.
        assertFailsWith<NoReplyException> {
            FileAgent(llm, fs).plan("hi") { if (it is AgentEvent.Thinking && !it.text.startsWith("(model")) replies += it.text }
        }
        assertTrue(replies.isEmpty())
    }

    @Test
    fun echoCheck() {
        assertTrue(FileAgent.isEcho("Okay. I will follow those instructions."))
        assertTrue(FileAgent.isEcho("I understand. I will use the tools as you instructed."))
        assertFalse(FileAgent.isEcho("Download has 3 old installers, 1.2 GB."))
        assertEquals("", FileAgent.visibleText("::choices\n**"))
        assertEquals("4.2 GB in 4 files", FileAgent.visibleText("::stat 4.2 GB | in 4 files").replace("  ", " "))
    }
}
