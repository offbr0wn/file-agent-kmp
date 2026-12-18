package dev.fileagent.app.ai

import dev.fileagent.app.LocalModelState
import dev.fileagent.app.ModelInfo
import dev.fileagent.app.Provider

/** Which AI is used, the saved keys and models for each one, and the on-phone model. */
data class AiState(
    val active: ActiveAi,
    /** AIs with a saved key. File Agent AI always has one; the on-phone AI once it's downloaded. */
    val keyed: Set<Provider> = emptySet(),
    /** The last 4 characters of each saved key, so the user can see it's there. */
    val keyEndings: Map<Provider, String> = emptyMap(),
    /** The picked model id for each AI. */
    val chosen: Map<Provider, String> = emptyMap(),
    /** Models each AI offers: the last fetched list, or the built-in one. */
    val modelLists: Map<Provider, List<ModelInfo>> = emptyMap(),
    val modelsLoading: Boolean = false,
    /** The last model list fetch failed (wrong key, wrong address, no internet). */
    val modelsFailed: Boolean = false,
    /** The own-key AI to show first: the one a key was last saved for. */
    val ownKeyProvider: Provider = Provider.DeepSeek,
    /** The address of an Other (OpenAI-compatible) server. */
    val customBaseUrl: String = "",
    /** The on-phone AI model: not there, downloading, or ready. */
    val localModel: LocalModelState = LocalModelState(),
    /** Phone memory in GB, to warn when the on-phone AI may not fit. */
    val ramGb: Int = 0,
    /** Why the on-phone download couldn't start, e.g. not enough space. */
    val localProblem: LocalProblem? = null,
    /** The on-phone model is being deleted: Delete shows a spinner, Use on-phone AI waits. */
    val removingLocal: Boolean = false,
) {
    fun hasKey(p: Provider) = p in keyed

    fun keyEnding(p: Provider) = keyEndings[p].orEmpty()

    fun modelFor(p: Provider) = chosen[p].orEmpty()

    fun modelsFor(p: Provider) = modelLists[p] ?: p.defaults

    fun modelInfo(p: Provider, id: String) = modelInfo(modelsFor(p), p, id)
}

sealed interface AiIntent {
    /** Makes [provider] the active AI, saving [key] first. A blank key keeps the saved one. */
    data class SaveKey(val provider: Provider, val key: String = "") : AiIntent

    /** Saves a typed key without switching AI (the sheet was closed without tapping Save). */
    data class KeepKey(val provider: Provider, val key: String) : AiIntent

    /** Asks the AI for its live model list. [key] lets the sheet try a key before saving it. */
    data class RefreshModels(val provider: Provider, val key: String? = null) : AiIntent

    data class SetModel(val provider: Provider, val model: String) : AiIntent

    data class SetCustomBaseUrl(val url: String) : AiIntent

    /** Starts the one-time on-phone model download. */
    data object DownloadLocalModel : AiIntent

    /** Stops a download, or deletes the model to free its space. */
    data object RemoveLocalModel : AiIntent
}

/** Why the on-phone model's download didn't start. The screen picks the words. */
enum class LocalProblem { NoRoom, CouldNotStart }
