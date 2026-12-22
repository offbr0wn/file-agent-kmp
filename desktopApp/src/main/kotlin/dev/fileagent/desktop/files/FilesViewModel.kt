package dev.fileagent.desktop.files

import androidx.lifecycle.viewModelScope
import dev.fileagent.app.mvi.MviViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The sidebar and the file list: which folder is open, and what is in it. */
class FilesViewModel(private val data: FilesData, private val io: CoroutineDispatcher) :
    MviViewModel<FilesState, FilesIntent, FilesEffect>(FilesState()) {
    private var loading: Job? = null
    private var counting: Job? = null

    init {
        viewModelScope.launch {
            data.places.collect { places ->
                setState { copy(places = places) }
                val open = current.path.substringBefore('/')
                when {
                    places.isEmpty() -> setState { FilesState() }
                    // The open folder is no longer one the app may see (or nothing is open yet).
                    places.none { it.name == open } -> {
                        setState { copy(back = emptyList(), forward = emptyList()) }
                        show(places.first().name)
                    }
                    else -> refresh()
                }
            }
        }
    }

    override fun onIntent(intent: FilesIntent) {
        when (intent) {
            is FilesIntent.Open -> open(intent.path)
            is FilesIntent.OpenFile -> viewModelScope.launch {
                val opened = withContext(io) { data.open(intent.path) }
                setState { copy(problem = if (opened) null else FilesProblem.CannotOpen) }
            }
            is FilesIntent.Select -> setState { copy(selected = intent.path) }
            is FilesIntent.Search -> setState { copy(query = intent.query) }
            FilesIntent.Back -> current.back.lastOrNull()?.let { to ->
                setState { copy(back = back.dropLast(1), forward = forward + path) }
                show(to)
            }
            FilesIntent.Forward -> current.forward.lastOrNull()?.let { to ->
                setState { copy(forward = forward.dropLast(1), back = back + path) }
                show(to)
            }
            FilesIntent.Refresh -> refresh()
        }
    }

    private fun open(path: String) {
        if (path == current.path) return refresh()
        setState { copy(back = if (this.path.isEmpty()) back else back + this.path, forward = emptyList()) }
        show(path)
    }

    private fun show(path: String) {
        setState { copy(path = path, entries = null, itemCounts = emptyMap(), query = "", selected = null, problem = null) }
        refresh()
    }

    private fun refresh() {
        val path = current.path.ifEmpty { return }
        // Only the newest look at the disk counts: a slow folder must not replace the one opened after it.
        loading?.cancel()
        loading = viewModelScope.launch {
            when (val listing = withContext(io) { data.list(path) }) {
                is Listing.Failed -> setState { copy(entries = emptyList(), itemCounts = emptyMap(), problem = listing.problem) }
                is Listing.Files -> {
                    val sorted = listing.entries.sortedWith(compareBy({ !it.isDir }, { -it.modifiedMillis }))
                    setState {
                        copy(entries = sorted, selected = selected?.takeIf { s -> sorted.any { it.path == s } }, problem = null)
                    }
                    val counts = withContext(io) {
                        sorted.filter { it.isDir }.mapNotNull { dir -> data.itemCount(dir.path)?.let { dir.path to it } }.toMap()
                    }
                    setState { copy(itemCounts = counts) }
                }
            }
        }
        counting?.cancel()
        counting = viewModelScope.launch {
            val names = current.places.map { it.name }
            val counts = withContext(io) { names.mapNotNull { name -> data.looseFiles(name)?.let { name to it } }.toMap() }
            setState { copy(looseCounts = counts) }
        }
    }
}
