package dev.fileagent

import dev.fileagent.agent.FileAgent
import dev.fileagent.agent.Plan
import dev.fileagent.agent.PlannedAction
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** "Don't add anything to the bin, just sort it into folders", said about a plan that already bins files. */
class UnproposeTest {
    private val loose = listOf("Downloads/a.pdf", "Downloads/a (1).pdf", "Downloads/app.dmg", "Downloads/b.jpg")
    private val old = (1..1780).map { "Downloads/Old/copy $it.jpg" }
    private val fs = FakeFs(loose + old, dirs = listOf("Downloads/Empty"))
    private val waiting = Plan(
        "tidy up",
        "Clean and sort",
        listOf(PlannedAction.Mkdir("Downloads/Images", "Folder for moved files")) +
            PlannedAction.Move("Downloads/b.jpg", "Downloads/Images/b.jpg", "") +
            (old + "Downloads/a (1).pdf" + "Downloads/app.dmg" + "Downloads/Empty").map { PlannedAction.Delete(it, "") },
    )
    private val done = "finish" to mapOf("summary" to "Sorted")

    /** The plan after one message, and everything the AI was told on the way. */
    private suspend fun after(vararg calls: Pair<String, Map<String, String>>): Pair<Plan, String> {
        val agent = FileAgent(ScriptedLlm(listOf(calls.toList() + done)), fs)
        val session = agent.newSession("hello")
        FileAgent.adoptPlan(session, waiting)
        return agent.followUp(session, "dont add anything to the bin just sort it into folders") to session.messages.toString()
    }

    private fun Plan.deletes() = actions.filterIsInstance<PlannedAction.Delete>().map { it.path }
    private fun Plan.moves() = actions.filterIsInstance<PlannedAction.Move>().map { it.from }.toSet()

    @Test
    fun oneCallEmptiesTheBinAndTheFilesGetSorted() = runTest {
        val (plan, told) = after("unpropose" to mapOf("kind" to "bin"), "propose_sort_by_type" to mapOf("folder" to "Downloads"))
        assertEquals(emptyList(), plan.deletes())
        assertEquals(loose.toSet(), plan.moves(), "files that were going to the bin are sorted too")
        assertTrue("The plan has 1783 to the bin, 1 moves, 1 new folders." in told, "the AI knows what is in the plan")
    }

    @Test
    fun theBinFolderOnTheCardMeansEverythingInIt() = runTest {
        assertEquals(emptyList(), after("unpropose" to mapOf("path" to "Downloads/FileAgent Bin")).first.deletes())
    }

    @Test
    fun aGroupCanBeNarrowedDown() = runTest {
        assertEquals(
            listOf("Downloads/a (1).pdf", "Downloads/app.dmg", "Downloads/Empty"),
            after("unpropose" to mapOf("kind" to "bin", "folder" to "Downloads/Old")).first.deletes(),
        )
        val noPdfs = after("unpropose" to mapOf("extensions" to "pdf")).first
        assertEquals(waiting.actions.size - 1, noPdfs.actions.size)
    }

    @Test
    fun aFolderOnlyTheMovesNeededGoesToo() = runTest {
        assertEquals(waiting.actions.drop(2), after("unpropose" to mapOf("kind" to "moves")).first.actions)
    }

    @Test
    fun askingForNothingTakesNothingOut() = runTest {
        val (plan, told) = after("unpropose" to emptyMap(), "unpropose" to mapOf("kind" to "sideways"))
        assertEquals(waiting.actions, plan.actions)
        assertTrue("Say what to take out" in told && "Unknown kind sideways" in told)
    }

    @Test
    fun aFileIsNeverBothBinnedAndMoved() = runTest {
        val (plan, told) = after(
            "propose_move" to mapOf("from" to "Downloads/app.dmg", "to" to "Downloads/Installers/app.dmg"),
            "propose_sort_by_type" to mapOf("folder" to "Downloads"),
        )
        assertEquals(setOf("Downloads/a.pdf", "Downloads/b.jpg"), plan.moves())
        assertTrue("call unpropose with kind=bin" in told, "the AI hears which files the sort left out")
    }
}
