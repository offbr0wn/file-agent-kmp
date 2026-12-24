package dev.fileagent.app.viewer

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.fileagent.app.AppGraph
import dev.fileagent.fs.RandomReader
import dev.fileagent.app.MediaKind
import dev.fileagent.app.data.IncomingFile
import dev.fileagent.app.data.IncomingFiles
import dev.fileagent.app.fileKind
import dev.fileagent.app.mvi.MviViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The built-in viewer: photos, video, audio, text and PDF, from the phone or a NAS. */
class ViewerViewModel(
    private val repo: ViewerRepository,
    private val incoming: IncomingFiles,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) :
    MviViewModel<ViewerState, ViewerIntent, ViewerEffect>(ViewerState()) {
    private var job: Job? = null

    override fun onIntent(intent: ViewerIntent) {
        when (intent) {
            is ViewerIntent.Open -> open(intent.path, intent.fromPlan)
            ViewerIntent.Close -> {
                job?.cancel()
                setState { copy(viewing = null) }
            }
            is ViewerIntent.OpenWith -> sendEffect(ViewerEffect.OpenWith(intent.file))
            is ViewerIntent.OpenExternal -> openExternal(intent.uri)
            ViewerIntent.AskAbout -> current.viewing?.external?.let { f ->
                job?.cancel()
                setState { copy(viewing = null) }
                sendEffect(ViewerEffect.AskAbout(f))
            }
            ViewerIntent.SaveCopy -> saveCopy()
        }
    }

    /** Random access to a NAS file, for the player. A read-only lookup: call off the main thread. */
    fun openReader(path: String): RandomReader? = repo.openReader(path)

    private fun open(path: String, fromPlan: Boolean) {
        job?.cancel()
        val name = path.substringAfterLast('/')
        val kind = fileKind(name)
        val local = repo.localFile(path)
        if (local != null || kind == MediaKind.Video || kind == MediaKind.Audio) {
            setState { copy(viewing = Viewing(path, name, kind, local, fromPlan = fromPlan)) }
            return
        }
        setState { copy(viewing = Viewing(path, name, kind, loading = true, fromPlan = fromPlan)) }
        job = viewModelScope.launch {
            val r = withContext(io) {
                runCatching {
                    repo.download(path) { pct -> update(path) { copy(percent = pct) } }
                }
            }
            update(path) {
                copy(file = r.getOrNull(), loading = false, percent = null, failed = r.isFailure, error = r.exceptionOrNull()?.message)
            }
        }
    }

    /** A file from another app: its name and size first, then a copy to show (or the file itself, when it's on the phone). */
    private fun openExternal(uri: String) {
        job?.cancel()
        val bare = IncomingFile(uri, "")
        setState { copy(viewing = Viewing(uri, "", MediaKind.Other, loading = true, external = bare)) }
        job = viewModelScope.launch {
            val f = withContext(io) { runCatching { incoming.describe(listOf(uri)).first() }.getOrDefault(bare) }
            update(uri) { copy(name = f.name, kind = fileKind(f.name), external = f) }
            val r = withContext(io) {
                runCatching { incoming.viewCopy(f) { pct -> update(uri) { copy(percent = pct) } } }
            }
            update(uri) {
                copy(file = r.getOrNull(), loading = false, percent = null, failed = r.isFailure, error = r.exceptionOrNull()?.message)
            }
        }
    }

    private fun saveCopy() {
        val v = current.viewing ?: return
        val f = v.external ?: return
        if (v.saving || v.savedTo != null) return
        update(v.path) { copy(saving = true, saveFailed = false) }
        viewModelScope.launch {
            val r = withContext(io) { runCatching { incoming.saveCopies(listOf(f)).first() } }
            update(v.path) { copy(saving = false, savedTo = r.getOrNull()?.placePath ?: r.getOrNull()?.folder, saveFailed = r.isFailure) }
        }
    }

    /** Changes the open file only if it is still [path] (the user may have opened another). */
    private fun update(path: String, change: Viewing.() -> Viewing) = setState {
        val v = viewing
        if (v != null && v.path == path) copy(viewing = v.change()) else this
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]!!
                val graph = AppGraph.get(app)
                ViewerViewModel(
                    PlacesViewerRepository({ graph.placesFs() }, graph::localFileFor, app.cacheDir),
                    graph.incomingFiles,
                )
            }
        }
    }
}
