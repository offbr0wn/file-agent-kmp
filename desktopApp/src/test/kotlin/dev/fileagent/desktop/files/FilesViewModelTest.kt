package dev.fileagent.desktop.files

import dev.fileagent.desktop.data.Place
import dev.fileagent.desktop.data.PlaceKind
import dev.fileagent.fs.FileEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FilesViewModelTest {
    private val io = StandardTestDispatcher()

    private class FakeData : FilesData {
        override val places = MutableStateFlow(
            listOf(Place("Downloads", "/d", PlaceKind.Downloads), Place("Desktop", "/k", PlaceKind.Desktop)),
        )
        val folders = mutableMapOf(
            "Downloads" to listOf(file("Downloads/old.pdf", 1), file("Downloads/new.jpg", 9), dir("Downloads/Trips", 2)),
            "Downloads/Trips" to listOf(file("Downloads/Trips/a.jpg", 1), file("Downloads/Trips/b.jpg", 2)),
            "Desktop" to emptyList(),
        )

        override fun list(path: String) = folders[path]?.let { Listing.Files(it) } ?: Listing.Failed(FilesProblem.Missing)
        override fun looseFiles(path: String) = folders[path]?.count { !it.isDir }
        override fun itemCount(path: String) = folders[path]?.size
        override fun open(path: String) = false

        private fun file(path: String, at: Long) = FileEntry(path, path.substringAfterLast('/'), false, 10, at)
        private fun dir(path: String, at: Long) = FileEntry(path, path.substringAfterLast('/'), true, 0, at)
    }

    @Before fun setUp() = Dispatchers.setMain(io)

    @After fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.model(data: FakeData = FakeData()) = FilesViewModel(data, io).also { advanceUntilIdle() }

    private fun TestScope.send(vm: FilesViewModel, intent: FilesIntent) {
        vm.onIntent(intent)
        advanceUntilIdle()
    }

    @Test
    fun opensTheFirstFolderWithFoldersFirstThenNewest() = runTest(io) {
        val s = model().state.value
        assertEquals("Downloads", s.path)
        assertEquals(listOf("Trips", "new.jpg", "old.pdf"), s.entries!!.map { it.name })
        assertEquals(mapOf("Downloads/Trips" to 2), s.itemCounts)
        assertEquals(mapOf("Downloads" to 2, "Desktop" to 0), s.looseCounts)
    }

    @Test
    fun backAndForwardFollowTheFoldersOpened() = runTest(io) {
        val vm = model()
        send(vm, FilesIntent.Open("Downloads/Trips"))
        send(vm, FilesIntent.Open("Desktop"))
        send(vm, FilesIntent.Back)
        send(vm, FilesIntent.Back)
        assertEquals("Downloads", vm.state.value.path)
        send(vm, FilesIntent.Forward)
        assertEquals("Downloads/Trips", vm.state.value.path)
        send(vm, FilesIntent.Open("Desktop"))
        assertEquals(emptyList<String>(), vm.state.value.forward)
    }

    @Test
    fun searchNarrowsTheListAndClearsInTheNextFolder() = runTest(io) {
        val vm = model()
        send(vm, FilesIntent.Search("OLD"))
        assertEquals(listOf("old.pdf"), vm.state.value.shown.map { it.name })
        send(vm, FilesIntent.Open("Downloads/Trips"))
        assertEquals(2, vm.state.value.shown.size)
    }

    @Test
    fun aFolderThatIsGoneSaysSo() = runTest(io) {
        val data = FakeData()
        val vm = model(data)
        data.folders.remove("Downloads")
        send(vm, FilesIntent.Refresh)
        assertEquals(FilesProblem.Missing, vm.state.value.problem)
    }

    @Test
    fun aFolderNoLongerAllowedIsLeft() = runTest(io) {
        val data = FakeData()
        val vm = model(data)
        data.places.value = data.places.value.drop(1)
        advanceUntilIdle()
        assertEquals("Desktop", vm.state.value.path)
        assertEquals(emptyList<String>(), vm.state.value.back)
    }

    @Test
    fun aFileNothingOpensSaysSo() = runTest(io) {
        val vm = model()
        send(vm, FilesIntent.OpenFile("Downloads/old.pdf"))
        assertEquals(FilesProblem.CannotOpen, vm.state.value.problem)
    }
}
