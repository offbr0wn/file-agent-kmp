package dev.fileagent.app.ai

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.fileagent.app.AppGraph
import dev.fileagent.app.LocalModelState
import dev.fileagent.app.ModelStatus
import dev.fileagent.app.Provider
import dev.fileagent.app.startingModel
import dev.fileagent.app.mvi.MviViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Picking the AI: File Agent AI, your own key, or on the phone, and which model. */
class AiViewModel(
    private val repo: AiRepository,
    private val local: LocalAi,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    /** True while the app is on screen. The download check pauses while it isn't. */
    private val foreground: StateFlow<Boolean> = MutableStateFlow(true),
) :
    MviViewModel<AiState, AiIntent, Nothing>(AiState(active = repo.active.value)) {
    private val settings get() = repo.settings

    init {
        viewModelScope.launch { repo.active.collect { a -> setState { copy(active = a) } } }
        setState { copy(ramGb = local.ramGb) }
        reload()
        watchLocalModel()
        // Keep the model list (and which ones see pictures) up to date.
        val p = settings.provider
        if (settings.keyFor(p).isNotBlank()) refreshModels(p, null)
    }

    override fun onIntent(intent: AiIntent) {
        when (intent) {
            is AiIntent.SaveKey -> saveKey(intent.provider, intent.key)
            is AiIntent.KeepKey -> if (intent.key.isNotBlank()) {
                settings.setKey(intent.provider, intent.key)
                reload()
            }
            is AiIntent.RefreshModels -> refreshModels(intent.provider, intent.key)
            is AiIntent.SetModel -> if (intent.model.isNotBlank()) {
                settings.setModel(intent.provider, intent.model)
                synced()
            }
            is AiIntent.SetCustomBaseUrl -> {
                settings.customBaseUrl = intent.url
                setState { copy(customBaseUrl = intent.url) }
            }
            AiIntent.DownloadLocalModel -> downloadLocalModel()
            AiIntent.RemoveLocalModel -> removeLocalModel()
        }
    }

    /** Copies the saved keys, models and lists into the state. */
    private fun reload() {
        val all = Provider.entries
        val keys = all.associateWith { settings.keyFor(it) }
        setState {
            copy(
                keyed = keys.filterValues { it.isNotBlank() }.keys,
                keyEndings = keys.mapValues { (_, k) -> k.takeIf { it.length >= 8 }?.takeLast(4).orEmpty() },
                chosen = all.associateWith { settings.modelFor(it) },
                modelLists = all.associateWith { settings.models(it) },
                ownKeyProvider = settings.ownKeyProvider,
                customBaseUrl = settings.customBaseUrl,
            )
        }
    }

    /** A saved choice changed: refresh this screen and the chat's active AI. */
    private fun synced() {
        reload()
        repo.sync()
    }

    private fun saveKey(provider: Provider, key: String) {
        val newKey = key.isNotBlank()
        // A key that couldn't be locked isn't saved, so don't switch to an AI with no key.
        if (newKey && !settings.setKey(provider, key)) return reload()
        settings.provider = provider
        synced()
        if (newKey) refreshModels(provider, null)
    }

    private fun refreshModels(provider: Provider, key: String?) {
        val k = key?.takeIf { it.isNotBlank() } ?: settings.keyFor(provider)
        if (k.isBlank()) return
        setState { copy(modelsLoading = true, modelsFailed = false) }
        viewModelScope.launch {
            val fresh = settings.refreshModels(provider, k)
            // A built-in pick the AI doesn't list (renamed or retired): move to its newest model
            // (for Gemini, its newest Flash, which free keys can use). A model the user typed is left alone.
            val current = settings.modelFor(provider)
            val builtIn = current.isBlank() || provider.defaults.any { it.id == current }
            val next = fresh?.let { startingModel(provider, it) }
            if (next != null && fresh.none { it.id == current } && builtIn) {
                settings.setModel(provider, next.id)
            }
            setState { copy(modelsLoading = false, modelsFailed = fresh == null) }
            synced()
        }
    }

    private var localJob: Job? = null

    /** Keeps the model's state fresh while it downloads, and turns the AI on when it lands. */
    private fun watchLocalModel() {
        localJob?.cancel()
        localJob = viewModelScope.launch {
            while (true) {
                // The download carries on by itself; only the progress check waits for the app.
                foreground.first { it }
                val st = withContext(io) { local.state() }
                setState { copy(localModel = st) }
                repo.setLocalReady(st.status == ModelStatus.Ready)
                if (st.status != ModelStatus.Downloading) break
                delay(1000)
            }
            reload()
        }
    }

    private fun removeLocalModel() {
        if (current.removingLocal) return
        localJob?.cancel()
        setState { copy(removingLocal = true, localProblem = null) }
        viewModelScope.launch {
            val started = System.currentTimeMillis()
            runCatching { local.remove() }
            // A fast delete still shows "Deleting…" long enough to be seen.
            delay((MIN_BUSY_MS - (System.currentTimeMillis() - started)).coerceAtLeast(0))
            val st = withContext(io) { local.state() }
            setState { copy(localModel = st, removingLocal = false) }
            // If the on-phone AI was the one in use, the chat now asks to set up an AI again.
            repo.setLocalReady(st.status == ModelStatus.Ready)
            watchLocalModel()
        }
    }

    private fun downloadLocalModel() {
        val problem = when {
            !local.hasRoom -> "Not enough free space. It needs about 3 GB."
            runCatching { local.start() }.isFailure -> "Couldn't start the download"
            else -> null
        }
        setState { copy(localProblem = problem) }
        if (problem != null) return
        setState { copy(localModel = LocalModelState(ModelStatus.Downloading)) }
        watchLocalModel()
    }

    companion object {
        private const val MIN_BUSY_MS = 600L

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val graph = AppGraph.get(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]!!)
                AiViewModel(graph.aiRepository, GraphLocalAi(graph), foreground = graph.foreground)
            }
        }
    }
}
