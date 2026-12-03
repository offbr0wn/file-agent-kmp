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

    fun add(batch: UndoBatch) = set(_batches.value + batch)

    fun dropLast() = set(_batches.value.dropLast(1))

    fun set(batches: List<UndoBatch>) {
        save(batches)
        _batches.value = batches
    }
}
