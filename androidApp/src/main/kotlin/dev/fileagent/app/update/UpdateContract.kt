package dev.fileagent.app.update

import dev.fileagent.app.UpdateInfo

/** In-app updates: the installed version, a check or download in progress, and the app-open notice. */
data class UpdateState(
    /** e.g. "1.0.142". */
    val appVersion: String = "",
    /** Where checking for and getting a newer version is. */
    val step: UpdateStep = UpdateStep.Idle,
    /** Look for a newer version each time the app opens. */
    val autoCheck: Boolean = true,
    /** The app-open check found this version: shown once over the chat. */
    val notice: UpdateInfo? = null,
    /** True when a restart finishes an update (Play); false when Android's install screen does (GitHub). */
    val restartsToInstall: Boolean = true,
)

/** Steps of an app update, as Settings > App shows them. */
sealed interface UpdateStep {
    data object Idle : UpdateStep

    data object Checking : UpdateStep

    data object UpToDate : UpdateStep

    /**
     * Couldn't check or download. [reason] is the short reason when there is one; without it the
     * screen says "can't check" ([whileChecking]) or "update failed".
     */
    data class Failed(val reason: String?, val whileChecking: Boolean = false) : UpdateStep

    data class Available(val info: UpdateInfo) : UpdateStep

    data class Downloading(val info: UpdateInfo, val percent: Int) : UpdateStep

    /** Downloaded: a restart (Play) or Android's install screen (GitHub) finishes it. */
    data class Ready(val info: UpdateInfo) : UpdateStep
}

sealed interface UpdateIntent {
    /** Looks for a newer build. [quiet] (on app start) shows nothing unless there is one. */
    data class Check(val quiet: Boolean = false) : UpdateIntent

    /** Downloads the update (Play asks first), then the GitHub version opens Android's install screen. */
    data object Install : UpdateIntent

    /** Installs a downloaded update: Play restarts the app, the GitHub version opens Android's install screen. */
    data object Finish : UpdateIntent

    data class SetAutoCheck(val on: Boolean) : UpdateIntent

    /** Hides the "New version out" notice. [later]: don't show it again for this version. */
    data class HideNotice(val later: Boolean) : UpdateIntent
}

/** Updates have no one-off effects. */
sealed interface UpdateEffect
