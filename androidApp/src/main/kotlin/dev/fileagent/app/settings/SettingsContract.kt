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
    /** Where checking for and getting a newer version is. */
    val update: UpdateStep = UpdateStep.Idle,
    /** Look for a newer version each time the app opens. */
    val autoCheckUpdates: Boolean = true,
    /** The app-open check found this version: shown once over the chat. */
    val updateNotice: UpdateInfo? = null,
    /** True when a restart finishes an update (Play); false when Android's install screen does (GitHub). */
    val restartsToInstall: Boolean = true,
    /** What is in the bins of the saved places (files, bytes). Null until counted. */
    val bin: Pair<Int, Long>? = null,
    /** Why the app closed last time, if it crashed. */
    val crash: String? = null,
)

/** Steps of an app update, as Settings > App shows them. */
sealed interface UpdateStep {
    data object Idle : UpdateStep

    data object Checking : UpdateStep

    data object UpToDate : UpdateStep

    /** Couldn't check or download, with a short reason. */
    data class Failed(val reason: String) : UpdateStep

    data class Available(val info: UpdateInfo) : UpdateStep

    data class Downloading(val info: UpdateInfo, val percent: Int) : UpdateStep

    /** Downloaded: a restart (Play) or Android's install screen (GitHub) finishes it. */
    data class Ready(val info: UpdateInfo) : UpdateStep
}

sealed interface SettingsIntent {
    data class SetTheme(val theme: ThemeMode) : SettingsIntent

    data class SetTextScale(val scale: Float) : SettingsIntent

    data class SetReplyStyle(val style: ReplyStyle) : SettingsIntent

    data object FinishOnboarding : SettingsIntent

    data class SetAutoSort(val on: Boolean) : SettingsIntent

    /** Looks for a newer build. [quiet] (on app start) shows nothing unless there is one. */
    data class CheckUpdate(val quiet: Boolean = false) : SettingsIntent

    /** Downloads the update (Play asks first), then the GitHub version opens Android's install screen. */
    data object InstallUpdate : SettingsIntent

    /** Installs a downloaded update: Play restarts the app, the GitHub version opens Android's install screen. */
    data object FinishUpdate : SettingsIntent

    data class SetAutoCheckUpdates(val on: Boolean) : SettingsIntent

    /** Hides the "New version out" notice. [later]: don't show it again for this version. */
    data class HideUpdateNotice(val later: Boolean) : SettingsIntent

    data object CountBin : SettingsIntent

    /** Permanently removes everything in the bins. Undo for those deletes stops working. */
    data object EmptyBin : SettingsIntent

    data object ClearCrash : SettingsIntent
}

/** Settings has no one-off effects yet. */
sealed interface SettingsEffect
