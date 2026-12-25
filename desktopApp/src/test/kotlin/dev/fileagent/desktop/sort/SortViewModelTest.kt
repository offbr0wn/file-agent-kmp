package dev.fileagent.desktop.sort

import dev.fileagent.agent.UndoBatch
import dev.fileagent.app.data.UndoHistory
import dev.fileagent.desktop.data.JsonFile
import dev.fileagent.desktop.data.Place
import dev.fileagent.desktop.data.PlaceKind
import dev.fileagent.desktop.data.PlacesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.builtins.ListSerializer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Quick sort from the card to Undo, on real files. */
@OptIn(ExperimentalCoroutinesApi::class)
class SortViewModelTest {
    @get:Rule val tmp = TemporaryFolder()
    private val io = StandardTestDispatcher()
    private val downloads by lazy { tmp.newFolder("Downloads") }
    private val undoFile by lazy { JsonFile(File(tmp.root, "undo.json"), ListSerializer(UndoBatch.serializer()), emptyList()) }

    @Before
    fun setUp() {
        Dispatchers.setMain(io)
        listOf("a.jpg", "b.png", "cv.pdf", "setup.exe").forEach { File(downloads, it).writeText(it) }
        File(downloads, "Trips").mkdir()
    }

    @After fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.model(): SortViewModel {
        val places = PlacesRepository(JsonFile(File(tmp.root, "places.json"), ListSerializer(Place.serializer()), emptyList()))
        places.save(listOf(Place("Downloads", downloads.path, PlaceKind.Downloads)))
        return SortViewModel(DiskSortData(places), UndoHistory(undoFile::load, undoFile::save), io).also {
            send(it, SortIntent.FolderShown("Downloads"))
        }
    }

    private fun TestScope.send(vm: SortViewModel, intent: SortIntent) {
        vm.onIntent(intent)
        advanceUntilIdle()
    }

    private fun onDisk() = downloads.walk().filter { it.isFile }.map { it.relativeTo(downloads).invariantSeparatorsPath }.toSet()
    private val start = setOf("a.jpg", "b.png", "cv.pdf", "setup.exe")

    @Test
    fun nothingMovesUntilMoveIsPressed() = runTest(io) {
        val vm = model()
        assertEquals(SortReady(4, 3), vm.state.value.ready)
        send(vm, SortIntent.Preview)
        assertEquals(4, vm.state.value.preview!!.picked.size)
        assertEquals(start, onDisk())
        send(vm, SortIntent.Close)
        assertNull(vm.state.value.preview)
        assertEquals(start, onDisk())
    }

    @Test
    fun onlyTickedFilesMoveAndUndoPutsEverythingBack() = runTest(io) {
        val vm = model()
        send(vm, SortIntent.Preview)
        send(vm, SortIntent.Tick("Downloads/setup.exe"))
        send(vm, SortIntent.Move)
        assertEquals(setOf("Sorted/Images/a.jpg", "Sorted/Images/b.png", "Sorted/Documents/cv.pdf", "setup.exe"), onDisk())
        assertFalse(File(downloads, "Sorted/Installers").exists())
        val result = vm.state.value.result!!
        assertEquals(listOf(3, 2, 0), listOf(result.moved, result.folders, result.failed))

        send(vm, SortIntent.Undo(result.at))
        assertEquals(SortNote.PutBack(3, 0), vm.state.value.note)
        assertEquals(start, onDisk())
        assertFalse(File(downloads, "Sorted").exists())
        assertNull(vm.state.value.lastMove)
    }

    @Test
    fun oneTickTakesAWholeFolderOutAndPutsItBack() = runTest(io) {
        val vm = model()
        val images = SortIntent.TickFolder("Downloads/Sorted/Images")
        send(vm, SortIntent.Preview)
        send(vm, images)
        assertEquals(setOf("Downloads/a.jpg", "Downloads/b.png"), vm.state.value.preview!!.unticked)
        send(vm, SortIntent.Tick("Downloads/a.jpg"))
        send(vm, images)
        assertEquals(emptySet<String>(), vm.state.value.preview!!.unticked)
        send(vm, images)
        send(vm, SortIntent.Move)
        assertEquals(setOf("a.jpg", "b.png", "Sorted/Documents/cv.pdf", "Sorted/Installers/setup.exe"), onDisk())
    }

    @Test
    fun undoStillWorksAfterTheAppWasClosed() = runTest(io) {
        model().let {
            send(it, SortIntent.Preview)
            send(it, SortIntent.Move)
        }
        val again = model()
        assertEquals(4, again.state.value.lastMove!!.files)
        send(again, SortIntent.Undo(again.state.value.lastMove!!.at))
        assertEquals(start, onDisk())
    }

    @Test
    fun aFileThatCannotGoBackCanBeTriedAgain() = runTest(io) {
        val vm = model()
        send(vm, SortIntent.Preview)
        send(vm, SortIntent.Move)
        File(downloads, "cv.pdf").writeText("a newer one took its place")
        send(vm, SortIntent.Undo(vm.state.value.lastMove!!.at))
        assertEquals(SortNote.PutBack(3, 1), vm.state.value.note)
        assertTrue(File(downloads, "Sorted/Documents/cv.pdf").exists())

        File(downloads, "cv.pdf").delete()
        assertEquals(1, vm.state.value.lastMove!!.files)
        send(vm, SortIntent.Undo(vm.state.value.lastMove!!.at))
        assertEquals(start, onDisk())
        assertFalse(File(downloads, "Sorted").exists())
    }

    @Test
    fun openingAnotherFolderPutsThePlanAway() = runTest(io) {
        val vm = model()
        send(vm, SortIntent.Preview)
        assertNotNull(vm.state.value.preview)
        send(vm, SortIntent.FolderShown("Downloads/Trips"))
        assertNull(vm.state.value.preview)
        assertEquals(SortReady(0, 0), vm.state.value.ready)
    }

    @Test
    fun sortedFilesAreNotSortedAgain() = runTest(io) {
        val vm = model()
        send(vm, SortIntent.Preview)
        send(vm, SortIntent.Move)
        send(vm, SortIntent.FolderShown("Downloads/Sorted/Images"))
        assertEquals(SortReady(0, 0), vm.state.value.ready)
    }
}
