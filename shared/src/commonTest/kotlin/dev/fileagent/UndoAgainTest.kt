package dev.fileagent

import dev.fileagent.agent.Plan
import dev.fileagent.agent.PlanExecutor
import dev.fileagent.agent.PlannedAction
import dev.fileagent.agent.UndoBatch
import dev.fileagent.fs.FileSystemGateway
import dev.fileagent.fs.parentOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** An Undo that can't put everything back keeps the rest, so it can be tried again. */
class UndoAgainTest {
    /** While [off], everything on "NAS" fails, and a plain look says nothing is there, as on a real one. */
    private class OffNas(val fake: FakeFs) : FileSystemGateway by fake {
        var off = false

        private fun reach(path: String) {
            if (off && path.startsWith("NAS")) throw IllegalStateException("NAS is not answering")
        }

        override fun exists(path: String) = !(off && path.startsWith("NAS")) && fake.exists(path)

        override fun existsOrThrow(path: String): Boolean {
            reach(path)
            return fake.exists(path)
        }

        override fun move(from: String, to: String) {
            reach(from)
            reach(to)
            fake.move(from, to)
        }
    }

    private val move = PlannedAction.Move("Phone/a.jpg", "NAS/a.jpg", "")
    private val sort = PlannedAction.Move("Phone/b.pdf", "Phone/Docs/b.pdf", "")
    private val copy = PlannedAction.Copy("Phone/c.txt", "NAS/c.txt", "", made = listOf("NAS/c.txt"))
    private val batch = UndoBatch("tidy", 1, listOf(move, sort, copy))
    private val fs = OffNas(FakeFs(listOf("NAS/a.jpg", "Phone/Docs/b.pdf", "Phone/c.txt", "NAS/c.txt")))

    @Test
    fun filesOnANasThatIsOffCanBeUndoneOnceItIsBack() {
        fs.off = true
        val first = PlanExecutor(fs).undoKeeping(batch, 9)
        assertEquals(2, first.problems.size)
        assertTrue(fs.exists("Phone/b.pdf"))
        assertEquals(listOf(move, copy), first.left?.done)

        fs.off = false
        val second = PlanExecutor(fs).undoKeeping(first.left!!, 10)
        assertTrue(second.problems.isEmpty())
        assertNull(second.left)
        assertTrue(fs.exists("Phone/a.jpg"))
        assertTrue(!fs.exists("NAS/c.txt"))
    }

    @Test
    fun aFileThatIsGoneIsNotKeptForLater() {
        val gone = PlannedAction.Move("Phone/x.jpg", "Phone/Docs/x.jpg", "")
        val result = PlanExecutor(fs).undoKeeping(UndoBatch("tidy", 1, listOf(gone)), 9)
        assertEquals(1, result.problems.size)
        assertNull(result.left)
    }

    /** An empty folder can be moved too, and a move makes every folder above its target, as on a real phone. */
    private class WithFolders(val fake: FakeFs) : FileSystemGateway by fake {
        override fun move(from: String, to: String) {
            check(!fake.exists(to)) { "Already exists: $to" }
            generateSequence(parentOf(to)) { parentOf(it) }.takeWhile { it.isNotEmpty() }.forEach(fake::mkdirs)
            if (from !in fake.dirSet) return fake.move(from, to)
            fake.dirSet -= from
            fake.dirSet += to
        }
    }

    @Test
    fun aBinnedFolderComesBackThoughTheSamePlanMadeItAgain() {
        val fake = FakeFs(listOf("Phone/a.jpg"), dirs = listOf("Phone/Images"))
        val exec = PlanExecutor(WithFolders(fake))
        val steps = listOf(PlannedAction.Delete("Phone/Images", ""), PlannedAction.Move("Phone/a.jpg", "Phone/Images/2026/a.jpg", ""))
        val applied = exec.apply(Plan("clean up and sort", "", steps), 1)
        assertTrue(applied.failures.isEmpty())

        val undone = exec.undoKeeping(applied.batch, 9)
        assertEquals(emptyList(), undone.problems)
        assertNull(undone.left)
        assertTrue(fake.exists("Phone/a.jpg"))
        assertTrue(fake.exists("Phone/Images"), "the folder that was there before stays")
        assertTrue(!fake.exists("Phone/Images/2026"))
    }
}
