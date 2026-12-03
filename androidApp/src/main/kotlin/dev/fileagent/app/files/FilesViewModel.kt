package dev.fileagent.app.files

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.fileagent.agent.PlannedAction
import dev.fileagent.app.AppGraph
import dev.fileagent.app.data.FileWorkRunner
import dev.fileagent.app.data.UndoHistory
import dev.fileagent.app.mvi.MviViewModel
import dev.fileagent.fs.join
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * A plain file manager over the saved places. Every change runs through the same executor as
 * chat plans and lands in the shared [UndoHistory], so Undo works from either place.
 */
class FilesViewModel(
    private val repo: FilesRepository,
    private val undo: UndoHistory,
    private val work: FileWorkRunner,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val now: () -> Long = System::currentTimeMillis,
) : MviViewModel<FilesState, FilesIntent, FilesEffect>(FilesState()) {

    override fun onIntent(intent: FilesIntent) {
        when (intent) {
            FilesIntent.Opened -> {
                setState { copy(picked = emptySet(), note = null) }
                browse(current.path)
            }
            is FilesIntent.Browse -> browse(intent.path)
            FilesIntent.Back -> when {
                current.picking -> setState { copy(picked = emptySet()) }
                current.atRoot -> sendEffect(FilesEffect.Close)
                else -> browse(current.path.substringBeforeLast('/', ""))
            }
            is FilesIntent.TogglePick -> setState {
                copy(picked = if (intent.path in picked) picked - intent.path else picked + intent.path)
            }
            FilesIntent.ClearPicks -> setState { copy(picked = emptySet()) }
            FilesIntent.PickAll -> setState { copy(picked = shown.orEmpty().map { it.path }.toSet()) }
            FilesIntent.Cut -> setState { copy(clip = picked.toList(), picked = emptySet(), note = null) }
            FilesIntent.CancelClip -> setState { copy(clip = emptyList()) }
            FilesIntent.Paste -> paste()
            FilesIntent.BinPicked -> {
                val picked = current.picked.toList()
                if (picked.isNotEmpty()) run("Moving", "in bin", picked.map { PlannedAction.Delete(it, "Deleted in Files") })
            }
            is FilesIntent.StartRename -> setState { copy(nameDialog = NameDialog.Rename(intent.path)) }
            FilesIntent.StartNewFolder -> setState { copy(nameDialog = NameDialog.NewFolder()) }
            FilesIntent.NameEdited -> setState {
                copy(nameDialog = nameDialog?.let { d -> if (d.problem == null) d else d.clearProblem() })
            }
            is FilesIntent.SubmitName -> submitName(intent.name)
            FilesIntent.CloseNameDialog -> setState { copy(nameDialog = null) }
            FilesIntent.Undo -> undoLast()
            is FilesIntent.SetSort -> setState { copy(sort = intent.sort) }
            is FilesIntent.SetKind -> setState { copy(kind = if (intent.kind == kind) null else intent.kind, picked = emptySet()) }
            FilesIntent.ToggleGrid -> setState { copy(grid = !grid) }
            FilesIntent.TidyHere -> if (!current.atRoot) sendEffect(FilesEffect.TidyFolder(current.path))
            FilesIntent.SharePicked -> {
                val files = current.entries.orEmpty().filter { !it.isDir && it.path in current.picked }.map { it.path }
                if (files.isNotEmpty()) {
                    sendEffect(FilesEffect.Share(files))
                    setState { copy(picked = emptySet()) }
                }
            }
        }
    }

    /** Opens [path]. Keeps the result line when [keepNote], so it shows after a change. */
    private fun browse(path: String, keepNote: Boolean = false) {
        val p = path.trim('/')
        setState { copy(path = p, entries = null, error = null, picked = emptySet(), note = if (keepNote) note else null) }
        viewModelScope.launch {
            val r = withContext(io) { runCatching { repo.list(p) } }
            setState {
                if (this.path != p) {
                    this
                } else {
                    copy(
                        entries = r.getOrDefault(emptyList()),
                        error = r.exceptionOrNull()?.let { e -> e.message ?: "Can't open this folder" } ?: error,
                    )
                }
            }
        }
    }

    private fun paste() {
        val st = current
        if (st.atRoot || st.clip.isEmpty()) return
        val moves = st.clip
            .filter { it.substringBeforeLast('/', "") != st.path }
            .map { PlannedAction.Move(it, join(st.path, it.substringAfterLast('/')), "Moved in Files") }
        setState { copy(clip = emptyList()) }
        if (moves.isNotEmpty()) run("Moving", "moved", moves)
    }

    private fun submitName(raw: String) {
        val dialog = current.nameDialog ?: return
        val name = raw.trim()
        val problem = nameProblem(name) ?: if (dialog is NameDialog.NewFolder && current.atRoot) "Open a place first" else null
        if (problem != null) {
            setState { copy(nameDialog = dialog.withProblem(problem)) }
            return
        }
        setState { copy(nameDialog = null) }
        when (dialog) {
            is NameDialog.Rename -> {
                val to = join(dialog.path.substringBeforeLast('/', ""), name)
                if (to != dialog.path) run("Renaming", "renamed", listOf(PlannedAction.Move(dialog.path, to, "Renamed in Files")))
            }
            is NameDialog.NewFolder ->
                run("Making folder", "folder made", listOf(PlannedAction.Mkdir(join(current.path, name), "Made in Files")))
        }
    }

    /** Runs file manager changes through the same executor as plans, so Undo works. */
    private fun run(verb: String, doneWord: String, actions: List<PlannedAction>) {
        if (current.busy != null) return
        val total = actions.size
        setState { copy(busy = if (total > 1) "$verb 1 of $total" else verb, note = null, error = null) }
        work.run(if (total > 1) "$verb $total files…" else "$verb…", onFailure = { setState { copy(busy = null) } }) {
            val result = withContext(io) {
                repo.apply(actions, now()) { i, n -> if (n > 1) setState { copy(busy = "$verb ${i + 1} of $n") } }
            }
            val done = result.batch.done.size
            if (done > 0) undo.add(result.batch)
            val why = result.failures.firstOrNull()?.second?.take(90)
            setState {
                copy(
                    busy = null,
                    note = when {
                        done == 0 -> null
                        total == 1 -> doneWord.replaceFirstChar { c -> c.uppercase() }
                        else -> "$done $doneWord"
                    },
                    error = why?.let { w -> "${result.failures.size} failed: $w" },
                )
            }
            val err = current.error
            browse(current.path, keepNote = true)
            if (err != null) setState { copy(error = err) }
            err ?: current.note ?: "Done"
        }
    }

    private fun undoLast() {
        val last = undo.last ?: return
        work.run("Putting files back…", onFailure = { setState { copy(busy = null) } }) {
            val problems = withContext(io) { repo.undo(last) }
            undo.dropLast()
            setState { copy(note = null) }
            browse(current.path)
            if (problems.isNotEmpty()) setState { copy(error = "${problems.size} could not be put back") }
            if (problems.isEmpty()) "Undid it" else "${problems.size} could not be put back"
        }
    }

    companion object {
        /** Builds it from the app's graph, for `viewModel(factory = FilesViewModel.Factory)`. */
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val graph = AppGraph.get(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]!!)
                FilesViewModel(graph.filesRepository, graph.undoHistory, graph.fileWork)
            }
        }

        /** Why [name] can't be a file or folder name, or null when it can. */
        fun nameProblem(name: String): String? = when {
            name.isEmpty() -> "Type a name"
            name.any { it in "/\\:*?\"<>|" } -> "Don't use / \\ : * ? \" < > |"
            name == "." || name == ".." -> "Pick another name"
            else -> null
        }
    }
}

private fun NameDialog.withProblem(problem: String): NameDialog = when (this) {
    is NameDialog.Rename -> copy(problem = problem)
    is NameDialog.NewFolder -> copy(problem = problem)
}

private fun NameDialog.clearProblem(): NameDialog = when (this) {
    is NameDialog.Rename -> copy(problem = null)
    is NameDialog.NewFolder -> copy(problem = null)
}
