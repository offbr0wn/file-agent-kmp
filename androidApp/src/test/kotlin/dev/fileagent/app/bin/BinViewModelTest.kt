package dev.fileagent.app.bin

import dev.fileagent.agent.PlannedAction
import dev.fileagent.agent.UndoBatch
import dev.fileagent.app.data.UndoHistory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BinViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val scope = TestScope(dispatcher)
    private val day = 24L * 60 * 60 * 1000

    private fun item(name: String, at: Long, place: String = "Download") =
        BinItem(place, "FileAgent Bin/$at/$name", name, 100, at)

    private class FakeStore(var items: List<BinItem>) : BinStore {
        val putBack = mutableListOf<BinItem>()
        val deleted = mutableListOf<BinItem>()
        var failNext = false
        var listFails = false

        override fun list() = if (listFails) throw IllegalStateException("can't read") else items

        override fun putBack(items: List<BinItem>): PutBackResult {
            if (failNext) return PutBackResult(emptyList(), items.map { it to "busy" })
            putBack += items
            this.items = this.items - items.toSet()
            return PutBackResult(items.map { "${it.place}/${it.originalPath}" }, emptyList())
        }

        override fun deleteForGood(items: List<BinItem>): List<Pair<BinItem, String>> {
            deleted += items
            this.items = this.items - items.toSet()
            return emptyList()
        }
    }

    private val chatDelete = 9 * day
    private val filesDelete = 5 * day
    private val dupes = (1..5).map { item("IMG ($it).jpg", chatDelete) }
    private val invoice = item("invoice.pdf", filesDelete)
    private val store = FakeStore(dupes + invoice)
    private val chatBatch = UndoBatch("yes", chatDelete, dupes.map { PlannedAction.Move("Download/${it.originalPath}", it.placePath, "deleted") })
    private val filesBatch = UndoBatch("Files", filesDelete, listOf(PlannedAction.Move("Download/invoice.pdf", invoice.placePath, "deleted")))
    private val undo = UndoHistory({ listOf(filesBatch, chatBatch) }, {})
    private var emptied = 0
    private lateinit var vm: BinViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        vm = BinViewModel(store, undo, { emptied++ }, io = dispatcher, now = { 10 * day })
        send(BinIntent.Load) // the screen sends this when it shows
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val state get() = vm.state.value

    private fun send(intent: BinIntent) {
        vm.onIntent(intent)
        scope.advanceUntilIdle()
    }

    @Test
    fun groupsByWhenDeletedNewestFirstWithWhereFromAndDaysLeft() {
        val groups = state.groups!!
        assertEquals(listOf(chatDelete, filesDelete), groups.map { it.deletedAtMillis })
        assertEquals(listOf(BinSource.Chat, BinSource.Files), groups.map { it.source })
        assertEquals(listOf(6, 2), groups.map { it.daysLeft })
        assertEquals(5, groups[0].items.size)
    }

    @Test
    fun putBackAllPutsTheGroupBackAndDropsItsUndo() {
        send(BinIntent.PutBackGroup(chatDelete))

        assertEquals(dupes, store.putBack)
        assertEquals(BinNote.PutBack(5, "Download", 0), state.note)
        assertEquals(listOf(filesDelete), state.groups!!.map { it.deletedAtMillis })
        // Undo must not try to move these out of the bin again.
        assertEquals(listOf(filesBatch), undo.batches.value)
    }

    @Test
    fun theRunningActionIsKnownUntilItFinishes() {
        vm.onIntent(BinIntent.PutBackGroup(chatDelete))
        assertTrue(state.busy)
        assertEquals(BinIntent.PutBackGroup(chatDelete), state.running)

        scope.advanceUntilIdle()
        assertNull(state.running)
        assertTrue(!state.busy)
    }

    @Test
    fun tickedFilesCanBePutBackAlone() {
        send(BinIntent.Toggle(dupes[0]))
        send(BinIntent.Toggle(dupes[1]))
        send(BinIntent.Toggle(dupes[1]))
        assertEquals(setOf(dupes[0].placePath), state.picked)

        send(BinIntent.PutBackPicked)

        assertEquals(listOf(dupes[0]), store.putBack)
        assertTrue(state.picked.isEmpty())
        assertEquals(4, undo.batches.value.last().done.size)
    }

    @Test
    fun deletingTickedFilesKeepsTheRest() {
        send(BinIntent.Toggle(invoice))
        send(BinIntent.DeletePicked)

        assertEquals(listOf(invoice), store.deleted)
        assertEquals(BinNote.Deleted(1, 0), state.note)
        assertEquals(listOf(chatBatch), undo.batches.value)
        assertEquals(0, emptied)
    }

    @Test
    fun deleteAllEmptiesTheBinAndTellsTheChat() {
        send(BinIntent.DeleteAll)

        assertEquals(6, store.deleted.size)
        assertTrue(state.groups!!.isEmpty())
        assertTrue(undo.batches.value.isEmpty())
        assertEquals(1, emptied)
    }

    @Test
    fun aFailedPutBackKeepsTheFilesAndTheirUndo() {
        store.failNext = true
        send(BinIntent.PutBackGroup(chatDelete))

        assertEquals(BinNote.PutBack(0, null, 5), state.note)
        assertEquals(listOf(filesBatch, chatBatch), undo.batches.value)
        assertEquals(6, state.groups!!.sumOf { it.items.size })
        send(BinIntent.HideNote)
        assertNull(state.note)
    }

    @Test
    fun reopeningShowsFilesBinnedWhileTheScreenWasClosed() {
        // The ViewModel is kept by the activity: open the bin, close it, bin more in the chat, open again.
        send(BinIntent.Close)
        assertNull(state.groups) // closed: no stale list to flash on the next open
        val fromChat = (1..9).map { item("dupe ($it).jpg", 9 * day + 1) }
        store.items = store.items + fromChat
        send(BinIntent.Load)
        val shown = state.groups!!.flatMap { it.items }
        assertEquals(15, shown.size)
        assertTrue(shown.containsAll(fromChat))
    }

    @Test
    fun closeAlsoForgetsTicksAndNote() {
        send(BinIntent.Toggle(invoice))
        send(BinIntent.Close)
        send(BinIntent.Load)
        assertTrue(state.picked.isEmpty())
        assertNull(state.note)
    }

    @Test
    fun aBinThatCannotBeReadShowsEmptyNotLoadingForEver() {
        send(BinIntent.Close)
        store.listFails = true
        send(BinIntent.Load)
        assertEquals(emptyList<BinGroup>(), state.groups)
    }

    @Test
    fun aReadThatFinishesAfterCloseIsDropped() {
        send(BinIntent.Close)
        vm.onIntent(BinIntent.Load) // still reading…
        vm.onIntent(BinIntent.Close) // …when the screen closes
        scope.advanceUntilIdle()
        assertNull(state.groups)
    }

    @Test
    fun deletedRowsGoAsSoonAsDeleteForGoodIsTapped() {
        vm.onIntent(BinIntent.Toggle(invoice))
        vm.onIntent(BinIntent.DeletePicked) // disk work not run yet
        assertTrue(state.groups!!.flatMap { it.items }.none { it == invoice })
        assertEquals(BinIntent.DeletePicked, state.running)
        scope.advanceUntilIdle()
        assertEquals(listOf(invoice), store.deleted)
        assertEquals(dupes.toSet(), state.groups!!.flatMap { it.items }.toSet())
    }
}
