package dev.fileagent.desktop.sort

import androidx.lifecycle.viewModelScope
import dev.fileagent.agent.PlannedAction
import dev.fileagent.agent.UndoBatch
import dev.fileagent.app.data.UndoHistory
import dev.fileagent.app.mvi.MviViewModel
import dev.fileagent.desktop.data.Undone
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Quick sort: count, preview, move, undo. Nothing moves before the person presses Move files. */
class SortViewModel(
    private val data: SortData,
    private val history: UndoHistory,
    private val io: CoroutineDispatcher,
    private val now: () -> Long = System::currentTimeMillis,
) : MviViewModel<SortState, SortIntent, SortEffect>(SortState()) {
    private var counting: Job? = null

    init {
        viewModelScope.launch {
            history.batches.collect { all ->
                setState { copy(lastMove = all.lastOrNull()?.let { LastMove(it.files(), it.appliedAtMillis) }) }
            }
        }
    }

    override fun onIntent(intent: SortIntent) {
        when (intent) {
            is SortIntent.FolderShown -> show(intent.path)
            SortIntent.Preview -> preview()
            is SortIntent.TickFolder -> if (!current.busy) setState { copy(preview = preview?.tickFolder(intent.folder)) }
            is SortIntent.Tick -> setState {
                copy(
                    preview = preview?.run {
                        copy(
                            unticked = if (intent.file in
                                unticked
                            ) {
                                unticked - intent.file
                            } else {
                                unticked + intent.file
                            },
                        )
                    },
                )
            }
            SortIntent.Move -> move()
            SortIntent.Close -> if (!current.busy) setState { copy(preview = null, result = null, note = null) }
            is SortIntent.Undo -> undo(intent.at)
        }
    }

    private fun show(path: String) {
        if (path != current.folder) {
            // A plan is about the folder it was made in, so opening another one puts it away.
            setState {
                if (busy) {
                    copy(
                        folder = path,
                        ready = null,
                    )
                } else {
                    copy(folder = path, ready = null, preview = null, result = null, note = null)
                }
            }
        }
        if (path.isEmpty()) return
        counting?.cancel()
        counting = viewModelScope.launch {
            val plan = withContext(io) { runCatching { data.preview(path) }.getOrNull() }
            setState { copy(ready = SortReady(plan?.files?.size ?: 0, plan?.groups?.size ?: 0)) }
        }
    }

    private fun preview() {
        val folder = current.folder
        if (folder.isEmpty() || current.busy) return
        viewModelScope.launch {
            // Made afresh: files may have come or gone since the card was counted.
            val plan = withContext(io) { runCatching { data.preview(folder) }.getOrNull() }
            if (current.folder != folder || current.busy) return@launch
            setState {
                when {
                    plan == null -> copy(note = SortNote.CouldNotRead)
                    plan.files.isEmpty() -> copy(ready = SortReady(0, 0))
                    else -> copy(preview = plan, result = null, note = null)
                }
            }
        }
    }

    private fun move() {
        val plan = current.preview ?: return
        val files = plan.picked
        if (current.busy || files.isEmpty()) return
        setState { copy(moving = MoveProgress(0, files.size), note = null) }
        viewModelScope.launch {
            val at = now()
            val moved = withContext(io) {
                runCatching {
                    data.move(plan.folder, files, at) { done, total -> setState { copy(moving = MoveProgress(done, total)) } }
                        .also { if (it.batch.changesFiles) history.add(it.batch) }
                }.getOrNull()
            }
            setState {
                val result = moved?.takeIf { it.batch.files() > 0 }?.let { m ->
                    val folders = m.batch.done.filterIsInstance<PlannedAction.Move>().map { it.to.substringBeforeLast('/') }.distinct().size
                    SortResult(plan.folder, m.batch.files(), folders, m.failed, at)
                }
                copy(moving = null, preview = null, result = result, note = if (result == null) SortNote.CouldNotMove else null)
            }
            sendEffect(SortEffect.FilesChanged)
        }
    }

    private fun undo(at: Long) {
        if (current.busy) return
        setState { copy(undoing = true) }
        viewModelScope.launch {
            val note = withContext(io) {
                history.take(at)?.let { batch ->
                    // What could not go back stays in the history, for another try once the file is closed or the drive is back.
                    val undone = runCatching { data.undo(batch) }.getOrDefault(Undone(0, batch))
                    undone.left?.let(history::add)
                    SortNote.PutBack(undone.back, batch.files() - undone.back)
                }
            }
            setState { copy(undoing = false, preview = null, result = null, note = note) }
            sendEffect(SortEffect.FilesChanged)
        }
    }

    private fun UndoBatch.files(): Int = done.count { it !is PlannedAction.Mkdir }
}
