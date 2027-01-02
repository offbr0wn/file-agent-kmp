package dev.fileagent.desktop.data

import dev.fileagent.agent.Plan
import dev.fileagent.agent.PlanExecutor
import dev.fileagent.agent.PlannedAction.Delete
import dev.fileagent.agent.PlannedAction.Move
import dev.fileagent.app.data.HistoryUndo
import dev.fileagent.app.data.UndoHistory
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.builtins.ListSerializer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class UndoneTest {
    @get:Rule val tmp = TemporaryFolder()
    private val downloads by lazy { tmp.newFolder("Downloads") }
    private val places by lazy {
        PlacesRepository(JsonFile(File(tmp.root, "places.json"), ListSerializer(Place.serializer()), emptyList()))
    }

    @Before
    fun setUp() {
        places.save(listOf(Place("Downloads", downloads.path, PlaceKind.Downloads)))
        listOf("1.txt", "2.txt", "3.txt").forEach { File(downloads, it).writeText(it) }
    }

    private fun apply(vararg moves: Pair<String, String>) = PlanExecutor(places.fileSystem()).apply(
        Plan("renumber", "", moves.map { (from, to) -> Move("Downloads/$from", "Downloads/$to", "") }),
        1L,
    ).batch

    private fun text(name: String) = File(downloads, name).readText()

    @Test
    fun namesHandedOnToTheNextFileAllGoBack() {
        // Making room for a new first file: after Undo, 2.txt and 3.txt exist again, as the files they were.
        val batch = apply("3.txt" to "4.txt", "2.txt" to "3.txt", "1.txt" to "2.txt")
        assertEquals("1.txt", text("2.txt"))

        val undone = undoFiles(places, batch)
        assertEquals(3, undone.back)
        assertNull("nothing is left to undo", undone.left)
        listOf("1.txt", "2.txt", "3.txt").forEach { assertEquals(it, text(it)) }
        assertFalse(File(downloads, "4.txt").exists())
    }

    @Test
    fun whatCannotGoBackCanBeTriedAgain() {
        val batch = apply("1.txt" to "Sorted/1.txt", "2.txt" to "Sorted/2.txt")
        File(downloads, "1.txt").writeText("a new one")

        val first = undoFiles(places, batch)
        assertEquals(1, first.back)
        assertEquals(listOf("Downloads/Sorted/1.txt"), first.left!!.done.map { (it as Move).to })
        assertEquals("a new one", text("1.txt"))

        File(downloads, "1.txt").delete()
        val second = undoFiles(places, first.left)
        assertEquals(1, second.back)
        assertNull(second.left)
        assertFalse("the folder it made goes too", File(downloads, "Sorted").exists())
    }

    @Test
    fun aBinnedFolderComesBackThoughTheSamePlanMadeItAgain() {
        val images = File(downloads, "Images").apply { mkdirs() }
        val steps = listOf(Delete("Downloads/Images", ""), Move("Downloads/1.txt", "Downloads/Images/1.txt", ""))
        val batch = PlanExecutor(places.fileSystem()).apply(Plan("clean up and sort", "", steps), 1L).batch
        assertTrue(File(images, "1.txt").isFile)

        val undone = undoFiles(places, batch)
        assertEquals(2, undone.back)
        assertNull(undone.left)
        assertTrue(File(downloads, "1.txt").isFile)
        assertTrue("the folder that was there before stays", images.isDirectory)
    }

    @Test
    fun aFileThatIsGoneIsNotCountedAndNotTriedAgain() {
        val batch = apply("1.txt" to "Sorted/1.txt", "2.txt" to "Sorted/2.txt")
        File(downloads, "Sorted/1.txt").delete()
        val undone = undoFiles(places, batch)
        assertEquals(1, undone.back)
        assertNull(undone.left)
        assertTrue(File(downloads, "2.txt").isFile)
    }

    @Test
    fun undoTypedInTheChatKeepsWhatIsStuckToo() {
        val history = UndoHistory({ emptyList() }, {})
        val batch = apply("1.txt" to "Sorted/1.txt", "2.txt" to "Sorted/2.txt")
        history.add(batch)
        File(downloads, "1.txt").writeText("a new one")

        val said = runBlocking { HistoryUndo(history) { undoTyped(places, history, it) }.undoLast() }
        assertTrue(said, "1 could not be put back" in said)
        assertEquals(listOf("Downloads/Sorted/1.txt"), history.last!!.done.map { (it as Move).to })
    }
}
