package dev.fileagent.desktop.update

import dev.fileagent.app.data.SavedValues

/** What the releases page says. */
data class Releases(
    /** Null when this is the newest version. */
    val newer: NewVersion?,
    /** What this version brought. */
    val news: List<String>,
)

/** Where new versions come from. */
interface ReleaseSource {
    /** Throws when the page can't be reached. */
    suspend fun look(build: Int): Releases
}

/** Getting a new version onto this computer. */
interface Installer {
    /** This app's own build number. Null where it can't replace itself. */
    val build: Int?

    /** What stands in the way, known before anything is downloaded. */
    fun obstacle(): UpdateProblem?

    /** Downloads [version] and unpacks it next to the one in use. Null when it is ready. */
    suspend fun prepare(version: NewVersion, onProgress: (Long) -> Unit): UpdateProblem?

    /**
     * Leaves the new version to take this one's place once this app has closed, and opens it if [reopen].
     * Call it last of all. False when that couldn't be started.
     */
    fun swap(reopen: Boolean): Boolean

    /** Clears away what a stopped or finished update left behind. */
    fun tidy()
}

/** What the app remembers about its updates. */
class UpdateMemory(private val saved: SavedValues) {
    var byItself: Boolean
        get() = saved.get("update_by_itself") != "no"
        set(value) = saved.put("update_by_itself" to if (value) null else "no")

    /** The version whose card was closed. */
    var closed: Int?
        get() = saved.get("update_closed")?.toIntOrNull()
        set(value) = saved.put("update_closed" to value?.toString())

    /** The version this app was about to become when it closed. */
    var swappingTo: Int?
        get() = saved.get("update_swapping_to")?.toIntOrNull()
        set(value) = saved.put("update_swapping_to" to value?.toString())
}
