package dev.fileagent.app.autotidy

import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.fileagent.app.AppGraph
import dev.fileagent.app.mvi.MviViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Auto-tidy: which folders it sorts each evening, and the "here's what I tidied" card. */
class AutoTidyViewModel(
    private val repo: AutoTidyRepository,
    private val files: AutoTidyFiles,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : MviViewModel<AutoTidyState, AutoTidyIntent, AutoTidyEffect>(AutoTidyState(folders = repo.folders.value, report = repo.report.value)) {
    private var candidates: List<String> = emptyList()

    init {
        viewModelScope.launch {
            combine(repo.folders, repo.report) { f, r -> f to r }.collect { (f, r) ->
                setState { copy(folders = f, report = r, rows = rowsFor(f)) }
            }
        }
        onIntent(AutoTidyIntent.Load)
    }

    override fun onIntent(intent: AutoTidyIntent) {
        when (intent) {
            AutoTidyIntent.Load -> viewModelScope.launch {
                candidates = withContext(io) { files.candidates() }
                setState { copy(rows = rowsFor(folders)) }
            }
            is AutoTidyIntent.SetOn -> viewModelScope.launch {
                val byMonth = intent.on && withContext(io) { files.photosOnly(intent.path) }
                withContext(io) { repo.setOn(intent.path, intent.on, byMonth) }
            }
            is AutoTidyIntent.SetByMonth -> viewModelScope.launch {
                withContext(io) { repo.setByMonth(intent.path, intent.byMonth) }
            }
            AutoTidyIntent.Undo -> undo()
            AutoTidyIntent.Dismiss -> {
                setState { copy(undone = null, undoGone = false) }
                viewModelScope.launch { withContext(io) { repo.markSeen() } }
            }
        }
    }

    private fun undo() {
        val report = current.report ?: return
        if (current.undoing) return
        setState { copy(undoing = true, undoGone = false, undone = null) }
        viewModelScope.launch {
            val back = withContext(io) { runCatching { files.undo(report.at) } }
            // It broke before anything moved, and can still be undone: the card stays for another try.
            if (back.isFailure) return@launch setState { copy(undoing = false) }
            // Either way the card's run is over: undone now, or no longer undoable.
            withContext(io) { repo.setReport(null) }
            setState { copy(undoing = false, undoGone = back.getOrNull() == null, undone = back.getOrNull()) }
        }
    }

    /** The phone places first, then any other folder turned on (from Files), in the order it was added. */
    private fun rowsFor(folders: List<TidyFolder>): List<TidyFolderRow> {
        val byPath = folders.associateBy { it.path }
        val paths = candidates + folders.map { it.path }.filterNot { it in candidates }
        return paths.map { p -> TidyFolderRow(p, p in byPath, byPath[p]?.byMonth ?: false) }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = this[androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]!!
                val graph = AppGraph.get(app)
                AutoTidyViewModel(graph.autoTidy, GraphAutoTidyFiles(graph))
            }
        }
    }
}
