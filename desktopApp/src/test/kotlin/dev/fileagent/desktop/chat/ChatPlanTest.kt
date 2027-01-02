package dev.fileagent.desktop.chat

import dev.fileagent.agent.ExecutionResult
import dev.fileagent.agent.Plan
import dev.fileagent.agent.PlannedAction
import dev.fileagent.agent.UndoBatch
import dev.fileagent.agent.keeping
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatPlanTest {
    private fun move(from: String, to: String) = PlannedAction.Move(from, to, "")
    private fun of(vararg actions: PlannedAction) = ChatPlan.of(Plan("", "", actions.toList())) { null }

    @Test
    fun aNewFolderIsPartOfWhatGoesInIt() {
        val plan = of(PlannedAction.Mkdir("D/Work", ""), move("D/a.pdf", "D/Work/a.pdf"))
        assertEquals(listOf(1), plan.rows.map { it.index })
        assertEquals(setOf("D/Work"), plan.newFolders)
        assertEquals("D/Work", plan.rows.single().folder)
        assertEquals(PlanKind.Move, plan.kind)
    }

    @Test
    fun namesWhatKindOfPlanItIs() {
        assertEquals(PlanKind.Rename, of(move("D/a.pdf", "D/b.pdf")).kind)
        assertEquals(PlanKind.NewFolder, of(PlannedAction.Mkdir("D/Work", "")).kind)
        assertEquals(PlanKind.Bin, of(PlannedAction.Delete("D/a.pdf", "")).kind)
        assertEquals(PlanKind.Mixed, of(move("D/a.pdf", "D/b.pdf"), PlannedAction.Delete("D/c.pdf", "")).kind)
        assertFalse(of(*Array(4) { move("D/$it", "D/W/$it") }).isLong)
        assertTrue(of(*Array(5) { move("D/$it", "D/W/$it") }).isLong)
    }

    @Test
    fun foldersLeftWithNothingInThemAreNotMade() {
        val plan = Plan(
            "",
            "",
            listOf(
                PlannedAction.Mkdir("D/A", ""),
                PlannedAction.Mkdir("D/B", ""),
                move("D/1", "D/A/1"),
                move("D/2", "D/B/2"),
            ),
        )
        assertEquals(listOf(plan.actions[1], plan.actions[3]), plan.keeping(setOf(3)).actions)
        assertEquals("a folder's own tick doesn't count", listOf(plan.actions[1], plan.actions[3]), plan.keeping(setOf(0, 1, 3)).actions)
        assertTrue(plan.keeping(emptySet()).actions.isEmpty())
    }

    @Test
    fun aPlanOfOnlyFoldersMakesTheTickedOnes() {
        val plan = Plan("", "", listOf(PlannedAction.Mkdir("D/A", ""), PlannedAction.Mkdir("D/B", "")))
        assertEquals(listOf(plan.actions[0]), plan.keeping(setOf(0)).actions)
    }

    @Test
    fun findsTheFileAStepIsAbout() {
        assertEquals("Downloads/a b.pdf", pathIn("Watched Downloads/a b.pdf"))
        assertEquals("Downloads/a.pdf", pathIn("Planned: Downloads/a.pdf → Downloads/Work/a.pdf"))
        assertNull(pathIn("Looked at Downloads"))
        assertNull(pathIn("Planned: New folder"))
    }

    @Test
    fun saysWhatHappened() {
        fun said(vararg done: PlannedAction, failed: List<Pair<PlannedAction, String>> = emptyList()) =
            ChatNotes.applied(ExecutionResult(UndoBatch("", 1, done.toList()), failed, 0))
        assertEquals("Moved 1 file", said(PlannedAction.Mkdir("D/A", ""), move("D/1", "D/A/1")))
        assertEquals("Moved 1 file, renamed 1 file", said(move("D/1", "D/A/1"), move("D/2", "D/3")))
        assertEquals("Made 1 folder", said(PlannedAction.Mkdir("D/A", "")))
        assertEquals("Nothing changed. It may be open in another app.", said(failed = listOf(move("D/1", "D/A/1") to "locked")))
        assertEquals("Looked inside a.jpg, b.jpg", ChatNotes.step("Watched D/a.jpg, D/b.jpg"))
    }
}
