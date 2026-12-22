package dev.fileagent.desktop.ai

import dev.fileagent.app.Provider

/** Why a key wasn't saved. */
enum class KeyProblem {
    /** Too short, or has gaps in it. */
    NotAKey,

    /** The address of another AI must start with https. */
    NotAnAddress,

    /** The AI turned the key down, or could not be reached. */
    NotAccepted,

    /** This computer could not lock it, so it was not kept. */
    CouldNotLock,
}

data class AiState(
    /** Who answers now. */
    val provider: Provider = Provider.Hosted,
    /** Settings shows in the middle of the window. */
    val settingsOpen: Boolean = false,
    /** "Your own key" is opened up, to pick a company and paste a key. */
    val keyOpen: Boolean = false,
    /** The company picked there, and whether a key for it is already saved. */
    val keyProvider: Provider = Provider.Claude,
    val keySaved: Boolean = false,
    val address: String = "",
    val saving: Boolean = false,
    val problem: KeyProblem? = null,
    /** The free AI on this computer. Not shown where it can't run. */
    val localFits: Boolean = false,
    val local: LocalModelState = LocalModelState(),
)

sealed interface AiIntent {
    data object OpenSettings : AiIntent
    data object CloseSettings : AiIntent
    data object UseFileAgent : AiIntent

    /** Uses the saved key, or opens Settings to paste one. */
    data object UseOwnKey : AiIntent
    data class PickCompany(val provider: Provider) : AiIntent

    /** [address] is only for an AI that isn't in the list. */
    data class SaveKey(val key: String, val address: String = "") : AiIntent
    data object GetKey : AiIntent

    /** Uses the AI on this computer, or starts its download and opens Settings to show it. */
    data object UseComputer : AiIntent
    data object StopDownload : AiIntent
}

sealed interface AiEffect {
    /** Open this page in the person's browser. */
    data class OpenPage(val url: String) : AiEffect
}
