package dev.fileagent.app.ai

import dev.fileagent.app.AppGraph
import dev.fileagent.app.Provider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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
