package dev.fileagent.app.ai

import dev.fileagent.app.AppGraph
import dev.fileagent.app.LocalModelState
import dev.fileagent.app.ModelInfo
import dev.fileagent.app.Provider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/** The AI choices saved on the phone: which provider, its key, its model. */
interface AiSettings {
    var provider: Provider

    /** The saved key ("" when none). File Agent AI and a ready on-phone AI count as having one. */
    fun keyFor(p: Provider): String

    /** Saves [key] locked. False when it couldn't be locked, so nothing was saved. */
    fun setKey(p: Provider, key: String): Boolean

    /** The own-key AI the user last saved a key for. */
    val ownKeyProvider: Provider

    /** The address of an Other (OpenAI-compatible) server. */
    var customBaseUrl: String

    fun modelFor(p: Provider): String

    fun setModel(p: Provider, model: String)

    /** The last fetched model list, or the built-in one. */
    fun models(p: Provider): List<ModelInfo>

    /** Fetches the live model list. Null (keeping the old list) when it fails. */
    suspend fun refreshModels(p: Provider, key: String): List<ModelInfo>?
}

class GraphAiSettings(private val graph: AppGraph) : AiSettings {
    override var provider by graph::provider

    override fun keyFor(p: Provider) = graph.keyFor(p)

    override fun setKey(p: Provider, key: String) = graph.setKey(p, key)

    override val ownKeyProvider get() = graph.ownKeyProvider

    override var customBaseUrl by graph::customBaseUrl

    override fun modelFor(p: Provider) = graph.modelFor(p)

    override fun setModel(p: Provider, model: String) = graph.setModel(p, model)

    override fun models(p: Provider) = graph.models.list(p)

    override suspend fun refreshModels(p: Provider, key: String) = graph.models.refresh(p, key)
}

/** The on-phone AI model file. */
interface LocalAi {
    /** Phone memory in GB, to warn when the model may not fit. */
    val ramGb: Int

    /** Enough free space for the download. */
    val hasRoom: Boolean

    /** Blocking: not there, downloading, or ready. */
    fun state(): LocalModelState

    /** Starts the one-time download. Throws if it can't. */
    fun start()

    /** Stops a download, or deletes the model to free its space. */
    suspend fun remove()
}

class GraphLocalAi(private val graph: AppGraph) : LocalAi {
    override val ramGb get() = graph.localModel.ramGb
    override val hasRoom get() = graph.localModel.hasRoom

    override fun state() = graph.localModel.state()

    override fun start() = graph.localModel.start()

    override suspend fun remove() = withContext(Dispatchers.IO) {
        // Closing the engine and deleting a 2.6 GB file both block, so neither runs on the main thread.
        graph.localLlm.unload()
        graph.localModel.cancel()
    }
}

/** The AI the chat talks to right now. */
data class ActiveAi(
    val provider: Provider,
    val hasKey: Boolean,
    /** Model id sent to the provider, its short name, and whether it can see pictures (null: unknown). */
    val model: String,
    val modelName: String,
    val modelVision: Boolean?,
)

/** The active AI, shared by the chat (to send) and the AI settings (to change it). */
class AiRepository(val settings: AiSettings) {
    private val _active = MutableStateFlow(read())
    val active: StateFlow<ActiveAi> = _active.asStateFlow()

    private fun read(hasKey: Boolean? = null): ActiveAi {
        val p = settings.provider
        val info = modelInfo(settings.models(p), p, settings.modelFor(p))
        return ActiveAi(p, hasKey ?: settings.keyFor(p).isNotBlank(), info.id, info.name, info.vision)
    }

    /** Re-reads the saved choices after a change. */
    fun sync() {
        _active.value = read()
    }

    /** The on-phone model finished or went away: it is the key when it's the active AI. */
    fun setLocalReady(ready: Boolean) {
        if (_active.value.provider == Provider.Local) _active.value = read(hasKey = ready)
    }
}

/** Info for [id] in [list]; a typed name never seen gets a pretty name and unknown vision. */
fun modelInfo(list: List<ModelInfo>, p: Provider, id: String): ModelInfo =
    list.firstOrNull { it.id == id } ?: p.defaults.firstOrNull { it.id == id } ?: ModelInfo(id, dev.fileagent.app.prettyModelName(id), null)
