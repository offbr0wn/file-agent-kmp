package dev.fileagent.app.update

import dev.fileagent.app.account.Store

/**
 * A newer build of the app. [build] is its version code, so its name is "1.0.<build>".
 * [url] and [bytes] are only known for the GitHub version. [ready] is true when it is already
 * downloaded and only needs installing (Play keeps a download across app restarts).
 */
data class UpdateInfo(val build: Int, val notes: String = "", val url: String = "", val bytes: Long = 0, val ready: Boolean = false) {
    val version get() = "1.0.$build"
}

/**
 * Play in-app update error codes that only mean "this copy can't be updated through Play":
 * the app wasn't installed from Play for this account (-10), or the Play Store app is missing
 * or isn't the official one (-9), as on sideloaded installs and Play's pre-launch test devices.
 * They are expected, so they aren't crash reports. Values match Play's InstallErrorCode.
 */
object PlayUpdateErrors {
    const val PLAY_STORE_NOT_FOUND = -9
    const val APP_NOT_OWNED = -10
    const val INSTALL_NOT_ALLOWED = -6

    fun isNotFromPlay(errorCode: Int) = errorCode == APP_NOT_OWNED || errorCode == PLAY_STORE_NOT_FOUND

    /**
     * Play won't update right now because of the phone's state (low battery, low storage, or a
     * test device that blocks installs, like Play's pre-launch devices) (-6). Expected, not a crash.
     */
    fun isDeviceNotReady(errorCode: Int) = errorCode == INSTALL_NOT_ALLOWED
}
