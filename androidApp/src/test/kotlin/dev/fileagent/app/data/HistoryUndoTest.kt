package dev.fileagent.app.data

import dev.fileagent.agent.PlannedAction
import dev.fileagent.agent.UndoBatch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryUndoTest {
    private val sort = UndoBatch(
        "Quick sort Download",
        1,
        listOf(
            PlannedAction.Mkdir("Download/Sorted", "folder"),
            PlannedAction.Move("Download/a.pdf", "Download/Sorted/a.pdf", "pdf"),
            PlannedAction.Move("Download/b.jpg", "Download/Sorted/b.jpg", "image"),
        ),
    )
    private val older = UndoBatch("Tidy", 0, listOf(PlannedAction.Move("Download/c", "Download/Old/c", "old")))

    @Test fun `typed undo puts back the newest change, the same one the button would`() = runTest {
        val history = UndoHistory({ listOf(older, sort) }, {})
        val putBack = mutableListOf<UndoBatch>()
        val undo = HistoryUndo(history) {
            putBack += it
            emptyList()
        }
        val reply = undo.undoLast()
        assertEquals(listOf(sort), putBack)
        assertEquals(listOf(older), history.batches.value)
        assertTrue(reply, "Quick sort Download" in reply && "2 files" in reply)

        undo.undoLast() // asking again goes one further back
        assertEquals(listOf(sort, older), putBack)
        assertTrue(history.batches.value.isEmpty())
    }

    @Test fun `says so when there is nothing to undo`() = runTest {
        val undo = HistoryUndo(UndoHistory({ emptyList() }, {})) { error("must not run") }
        assertTrue(undo.undoLast().startsWith("Nothing to undo"))
    }

    @Test fun `a full phone can not stop a change from being undone`() {
        val history = UndoHistory({ listOf(older) }, { throw java.io.IOException("No space left on device") })
        history.add(sort)
        assertEquals(listOf(older, sort), history.batches.value)
        assertEquals(sort, history.take(sort.appliedAtMillis))
        assertEquals(listOf(older), history.batches.value)
    }

    @Test fun `reports files that could not be put back`() = runTest {
        val undo = HistoryUndo(UndoHistory({ listOf(sort) }, {})) { listOf("Download/a.pdf: already exists") }
        assertTrue(undo.undoLast().contains("1 could not be put back"))
    }
}
