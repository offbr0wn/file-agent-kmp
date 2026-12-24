package dev.fileagent

import dev.fileagent.agent.FileAgent
import dev.fileagent.agent.NoReplyException
import dev.fileagent.agent.Plan
import dev.fileagent.agent.PlannedAction
import dev.fileagent.llm.AssistantTurn
import dev.fileagent.llm.LlmClient
import dev.fileagent.llm.ToolCall
import dev.fileagent.llm.ToolSpec
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** A message sent while a plan waits for Apply must be answered, or say why it wasn't. */
class WaitingPlanTest {
    private val waiting = Plan("Quick sort", "Sorted 1 file", listOf(PlannedAction.Move("Download/a.pdf", "Download/Sorted/a.pdf", "")))
    private val fs = FakeFs(listOf("Download/a.pdf", "Download/b.pdf"))

    /** One step per call: finish with this summary, move a file, say nothing (null), or fail. */
    private class Steps(private val steps: List<() -> AssistantTurn>) : LlmClient {
        var i = 0
        override suspend fun complete(system: String, messages: List<JsonObject>, tools: List<ToolSpec>): AssistantTurn =
            steps.getOrElse(i++) { steps.last() }()
    }

    private fun call(name: String, vararg args: Pair<String, String>): () -> AssistantTurn = {
        val input = JsonObject(args.associate { (k, v) -> k to JsonPrimitive(v) })
        AssistantTurn("", listOf(ToolCall("t", name, input)), JsonArray(emptyList()), "tool_use")
    }

    private val silence: () -> AssistantTurn = { AssistantTurn("", emptyList(), JsonArray(emptyList()), "end_turn") }
    private val offline: () -> AssistantTurn = { throw IllegalStateException("No connection") }

    private fun withPlan(agent: FileAgent) = agent.newSession("hello").also { FileAgent.adoptPlan(it, waiting) }

    @Test
    fun anErrorIsNotHiddenByAPlanThatWasAlreadyWaiting() = runTest {
        val agent = FileAgent(Steps(listOf(offline)), fs)
        val failed = assertFailsWith<IllegalStateException> { agent.followUp(withPlan(agent), "how big is b.pdf?") }
        assertEquals("No connection", failed.message)
    }

    @Test
    fun whatThisMessageAddedToThePlanIsKeptWhenTheConnectionDrops() = runTest {
        val agent = FileAgent(Steps(listOf(call("propose_delete", "path" to "Download/b.pdf"), offline)), fs)
        val plan = agent.followUp(withPlan(agent), "and bin b.pdf")
        assertEquals(2, plan.actions.size)
        assertTrue(plan.summary.startsWith("Stopped early"))
    }

    @Test
    fun silenceWithAPlanWaitingIsAskedAgainThenAnError() = runTest {
        val llm = Steps(listOf(silence))
        val agent = FileAgent(llm, fs)
        assertFailsWith<NoReplyException> { agent.followUp(withPlan(agent), "how big is b.pdf?") }
        assertEquals(2, llm.i)
    }

    @Test
    fun theAnswerToAnEarlierQuestionIsNotGivenAgain() = runTest {
        val agent = FileAgent(Steps(listOf(call("finish", "summary" to "There are 2 PDFs"), silence)), fs)
        val session = agent.newSession("how many PDFs?")
        assertEquals("There are 2 PDFs", agent.run(session).summary)
        assertFailsWith<NoReplyException> { agent.followUp(session, "which is the biggest?") }
    }
}
