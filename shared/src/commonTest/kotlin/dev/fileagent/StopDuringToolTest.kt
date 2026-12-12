package dev.fileagent

import dev.fileagent.agent.AgentEvent
import dev.fileagent.agent.FileAgent
import dev.fileagent.agent.UndoAccess
import dev.fileagent.llm.AssistantTurn
import dev.fileagent.llm.LlmClient
import dev.fileagent.llm.ToolCall
import dev.fileagent.llm.ToolSpec
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** First turn: undo, then plan a folder. Any later turn just answers. Counts how often it is asked. */
private class UndoThenMkdirLlm : LlmClient {
    var calls = 0
    override suspend fun complete(system: String, messages: List<JsonObject>, tools: List<ToolSpec>): AssistantTurn {
        if (calls++ > 0) return AssistantTurn("Done", emptyList(), JsonArray(emptyList()), "end_turn")
        val undo = ToolCall("u1", "undo_last_change", JsonObject(emptyMap()))
        val mkdir = ToolCall("m1", "propose_mkdir", JsonObject(mapOf("path" to JsonPrimitive("Download/New"))))
        return AssistantTurn("", listOf(undo, mkdir), JsonArray(emptyList()), "tool_use")
    }
}

/** Undo that is stopped part way, as when the user taps Stop or leaves the chat. */
private object StoppedUndo : UndoAccess {
    override suspend fun undoLast(): String = throw CancellationException("Stopped by the user")
}

class StopDuringToolTest {
    @Test
    fun aStopDuringAToolEndsTheRunInsteadOfCarryingOn() = runTest {
        val llm = UndoThenMkdirLlm()
        val events = mutableListOf<AgentEvent>()
        val agent = FileAgent(llm, FakeFs(listOf("Download/a.txt")), undo = StoppedUndo)
        assertFailsWith<CancellationException> {
            agent.run(agent.newSession("undo that")) { events += it }
        }
        assertEquals(1, llm.calls, "the AI is not asked again after a stop")
        assertTrue(events.none { it is AgentEvent.Rejected }, "a stop isn't shown as a failed step: $events")
        assertTrue(events.none { it is AgentEvent.Proposed }, "nothing more is planned after a stop: $events")
    }
}
