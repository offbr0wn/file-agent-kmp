package dev.fileagent

import dev.fileagent.agent.FileAgent
import dev.fileagent.agent.Plan
import dev.fileagent.agent.PlannedAction
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** A plan the app made without the AI (Quick sort, Free up space) and a follow-up message about it. */
class AdoptPlanTest {
    private val quick = Plan(
        "Quick sort Download",
        "Sorted by type, no AI",
        listOf(
            PlannedAction.Mkdir("Download/Sorted/PDFs", "kind"),
            PlannedAction.Move("Download/a.pdf", "Download/Sorted/PDFs/a.pdf", "kind"),
            PlannedAction.Move("Download/b.pdf", "Download/Sorted/PDFs/b.pdf", "kind"),
        ),
    )

    @Test
    fun aFollowUpCanChangeAPlanTheAppMade() = runTest {
        val fs = FakeFs(listOf("Download/a.pdf", "Download/b.pdf"))
        val llm =
            ScriptedLlm(listOf(listOf("unpropose" to mapOf("path" to "Download/a.pdf"), "finish" to mapOf("summary" to "Kept a.pdf"))))
        val agent = FileAgent(llm, fs)
        val session = agent.newSession("hello")
        val note = FileAgent.adoptPlan(session, quick)
        assertTrue("Download/a.pdf -> Download/Sorted/PDFs/a.pdf" in note, note)
        val plan = agent.followUp(session, "$note\nleave a.pdf where it is")
        assertEquals(
            listOf(quick.actions[0], quick.actions[2]),
            plan.actions,
            "the AI took a.pdf out of the app's plan, the rest stays",
        )
    }

    @Test
    fun aQuestionThatChangesNothingKeepsThePlan() = runTest {
        val fs = FakeFs(listOf("Download/a.pdf", "Download/b.pdf"))
        val agent = FileAgent(ScriptedLlm(listOf(listOf("finish" to mapOf("summary" to "Two PDFs go to Sorted/PDFs")))), fs)
        val session = agent.newSession(FileAgent.planNote(quick) + "\nwhat will this do?")
        FileAgent.adoptPlan(session, quick)
        val plan = agent.run(session)
        assertEquals(quick.actions, plan.actions, "before the fix the plan came back empty and the card closed")
    }

    @Test
    fun noNoteWhenTheAiAlreadyHasThePlan() {
        val agent = FileAgent(ScriptedLlm(emptyList()), FakeFs(emptyList()))
        val session = agent.newSession("hello")
        assertTrue(FileAgent.adoptPlan(session, quick).isNotEmpty())
        assertEquals("", FileAgent.adoptPlan(session, quick), "the same plan again needs no note")
        assertEquals("", FileAgent.adoptPlan(session, null))
    }
}
