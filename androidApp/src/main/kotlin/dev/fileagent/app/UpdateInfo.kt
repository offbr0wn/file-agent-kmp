package dev.fileagent.app

/**
 * A newer build of the app. [build] is its version code, so its name is "1.0.<build>".
 * [url] and [bytes] are only known for the GitHub version. [ready] is true when it is already
 * downloaded and only needs installing (Play keeps a download across app restarts).
 */
data class UpdateInfo(val build: Int, val notes: String = "", val url: String = "", val bytes: Long = 0, val ready: Boolean = false) {
    val version get() = "1.0.$build"
}
