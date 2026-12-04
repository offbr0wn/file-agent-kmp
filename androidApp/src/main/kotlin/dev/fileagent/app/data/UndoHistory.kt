package dev.fileagent.app.data

import dev.fileagent.agent.UndoBatch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The changes that can be undone, newest last. Shared by the chat (plans) and the file manager,
 * so Undo in either one sees both. Every change is saved straight away.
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

    @Synchronized
    fun set(batches: List<UndoBatch>) {
        save(batches)
        _batches.value = batches
    }
}
