package dev.fileagent.app.settings

import dev.fileagent.app.ReplyStyle
import dev.fileagent.app.ThemeMode
import dev.fileagent.app.UpdateInfo

/** App preferences, updates, the bin and the crash note. */
data class SettingsState(
    /** "system", "light" or "dark". */
    val theme: ThemeMode = ThemeMode.System,
    /** Reading size multiplier. */
    val textScale: Float = 1f,
    /** "short" or "detailed" replies. */
    val replyStyle: ReplyStyle = ReplyStyle.Short,
    /** First-run guide finished. */
    val onboarded: Boolean = true,
    val autoSort: Boolean = false,
    /** e.g. "1.0.142". */
    val appVersion: String = "",
    /** A newer build that can be installed. */
    val update: UpdateInfo? = null,
    /** "Checking", "Downloading 40%", "Up to date" or a short problem. Null when idle. */
    val updateStatus: String? = null,
    val updateBusy: Boolean = false,
    /** What is in the bins of the saved places (files, bytes). Null until counted. */
    val bin: Pair<Int, Long>? = null,
    /** Why the app closed last time, if it crashed. */
    val crash: String? = null,
)

sealed interface SettingsIntent {
    data class SetTheme(val theme: ThemeMode) : SettingsIntent

    data class SetTextScale(val scale: Float) : SettingsIntent

    data class SetReplyStyle(val style: ReplyStyle) : SettingsIntent

    data object FinishOnboarding : SettingsIntent

    data class SetAutoSort(val on: Boolean) : SettingsIntent

    /** Looks for a newer build. [quiet] (on app start) shows nothing unless there is one. */
    data class CheckUpdate(val quiet: Boolean = false) : SettingsIntent

    /** Downloads the update, then opens Android's install screen. */
    data object InstallUpdate : SettingsIntent

    data object CountBin : SettingsIntent

    /** Permanently removes everything in the bins. Undo for those deletes stops working. */
    data object EmptyBin : SettingsIntent

    data object ClearCrash : SettingsIntent
}

/** Settings has no one-off effects yet. */
sealed interface SettingsEffect
