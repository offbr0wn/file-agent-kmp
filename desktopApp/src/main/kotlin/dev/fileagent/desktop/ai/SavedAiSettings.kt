package dev.fileagent.desktop.ai

import dev.fileagent.app.Provider
import dev.fileagent.app.ai.AiSettings
import dev.fileagent.app.ai.ModelCatalog
import dev.fileagent.app.ai.ModelInfo
import dev.fileagent.app.data.SavedValues
import dev.fileagent.app.data.SecretLock
import io.ktor.client.HttpClient

/** The AI choices kept on this computer. Keys are locked, and only ever sent to the AI they belong to. */
class SavedAiSettings(
    http: HttpClient,
    private val saved: SavedValues,
    private val lock: SecretLock,
    private val localReady: () -> Boolean,
) : AiSettings {
    private val catalog = ModelCatalog(http, saved) { if (it == Provider.Custom) customBaseUrl else it.baseUrl }

    override var provider: Provider
        get() = named(saved.get("provider")) ?: Provider.Hosted
        set(value) = saved.put("provider" to value.name)

    override fun keyFor(p: Provider): String = when {
        p == Provider.Hosted -> "hosted"
        p == Provider.Local -> if (localReady()) "local" else ""
        else -> lock.open(saved.get("api_key_${p.name}").orEmpty())
    }

    override fun setKey(p: Provider, key: String): Boolean {
        val sealed = lock.seal(key.trim()).takeIf { p.ownKey } ?: return false
        saved.put("api_key_${p.name}" to sealed, "own_key_provider" to p.name)
        return true
    }

    override val ownKeyProvider: Provider get() = named(saved.get("own_key_provider"))?.takeIf { it.ownKey } ?: Provider.Claude

    override var customBaseUrl: String
        get() = saved.get("base_url_Custom").orEmpty()
        set(value) = saved.put("base_url_Custom" to value.trim().trimEnd('/'))

    override fun modelFor(p: Provider): String = saved.get("model_${p.name}")?.takeIf { it.isNotBlank() } ?: p.model

    override fun setModel(p: Provider, model: String) = saved.put("model_${p.name}" to model.trim())

    override fun models(p: Provider): List<ModelInfo> = catalog.list(p)

    override suspend fun refreshModels(p: Provider, key: String): List<ModelInfo>? = catalog.refresh(p, key)

    private fun named(name: String?): Provider? = Provider.entries.firstOrNull { it.name == name }
}
