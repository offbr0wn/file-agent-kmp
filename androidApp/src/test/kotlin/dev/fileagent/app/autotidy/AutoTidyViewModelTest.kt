package dev.fileagent.app.autotidy

import dev.fileagent.agent.PlannedAction
import dev.fileagent.fs.FileEntry
import dev.fileagent.fs.FileSystemGateway
import dev.fileagent.fs.parentOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AutoTidyViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val scope = TestScope(dispatcher)

    private class FakeStore(var folders: List<TidyFolder> = emptyList(), var report: TidyReport? = null) : AutoTidyStore {
        override fun loadFolders() = folders

        override fun saveFolders(folders: List<TidyFolder>) {
            this.folders = folders
        }

        override fun loadReport() = report

        override fun saveReport(report: TidyReport?) {
            this.report = report
        }
    }

    private class FakeFiles : AutoTidyFiles {
        var places = listOf("Download", "Screenshots")
        val photos = setOf("Screenshots")
        val undone = mutableListOf<Long>()
        var canUndo = true

        override fun candidates() = places

        override fun photosOnly(path: String) = path in photos

        override fun undo(at: Long): Boolean {
            if (canUndo) undone += at
            return canUndo
        }
    }

    private val report = TidyReport(42, listOf(TidyGroup("Download", 3, listOf("Documents" to 2, "Images" to 1))))
    private val store = FakeStore(report = report)
    private val files = FakeFiles()
    private var scheduled: Boolean? = null
    private val repo = AutoTidyRepository(store).also { r -> r.onFoldersChanged = { scheduled = it.isNotEmpty() } }
    private lateinit var vm: AutoTidyViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        vm = AutoTidyViewModel(repo, files, io = dispatcher)
        scope.advanceUntilIdle()
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val state get() = vm.state.value

    private fun send(intent: AutoTidyIntent) {
        vm.onIntent(intent)
        scope.advanceUntilIdle()
    }

    @Test
    fun offByDefaultWithEveryPhonePlaceListed() {
        assertFalse(state.on)
        assertEquals(listOf("Download", "Screenshots"), state.rows.map { it.path })
        assertTrue(state.rows.none { it.on })
        assertNull(scheduled)
    }

    @Test
    fun turningOnSavesSchedulesAndPhotoFoldersStartByMonth() {
        send(AutoTidyIntent.SetOn("Download", true))
        send(AutoTidyIntent.SetOn("Screenshots", true))
        assertEquals(listOf(TidyFolder("Download", false), TidyFolder("Screenshots", true)), store.folders)
        assertEquals(true, scheduled)
        assertTrue(state.rows.all { it.on })

        send(AutoTidyIntent.SetByMonth("Download", true))
        assertTrue(store.folders.first().byMonth)

        send(AutoTidyIntent.SetOn("Download", false))
        send(AutoTidyIntent.SetOn("Screenshots", false))
        assertTrue(store.folders.isEmpty())
        assertEquals(false, scheduled)
    }

    @Test
    fun aSubfolderTurnedOnFromFilesShowsAfterThePlaces() {
        send(AutoTidyIntent.SetOn("Download/Telegram", true))
        assertEquals(listOf("Download", "Screenshots", "Download/Telegram"), state.rows.map { it.path })
    }

    @Test
    fun undoPutsTheRunBackAndLeavesALine() {
        send(AutoTidyIntent.Undo)
        assertEquals(listOf(42L), files.undone)
        assertNull(store.report)
        assertEquals(3, state.undone)
        send(AutoTidyIntent.Dismiss)
        assertNull(state.undone)
    }

    @Test
    fun undoOfAGoneChangeSaysSo() {
        files.canUndo = false
        send(AutoTidyIntent.Undo)
        assertTrue(state.undoGone)
        assertNull(state.report)
    }

    @Test
    fun dismissHidesTheCardButKeepsTheReport() {
        send(AutoTidyIntent.Dismiss)
        assertTrue(store.report!!.seen)
    }

    @Test
    fun planCoversEveryFolderInOneChange() {
        val fs = MemFs(listOf("Download/cv.pdf", "Download/cat.jpg", "Screenshots/s1.png", "Docs/x.txt"))
        val planned = planAutoTidy(fs, listOf(TidyFolder("Download"), TidyFolder("Screenshots", byMonth = true), TidyFolder("Gone")), 1, minAgeMillis = 0)
        val moves = planned.plan.actions.filterIsInstance<PlannedAction.Move>()
        assertEquals(setOf("Download/Sorted/Documents/cv.pdf", "Download/Sorted/Images/cat.jpg", "Screenshots/1970-01/s1.png"), moves.map { it.to }.toSet())
        assertEquals(3, planned.moves)
        assertEquals(listOf("Download", "Screenshots"), planned.groups.map { it.folder })
        assertEquals(listOf("1970-01" to 1), planned.groups[1].into)
    }

    @Test
    fun nothingNewMeansAnEmptyPlan() {
        val fs = MemFs(listOf("Download/Sorted/Documents/cv.pdf"))
        assertEquals(0, planAutoTidy(fs, listOf(TidyFolder("Download")), 1, minAgeMillis = 0).moves)
    }

    /** In-memory file system: files and the folders above them. */
    private class MemFs(files: List<String>) : FileSystemGateway {
        val fileSet = files.toMutableSet()
        val dirSet = files.flatMap { f -> generateSequence(parentOf(f)) { parentOf(it) }.takeWhile { it.isNotBlank() }.toList() }.toMutableSet()
        override val root = "/"

        override fun list(path: String): List<FileEntry> {
            val prefix = "$path/"
            return (fileSet + dirSet).filter { it.startsWith(prefix) && !it.removePrefix(prefix).contains('/') }
                .map { FileEntry(it, it.substringAfterLast('/'), it in dirSet, 10, 0) }
        }

        override fun info(path: String) = list(parentOf(path)).firstOrNull { it.path == path }

        override fun exists(path: String) = path in fileSet || path in dirSet

        override fun mkdirs(path: String) {
            dirSet += path
        }

        override fun move(from: String, to: String) {
            fileSet -= from
            fileSet += to
        }
    }
}
