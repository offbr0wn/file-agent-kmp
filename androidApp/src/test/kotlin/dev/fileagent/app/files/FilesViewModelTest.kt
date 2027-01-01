package dev.fileagent.app.files

import dev.fileagent.agent.ExecutionResult
import dev.fileagent.agent.PlannedAction
import dev.fileagent.agent.UndoBatch
import dev.fileagent.agent.UndoResult
import dev.fileagent.app.data.FileWorkRunner
import dev.fileagent.app.data.UndoHistory
import dev.fileagent.fs.FileEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FilesViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val scope = TestScope(dispatcher)

    /** A folder tree in memory: path -> entries. */
    private class FakeRepo : FilesRepository {
        val tree = mutableMapOf(
            "" to listOf(dir("Phone")),
            "Phone" to listOf(file("Phone/b.txt"), dir("Phone/A"), file("Phone/a.txt")),
            "Phone/A" to emptyList(),
        )
        val applied = mutableListOf<List<PlannedAction>>()
        val undone = mutableListOf<UndoBatch>()
        var failNext: String? = null

        override fun list(path: String) = tree[path] ?: error("No such folder")

        override fun apply(actions: List<PlannedAction>, nowMillis: Long, onProgress: (Int, Int) -> Unit): ExecutionResult {
            applied += actions
            val fail = failNext
            failNext = null
            return if (fail != null) {
                ExecutionResult(UndoBatch("Files", nowMillis, emptyList()), actions.map { it to fail })
            } else {
                ExecutionResult(UndoBatch("Files", nowMillis, actions), emptyList())
            }
        }

        var stuck: List<PlannedAction> = emptyList()

        override fun undo(batch: UndoBatch): UndoResult {
            undone += batch
            return UndoResult(stuck.map { "$it" }, batch.copy(done = stuck).takeIf { stuck.isNotEmpty() })
        }

        val walked = mutableListOf<String>()

        override fun walk(root: String, max: Int): List<FileEntry> {
            walked += root
            return tree.filterKeys { it == root || it.startsWith("$root/") }.values.flatten().filter { !it.isDir }
        }
    }

    private val repo = FakeRepo()
    private var saved: List<UndoBatch> = emptyList()
    private val undo = UndoHistory({ emptyList() }, { saved = it })
    private val work = FileWorkRunner { _, _, block -> scope.launch { block() } }
    private lateinit var vm: FilesViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        vm = FilesViewModel(repo, undo, work, PlainText, io = dispatcher, compute = dispatcher, now = { 1L })
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun send(vararg intents: FilesIntent) {
        intents.forEach {
            vm.onIntent(it)
            scope.advanceUntilIdle()
        }
    }

    private val state get() = vm.state.value

    @Test
    fun opensAFolderWithFoldersFirst() {
        send(FilesIntent.Browse("Phone"))
        // The repository sorts; the view model shows what it gets.
        assertEquals(listOf("b.txt", "A", "a.txt"), state.entries!!.map { it.name })
        assertEquals("Phone", state.path)
    }

    @Test
    fun aFolderThatFailsShowsTheProblem() {
        send(FilesIntent.Browse("Gone"))
        assertEquals(emptyList<FileEntry>(), state.entries)
        assertEquals(FilesError.CantOpen("No such folder"), state.error)
    }

    @Test
    fun backClearsPicksThenGoesUpThenCloses() = runTest(dispatcher) {
        send(FilesIntent.Browse("Phone/A"), FilesIntent.TogglePick("Phone/A/x"))
        send(FilesIntent.Back)
        assertTrue(state.picked.isEmpty())
        assertEquals("Phone/A", state.path)
        send(FilesIntent.Back)
        assertEquals("Phone", state.path)
        send(FilesIntent.Back, FilesIntent.Back)
        assertEquals("", state.path)
        send(FilesIntent.Back)
        assertEquals(FilesEffect.Close, vm.effects.first())
    }

    @Test
    fun binningPickedFilesRecordsUndoAndShowsANote() {
        send(FilesIntent.Browse("Phone"), FilesIntent.PickAll, FilesIntent.BinPicked)
        assertEquals(3, repo.applied.single().size)
        assertTrue(repo.applied.single().all { it is PlannedAction.Delete })
        assertEquals(FilesNote.Done(FilesTask.Bin, 3, 3), state.note)
        assertNull(state.busy)
        assertEquals(1, saved.size)
        assertTrue(state.picked.isEmpty())
    }

    @Test
    fun cutAndPasteMovesIntoTheOpenFolder() {
        send(FilesIntent.Browse("Phone"), FilesIntent.TogglePick("Phone/a.txt"), FilesIntent.Cut)
        assertEquals(listOf("Phone/a.txt"), state.clip)
        send(FilesIntent.Browse("Phone/A"), FilesIntent.Paste)
        assertEquals(PlannedAction.Move("Phone/a.txt", "Phone/A/a.txt", "Moved in Files"), repo.applied.single().single())
        assertEquals(FilesNote.Done(FilesTask.Move, 1, 1), state.note)
        assertTrue(state.clip.isEmpty())
    }

    @Test
    fun copyModeCopiesIntoTheOpenFolderAndIsRemembered() {
        send(FilesIntent.Browse("Phone"), FilesIntent.TogglePick("Phone/a.txt"), FilesIntent.Cut)
        send(FilesIntent.SetClipMode(ClipMode.Copy), FilesIntent.Browse("Phone/A"), FilesIntent.Paste)
        assertEquals(PlannedAction.Copy("Phone/a.txt", "Phone/A/a.txt", "Copied in Files"), repo.applied.single().single())
        assertEquals(FilesNote.Copied(1, 0), state.note)
        assertTrue(state.clip.isEmpty())
        assertEquals(ClipMode.Copy, state.clipMode)
        assertEquals(1, saved.size)
    }

    @Test
    fun aBadNameKeepsTheBoxOpenWithTheProblem() {
        send(FilesIntent.Browse("Phone"), FilesIntent.StartNewFolder, FilesIntent.SubmitName("a/b"))
        assertEquals(NameProblem.BadCharacters, state.nameDialog?.problem)
        send(FilesIntent.NameEdited)
        assertNull(state.nameDialog?.problem)
        send(FilesIntent.SubmitName(" New "))
        assertNull(state.nameDialog)
        assertEquals(PlannedAction.Mkdir("Phone/New", "Made in Files"), repo.applied.single().single())
        assertEquals(FilesNote.Done(FilesTask.NewFolder, 1, 1), state.note)
    }

    @Test
    fun newFolderNeedsAPlaceOpen() {
        send(FilesIntent.Browse(""), FilesIntent.StartNewFolder, FilesIntent.SubmitName("New"))
        assertEquals(NameProblem.NoPlaceOpen, state.nameDialog?.problem)
        assertTrue(repo.applied.isEmpty())
    }

    @Test
    fun renameToTheSameNameDoesNothing() {
        send(FilesIntent.Browse("Phone"), FilesIntent.StartRename("Phone/a.txt"), FilesIntent.SubmitName("a.txt"))
        assertNull(state.nameDialog)
        assertTrue(repo.applied.isEmpty())
    }

    @Test
    fun failuresAreShownAndNotRecorded() {
        repo.failNext = "Locked"
        send(FilesIntent.Browse("Phone"), FilesIntent.StartRename("Phone/a.txt"), FilesIntent.SubmitName("c.txt"))
        assertEquals(FilesError.Failed(FilesTask.Rename, 1, "Locked"), state.error)
        assertNull(state.note)
        assertTrue(saved.isEmpty())
    }

    @Test
    fun undoPutsTheLastChangeBack() {
        send(FilesIntent.Browse("Phone"), FilesIntent.TogglePick("Phone/a.txt"), FilesIntent.BinPicked)
        send(FilesIntent.Undo)
        assertEquals(1, repo.undone.size)
        assertTrue(saved.isEmpty())
        assertNull(state.note)
    }

    @Test
    fun whatUndoCouldNotPutBackCanBeTriedAgain() {
        send(FilesIntent.Browse("Phone"), FilesIntent.TogglePick("Phone/a.txt"), FilesIntent.BinPicked)
        val other = UndoBatch("Auto-tidy", 99L, listOf(PlannedAction.Move("Phone/b.txt", "Phone/Sorted/b.txt", "")))
        undo.add(other)
        repo.stuck = repo.applied.last()
        send(FilesIntent.Undo)
        assertEquals(FilesError.NotPutBack(1), state.error)
        assertEquals(1L, state.undoAt)
        assertEquals(listOf(1L, 99L), saved.map { it.appliedAtMillis }) // back in its place, not as the newest

        repo.stuck = emptyList()
        send(FilesIntent.Undo)
        assertEquals(listOf(other), saved)
        assertNull(state.note)
        assertNull(state.error)
    }

    @Test
    fun undoPutsBackItsOwnChangeNotANewerOne() {
        send(FilesIntent.Browse("Phone"), FilesIntent.TogglePick("Phone/a.txt"), FilesIntent.BinPicked)
        // A newer change lands while the line is still up (the evening Auto-tidy, a chat plan).
        val other = UndoBatch("Auto-tidy", 99L, listOf(PlannedAction.Move("Phone/b.txt", "Phone/Sorted/b.txt", "")))
        undo.add(other)
        send(FilesIntent.Undo)
        assertEquals(listOf(1L), repo.undone.map { it.appliedAtMillis })
        assertEquals(listOf(other), saved)
    }

    @Test
    fun undoWithNothingToPutBackLeavesOtherChangesAlone() {
        undo.add(UndoBatch("Auto-tidy", 99L, listOf(PlannedAction.Move("Phone/b.txt", "Phone/Sorted/b.txt", ""))))
        send(FilesIntent.Browse("Phone"), FilesIntent.Undo)
        assertTrue(repo.undone.isEmpty())
        assertEquals(1, saved.size)
    }

    @Test
    fun sortAndKindShapeTheFolderFoldersFirst() {
        repo.tree["Phone"] = listOf(
            FileEntry("Phone/b.jpg", "b.jpg", false, 5, 30),
            dir("Phone/A"),
            FileEntry("Phone/a.pdf", "a.pdf", false, 50, 10),
            FileEntry("Phone/c.jpg", "c.jpg", false, 1, 20),
        )
        send(FilesIntent.Browse("Phone"))
        assertEquals(listOf("A", "a.pdf", "b.jpg", "c.jpg"), state.shown!!.map { it.name })
        send(FilesIntent.SetSort(FileSort.Newest))
        assertEquals(listOf("A", "b.jpg", "c.jpg", "a.pdf"), state.shown!!.map { it.name })
        send(FilesIntent.SetSort(FileSort.Largest), FilesIntent.SetKind(FileKind.Photos))
        assertEquals(listOf("A", "b.jpg", "c.jpg"), state.shown!!.map { it.name })
        send(FilesIntent.SetKind(FileKind.Photos))
        assertNull(state.kind)
    }

    @Test
    fun pickAllTakesOnlyWhatIsShown() {
        send(FilesIntent.Browse("Phone"), FilesIntent.SetKind(FileKind.Documents), FilesIntent.PickAll)
        assertEquals(setOf("Phone/A", "Phone/a.txt", "Phone/b.txt"), state.picked)
        send(FilesIntent.ClearPicks, FilesIntent.SetKind(FileKind.Photos), FilesIntent.PickAll)
        assertEquals(setOf("Phone/A"), state.picked)
    }

    @Test
    fun gridToggles() {
        send(FilesIntent.ToggleGrid)
        assertTrue(state.grid)
        send(FilesIntent.ToggleGrid)
        assertTrue(!state.grid)
    }

    @Test
    fun tidyHereAsksTheChatToSortTheOpenFolder() = runTest(dispatcher) {
        send(FilesIntent.Browse("Phone/A"), FilesIntent.TidyHere)
        assertEquals(FilesEffect.TidyFolder("Phone/A"), vm.effects.first())
    }

    @Test
    fun shareSendsOnlyPickedFilesAndClearsPicks() = runTest(dispatcher) {
        send(FilesIntent.Browse("Phone"), FilesIntent.TogglePick("Phone/A"), FilesIntent.TogglePick("Phone/a.txt"), FilesIntent.SharePicked)
        assertEquals(FilesEffect.Share(listOf("Phone/a.txt")), vm.effects.first())
        assertTrue(state.picked.isEmpty())
    }

    @Test
    fun homeCountsPlacesAndShowsNewestFiles() {
        repo.tree["Phone"] = listOf(dir("Phone/A"), FileEntry("Phone/old.txt", "old.txt", false, 1, 10))
        repo.tree["Phone/A"] = listOf(FileEntry("Phone/A/new.jpg", "new.jpg", false, 1, 99))
        send(FilesIntent.Opened)
        assertEquals(mapOf("Phone" to 2), state.counts)
        assertEquals(listOf("new.jpg", "old.txt"), state.recent.map { it.name })
        assertTrue(!state.indexing)
    }

    @Test
    fun openingFilesAgainKeepsTheHomeOnScreenWhileItReloads() {
        repo.tree["Phone"] = listOf(FileEntry("Phone/old.txt", "old.txt", false, 1, 10))
        send(FilesIntent.Opened)
        repo.tree["Phone"] = listOf(FileEntry("Phone/old.txt", "old.txt", false, 1, 10), FileEntry("Phone/new.txt", "new.txt", false, 1, 20))
        repo.walked.clear()

        vm.onIntent(FilesIntent.Opened)
        // Nothing empties while storage is read again, so the page sliding in doesn't flash.
        assertEquals(listOf("Phone"), state.entries!!.map { it.name })
        assertEquals(listOf("old.txt"), state.recent.map { it.name })
        scope.advanceUntilIdle()
        assertEquals(listOf("new.txt", "old.txt"), state.recent.map { it.name })
        assertEquals(listOf("Phone"), repo.walked)
    }

    @Test
    fun recentlyAddedKeepsTheNewestFiveInOrder() {
        repo.tree["Phone"] = (1..9).map { FileEntry("Phone/f$it", "f$it", false, 1, listOf(5L, 9, 1, 7, 7, 3, 8, 2, 6)[it - 1]) }
        send(FilesIntent.Opened)
        assertEquals(listOf("f2", "f7", "f4", "f5", "f9"), state.recent.map { it.name })
    }

    @Test
    fun searchAndQuickFiltersLookInEveryFolder() {
        repo.tree["Phone"] = listOf(dir("Phone/A"), FileEntry("Phone/Big.mp4", "Big.mp4", false, 200L shl 20, 1))
        repo.tree["Phone/A"] = listOf(FileEntry("Phone/A/beach.jpg", "beach.jpg", false, 1, 2))
        send(FilesIntent.Opened, FilesIntent.Search("BEA"))
        assertEquals(listOf("beach.jpg"), state.found!!.map { it.name })
        send(FilesIntent.Search(""), FilesIntent.Find(FindFilter.BigFiles))
        assertEquals(listOf("Big.mp4"), state.found!!.map { it.name })
        send(FilesIntent.Find(FindFilter.BigFiles))
        assertNull(state.found)
    }

    @Test
    fun typingWaitsForAPauseAndAnEndedSearchNeverLands() {
        repo.tree["Phone"] = listOf(FileEntry("Phone/beach.jpg", "beach.jpg", false, 1, 2), FileEntry("Phone/bed.txt", "bed.txt", false, 1, 3))
        send(FilesIntent.Opened, FilesIntent.Search("b"))
        assertEquals(listOf("bed.txt", "beach.jpg"), state.found!!.map { it.name })

        vm.onIntent(FilesIntent.Search("bea"))
        // Still typing: the last results stay until the pause.
        scope.testScheduler.advanceTimeBy(FilesViewModel.TYPING_PAUSE_MS - 1)
        scope.testScheduler.runCurrent()
        assertEquals(listOf("bed.txt", "beach.jpg"), state.found!!.map { it.name })
        scope.advanceUntilIdle()
        assertEquals(listOf("beach.jpg"), state.found!!.map { it.name })

        // Back while a search is waiting: it never shows up afterwards.
        vm.onIntent(FilesIntent.Search("bed"))
        vm.onIntent(FilesIntent.Back)
        scope.advanceUntilIdle()
        assertNull(state.found)
    }

    @Test
    fun searchKeepsTheNewestTwoHundredInOrder() {
        repo.tree["Phone"] = (1..450).map { FileEntry("Phone/f$it.txt", "f$it.txt", false, 1, (it % 300).toLong()) }
        send(FilesIntent.Opened, FilesIntent.Search("f"))
        val want = repo.tree["Phone"]!!.sortedByDescending { it.modifiedMillis }.take(200).map { it.name }
        assertEquals(want, state.found!!.map { it.name })
    }

    @Test
    fun searchOnlyLooksInTheTickedFolders() {
        repo.tree[""] = listOf(dir("Phone"), dir("NAS"))
        repo.tree["Phone"] = listOf(FileEntry("Phone/Small.mp4", "Small.mp4", false, 1, 3))
        repo.tree["NAS"] = listOf(FileEntry("NAS/Movie.mkv", "Movie.mkv", false, 4L shl 30, 2))
        send(FilesIntent.SetScope(listOf("Phone")), FilesIntent.Opened, FilesIntent.Find(FindFilter.BigFiles))
        assertEquals(emptyList<String>(), state.found!!.map { it.name })
        assertEquals(listOf("Phone"), state.lookingIn)
        assertTrue(state.narrowed)
        // The NAS that isn't ticked is never walked, and Recently added leaves it out too.
        assertEquals(listOf("Small.mp4"), state.recent.map { it.name })
        assertEquals(listOf("Phone"), repo.walked)

        send(FilesIntent.LookEverywhere)
        assertEquals(listOf("Movie.mkv"), state.found!!.map { it.name })
        assertTrue(!state.narrowed)
        // Picking another filter goes back to the ticked folders.
        send(FilesIntent.Find(FindFilter.Videos))
        assertEquals(listOf("Small.mp4"), state.found!!.map { it.name })

        send(FilesIntent.SetScope(listOf("Phone", "NAS")), FilesIntent.Find(FindFilter.BigFiles))
        assertEquals(listOf("Movie.mkv"), state.found!!.map { it.name })
    }

    @Test
    fun withNothingTickedSearchLooksEverywhere() {
        repo.tree[""] = listOf(dir("Phone"), dir("NAS"))
        repo.tree["NAS"] = listOf(FileEntry("NAS/Movie.mkv", "Movie.mkv", false, 4L shl 30, 2))
        send(FilesIntent.Opened, FilesIntent.Find(FindFilter.BigFiles))
        assertEquals(listOf("Movie.mkv"), state.found!!.map { it.name })
        assertTrue(!state.narrowed)
    }

    @Test
    fun placesNotTickedAreHiddenUntilShown() {
        repo.tree[""] = listOf(dir("Download"), dir("DCIM"), dir("NAS"))
        send(FilesIntent.Opened)
        // Nothing ticked: every place is in use, none hidden.
        assertEquals(emptyList<String>(), state.untickedPlaces)

        send(FilesIntent.SetScope(listOf("Download")))
        assertEquals(listOf("DCIM", "NAS"), state.untickedPlaces)
        assertTrue(!state.showUnticked)

        send(FilesIntent.ShowUnticked(true))
        assertTrue(state.showUnticked)
        // New ticks hide them again.
        send(FilesIntent.SetScope(listOf("Download", "DCIM")))
        assertEquals(listOf("NAS"), state.untickedPlaces)
        assertTrue(!state.showUnticked)
    }

    @Test
    fun backAtTheTopClearsTheSearchFirst() = runTest(dispatcher) {
        send(FilesIntent.Opened, FilesIntent.Search("a"), FilesIntent.Back)
        assertEquals("", state.query)
        assertNull(state.found)
        send(FilesIntent.Back)
        assertEquals(FilesEffect.Close, vm.effects.first())
    }

    @Test
    fun pastedFilesLandInTheOpenFolder() {
        send(FilesIntent.Browse("Phone"), FilesIntent.TogglePick("Phone/a.txt"), FilesIntent.Cut)
        send(FilesIntent.Browse("Phone/A"), FilesIntent.Paste)
        val l = state.landing!!
        assertEquals(LandingWhy.Moved, l.why)
        assertEquals(setOf("Phone/A/a.txt"), l.paths)
        assertTrue(l.from.isEmpty())
    }

    @Test
    fun aRenamedFileRemembersItsOldPath() {
        send(FilesIntent.Browse("Phone"), FilesIntent.StartRename("Phone/a.txt"), FilesIntent.SubmitName("c.txt"))
        val l = state.landing!!
        assertEquals(LandingWhy.Renamed, l.why)
        assertEquals(mapOf("Phone/c.txt" to "Phone/a.txt"), l.from)
    }

    @Test
    fun pullToRefreshFindsNewFiles() {
        send(FilesIntent.Browse("Phone"))
        repo.tree["Phone"] = repo.tree.getValue("Phone") + file("Phone/new.pdf")
        vm.onIntent(FilesIntent.Refresh)
        assertTrue(state.refreshing)
        assertEquals(3, state.entries?.size)
        scope.advanceUntilIdle()
        assertTrue(!state.refreshing)
        assertEquals(4, state.entries?.size)
        assertEquals(1, state.refreshed?.found)
        assertEquals(LandingWhy.Refreshed, state.landing?.why)
        assertEquals(setOf("Phone/new.pdf"), state.landing?.paths)
    }

    @Test
    fun pullToRefreshWithNothingNewIsUpToDate() {
        send(FilesIntent.Browse("Phone"), FilesIntent.Refresh)
        assertEquals(0, state.refreshed?.found)
        assertNull(state.landing)
        val first = state.refreshed!!.id
        send(FilesIntent.Refresh)
        assertTrue(state.refreshed!!.id != first)
    }

    @Test
    fun pullToRefreshDoesNothingOnTheListOfPlaces() {
        send(FilesIntent.Browse(""), FilesIntent.Refresh)
        assertNull(state.refreshed)
        assertTrue(!state.refreshing)
    }
}

private fun dir(path: String) = FileEntry(path, path.substringAfterLast('/'), isDir = true, sizeBytes = 0, modifiedMillis = 0)

private fun file(path: String) = FileEntry(path, path.substringAfterLast('/'), isDir = false, sizeBytes = 1, modifiedMillis = 0)

/** Notification words for tests: the screen's real words come from strings.xml. */
private object PlainText : FilesText {
    override fun working(task: FilesTask, total: Int) = "$task $total"

    override fun finished(note: FilesNote?, error: FilesError?) = "${error ?: note ?: "Done"}"

    override fun undoing() = "Undoing"

    override fun undone(stuck: Int) = "Undone, $stuck stuck"
}
