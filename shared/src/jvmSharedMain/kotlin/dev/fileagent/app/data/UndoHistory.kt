package dev.fileagent.app.data

import dev.fileagent.agent.PlannedAction
import dev.fileagent.agent.UndoAccess
import dev.fileagent.agent.UndoBatch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The changes that can be undone, newest last. Shared by the chat (plans) and the file manager,
 * so Undo in either one sees both. Every change is saved straight away. A save that fails (no room left)
 * is let go: the files did move, so the change must still show, and can be undone until the app closes.
 */
class UndoHistory(load: () -> List<UndoBatch>, private val save: (List<UndoBatch>) -> Unit) {
    private val _batches = MutableStateFlow(load())
    val batches: StateFlow<List<UndoBatch>> = _batches.asStateFlow()

    val last: UndoBatch? get() = _batches.value.lastOrNull()

    @Synchronized
    fun add(batch: UndoBatch) = set(_batches.value + batch)

    /**
     * Takes the newest change out of the history for undoing, or null if there is none.
     * Taking it at once means a second tap (or Undo in the other screen) can't undo the
     * same change twice, or drop an older change that was never put back.
     */
    @Synchronized
    fun takeLast(): UndoBatch? {
        val last = _batches.value.lastOrNull() ?: return null
        set(_batches.value.dropLast(1))
        return last
    }

    /** Takes the change made at [appliedAtMillis] out of the history for undoing, or null if it's gone. */
    @Synchronized
    fun take(appliedAtMillis: Long): UndoBatch? {
        val batch = _batches.value.lastOrNull { it.appliedAtMillis == appliedAtMillis } ?: return null
        set(_batches.value - batch)
        return batch
    }

    /** Puts back a change taken out for undoing that is not undone, or not all of it, where it was among the others. */
    @Synchronized
    fun giveBack(batch: UndoBatch) {
        val now = _batches.value
        val at = now.indexOfFirst { it.appliedAtMillis > batch.appliedAtMillis }.let { if (it < 0) now.size else it }
        set(now.take(at) + batch + now.drop(at))
    }

    @Synchronized
    fun set(batches: List<UndoBatch>) {
        _batches.value = batches
        runCatching { save(batches) }
    }
}

/**
 * "Undo" typed in chat: the AI's undo_last_change tool. Takes from the same [history] as the
 * Undo buttons, so each change is put back once, whichever way the user asks.
 */
class HistoryUndo(private val history: UndoHistory, private val putBack: (UndoBatch) -> List<String>) : UndoAccess {
    override suspend fun undoLast(): String {
        val batch = history.takeLast() ?: return "Nothing to undo: no changes have been applied yet."
        val problems = try {
            putBack(batch)
        } catch (e: Exception) {
            history.add(batch) // nothing was put back: keep it for another try
            throw e
        }
        val files = batch.done.count { it !is PlannedAction.Mkdir }
        val what = "\"${batch.request}\" ($files ${if (files == 1) "file" else "files"})"
        return if (problems.isEmpty()) {
            "Undid $what. Everything is back where it was."
        } else {
            "Undid $what, but ${problems.size} could not be put back: ${problems.first().take(120)}"
        }
    }
}
