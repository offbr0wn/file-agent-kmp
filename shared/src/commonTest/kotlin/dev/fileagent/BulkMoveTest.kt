package dev.fileagent

import dev.fileagent.agent.FileAgent
import dev.fileagent.agent.PlannedAction
import dev.fileagent.llm.AssistantTurn
import dev.fileagent.llm.LlmClient
import dev.fileagent.llm.ToolCall
import dev.fileagent.llm.ToolSpec
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Replays tool calls whose inputs can hold lists. */
private class JsonScriptedLlm(private val turns: List<List<Pair<String, Map<String, JsonElement>>>>) : LlmClient {
    var i = 0
    val results = mutableListOf<String>()
    override suspend fun complete(system: String, messages: List<JsonObject>, tools: List<ToolSpec>): AssistantTurn {
        (messages.last()["content"] as? JsonArray)?.forEach { b ->
            ((b as? JsonObject)?.get("content") as? JsonPrimitive)?.content?.let { results += it }
        }
        val calls = turns.getOrElse(i++) { emptyList() }.mapIndexed { n, (name, args) -> ToolCall("t$i-$n", name, JsonObject(args)) }
        return AssistantTurn("", calls, JsonArray(emptyList()), "tool_use")
    }
}

private fun str(s: String) = JsonPrimitive(s)
private fun list(vararg s: String) = JsonArray(s.map(::JsonPrimitive))

class BulkMoveTest {
    private val loose = (1..120).map { "Seal/clip$it.${if (it % 2 == 0) "mp4" else "jpg"}" }

    @Test
    fun movesEveryMatchingFileInOneCall() = runTest {
        val fs = FakeFs(loose + "Seal/notes.txt")
        val llm = JsonScriptedLlm(
            listOf(
                listOf(
                    "propose_move_matching" to
                        mapOf("folder" to str("Seal"), "to_folder" to str("Seal/Videos"), "extensions" to list("mp4")),
                    "propose_move_matching" to
                        mapOf("folder" to str("Seal"), "to_folder" to str("Seal/Photos"), "extensions" to list(".JPG")),
                    "propose_move_matching" to mapOf("folder" to str("Seal"), "to_folder" to str("Seal/Other")),
                ),
                listOf("finish" to mapOf("summary" to str("Sorted Seal"))),
            ),
        )
        val actions = FileAgent(llm, fs).plan("tidy up Seal").actions
        val moves = actions.filterIsInstance<PlannedAction.Move>()
        assertEquals(121, moves.size)
        assertEquals(3, actions.filterIsInstance<PlannedAction.Mkdir>().size)
        assertEquals(60, moves.count { it.to.startsWith("Seal/Videos/") && it.to.endsWith(".mp4") })
        assertTrue(moves.any { it.from == "Seal/notes.txt" && it.to == "Seal/Other/notes.txt" })
    }

    @Test
    fun movesAListAndSkipsBadOnes() = runTest {
        val fs = FakeFs(listOf("Seal/a.pdf", "Seal/b.pdf", "Seal/Docs/b.pdf"))
        val llm = JsonScriptedLlm(
            listOf(
                listOf(
                    "propose_moves" to mapOf(
                        "paths" to list("Seal/a.pdf", "Seal/b.pdf", "Seal/missing.pdf"),
                        "to_folder" to str("Seal/Docs"),
                    ),
                ),
                listOf("finish" to mapOf("summary" to str("x"))),
            ),
        )
        val actions = FileAgent(llm, fs).plan("x").actions
        assertEquals(listOf("Seal/a.pdf"), actions.filterIsInstance<PlannedAction.Move>().map { it.from })
        val out = llm.results.first { it.startsWith("Planned") }
        assertTrue(out.contains("Planned 1 moves") && out.contains("Skipped 2"), out)
    }

    @Test
    fun defaultStepBudgetFitsLongOneByOnePlans() = runTest {
        val fs = FakeFs(loose.take(30))
        val llm = JsonScriptedLlm(
            loose.take(30).map { listOf("propose_move" to mapOf("from" to str(it), "to" to str(it.replace("Seal/", "Seal/All/")))) } +
                listOf(listOf("finish" to mapOf("summary" to str("x")))),
        )
        val plan = FileAgent(llm, fs).plan("x")
        assertEquals(30, plan.actions.filterIsInstance<PlannedAction.Move>().size)
        assertEquals("x", plan.summary)
    }
}
