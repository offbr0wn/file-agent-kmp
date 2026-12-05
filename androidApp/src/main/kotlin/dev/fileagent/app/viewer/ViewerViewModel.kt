package dev.fileagent.app.viewer

import android.media.MediaDataSource
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.fileagent.app.AppGraph
import dev.fileagent.app.MediaKind
import dev.fileagent.app.fileKind
import dev.fileagent.app.mvi.MviViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The built-in viewer: photos, video, audio, text and PDF, from the phone or a NAS. */
class ViewerViewModel(private val repo: ViewerRepository, private val io: CoroutineDispatcher = Dispatchers.IO) :
    MviViewModel<ViewerState, ViewerIntent, ViewerEffect>(ViewerState()) {
    private var job: Job? = null

    override fun onIntent(intent: ViewerIntent) {
        when (intent) {
            is ViewerIntent.Open -> open(intent.path)
            ViewerIntent.Close -> {
                job?.cancel()
                setState { copy(viewing = null) }
            }
            is ViewerIntent.OpenWith -> sendEffect(ViewerEffect.OpenWith(intent.file))
        }
    }

    /** A stream for playing a NAS file. Call off the main thread. */
    fun mediaSource(path: String): MediaDataSource? = repo.mediaSource(path)

    private fun open(path: String) {
        job?.cancel()
        val name = path.substringAfterLast('/')
        val kind = fileKind(name)
        val local = repo.localFile(path)
        if (local != null || kind == MediaKind.Video || kind == MediaKind.Audio) {
            setState { copy(viewing = Viewing(path, name, kind, local)) }
            return
        }
        setState { copy(viewing = Viewing(path, name, kind, loading = true)) }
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
                ViewerViewModel(PlacesViewerRepository({ graph.placesFs() }, graph::localFileFor, app.cacheDir))
            }
        }
    }
}
