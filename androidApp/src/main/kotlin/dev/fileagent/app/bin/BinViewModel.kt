package dev.fileagent.app.bin

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.fileagent.agent.PlannedAction
import dev.fileagent.app.AppGraph
import dev.fileagent.app.data.UndoHistory
import dev.fileagent.app.mvi.MviViewModel
import dev.fileagent.fs.parentOf
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The Bin screen: see what was deleted, put files back, or delete them for good. */
class BinViewModel(
    private val store: BinStore,
    private val undo: UndoHistory,
    /** Everything was deleted for good: tell the open chat, so its "Delete for good" card goes. */
    private val onBinEmptied: () -> Unit,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val now: () -> Long = System::currentTimeMillis,
) : MviViewModel<BinState, BinIntent, BinEffect>(BinState()) {

    override fun onIntent(intent: BinIntent) {
        when (intent) {
            BinIntent.Load -> load()
            BinIntent.Close -> if (!current.busy) {
                reads++ // a read still going belongs to the closed screen: drop its result
                setState { BinState() }
            }
            is BinIntent.Toggle -> setState {
                val key = intent.item.placePath
                copy(picked = if (key in picked) picked - key else picked + key)
            }
            BinIntent.ClearPicked -> setState { copy(picked = emptySet()) }
            BinIntent.PutBackPicked -> putBack(current.pickedItems, intent)
            is BinIntent.PutBackGroup -> putBack(
                current.groups.orEmpty().filter { it.deletedAtMillis == intent.deletedAtMillis }.flatMap { it.items },
                intent,
            )
            BinIntent.DeletePicked -> delete(current.pickedItems, all = false, intent)
            BinIntent.DeleteAll -> delete(current.groups.orEmpty().flatMap { it.items }, all = true, intent)
            BinIntent.HideNote -> setState { copy(note = null) }
        }
    }

    /** Counts opens and closes, so a slow read can tell the screen it was for has gone. */
    private var reads = 0

    private fun load() {
        val read = ++reads
        viewModelScope.launch {
            // A read that fails shows an empty bin rather than the loading rows for ever.
            val items = withContext(io) { runCatching { store.list() }.getOrDefault(emptyList()) }
            if (read != reads) return@launch
            setState { copy(groups = group(items), picked = picked.filterTo(mutableSetOf()) { p -> items.any { it.placePath == p } }) }
        }
    }

    private fun group(items: List<BinItem>): List<BinGroup> {
        val batches = undo.batches.value
        return items.groupBy { it.deletedAtMillis }.map { (at, list) ->
            val request = batches.firstOrNull { it.appliedAtMillis == at }?.request
            val source = when (request) {
                null -> BinSource.Unknown
                "Files" -> BinSource.Files
                else -> BinSource.Chat
            }
            val left = ((at + BIN_DAYS_MS - now()).coerceAtLeast(0) + DAY_MS - 1) / DAY_MS
            BinGroup(at, source, left.toInt(), list)
        }.sortedByDescending { it.deletedAtMillis }
    }

    private fun putBack(items: List<BinItem>, intent: BinIntent) {
        if (items.isEmpty() || current.busy) return
        setState { copy(busy = true, running = intent, note = null) }
        viewModelScope.launch {
            val result = withContext(io) { store.putBack(items) }
            val back = items.filter { it !in result.failed.map { f -> f.first } }
            forgetUndo(back)
            val folders = result.restored.map { parentOf(it) }.distinct()
            val note = BinNote.PutBack(result.restored.size, folders.singleOrNull()?.replace("/", " › "), result.failed.size)
            finish(note, back)
        }
    }

    private fun delete(items: List<BinItem>, all: Boolean, intent: BinIntent) {
        if (items.isEmpty() || current.busy) return
        // The rows go as the shredder starts, not once the disk work and a fresh read are done.
        // Any file that can't be removed comes back with the read in finish().
        setState { copy(busy = true, running = intent, note = null, groups = groups?.without(items), picked = emptySet()) }
        viewModelScope.launch {
            val failed = withContext(io) { store.deleteForGood(items) }
            val gone = items.filter { it !in failed.map { f -> f.first } }
            forgetUndo(gone)
            if (all && failed.isEmpty()) onBinEmptied()
            finish(BinNote.Deleted(gone.size, failed.size), gone)
        }
    }

    /**
     * The work is done: show the result straight away without the [left] files, then read the
     * bins again in the background (a slow NAS can take seconds) to catch anything else.
     */
    private suspend fun finish(note: BinNote, left: List<BinItem>) {
        setState { copy(groups = groups?.without(left), picked = emptySet(), busy = false, running = null, note = note) }
        val read = reads
        val items = withContext(io) { runCatching { store.list() }.getOrNull() } ?: return
        if (read == reads) setState { copy(groups = group(items), picked = picked.filterTo(mutableSetOf()) { p -> items.any { it.placePath == p } }) }
    }

    private fun List<BinGroup>.without(items: List<BinItem>): List<BinGroup> {
        if (items.isEmpty()) return this
        val gone = items.toSet()
        return mapNotNull { g -> g.copy(items = g.items.filterNot { it in gone }).takeIf { it.items.isNotEmpty() } }
    }

    /**
     * These files left the bin, so Undo must not try to move them out again. Drops the undo
     * steps that moved them (or a folder holding them) into the bin, and changes left empty.
     */
    private fun forgetUndo(items: List<BinItem>) {
        if (items.isEmpty()) return
        val paths = items.map { it.placePath }
        fun touches(a: PlannedAction) = a is PlannedAction.Move && paths.any { p -> p == a.to || p.startsWith(a.to + "/") }
        val before = undo.batches.value
        val after = before.mapNotNull { b ->
            if (b.done.none(::touches)) return@mapNotNull b
            val left = b.copy(done = b.done.filterNot(::touches))
            left.takeIf { it.done.any { a -> a !is PlannedAction.Mkdir } }
        }
        if (after != before) undo.set(after)
    }

    companion object {
        private const val DAY_MS = 24L * 60 * 60 * 1000
        private const val BIN_DAYS_MS = 7 * DAY_MS

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]!!
                val graph = AppGraph.get(app)
                BinViewModel(
                    PlacesBinStore.forGraph(graph),
                    graph.undoHistory,
                    onBinEmptied = { if (graph.runner.state.value.chatId != null) graph.runner.addNote("Bin emptied") },
                )
            }
        }
    }
}
