package dev.fileagent.desktop.files

import dev.fileagent.desktop.data.Place
import dev.fileagent.fs.FileEntry

data class FilesState(
    val places: List<Place> = emptyList(),
    /** Files sitting loose in each place, by place name, for the sidebar. */
    val looseCounts: Map<String, Int> = emptyMap(),
    /** The open folder, such as "Downloads/Invoices". */
    val path: String = "",
    /** What is in it, folders first, newest first. Null while loading. */
    val entries: List<FileEntry>? = null,
    /** How many things are in each folder of [entries], by path. */
    val itemCounts: Map<String, Int> = emptyMap(),
    val query: String = "",
    /** The highlighted row. */
    val selected: String? = null,
    val back: List<String> = emptyList(),
    val forward: List<String> = emptyList(),
    val problem: FilesProblem? = null,
) {
    /** The rows to draw: everything, or what the search box matches. */
    val shown: List<FileEntry> = entries.orEmpty().filter { it.name.contains(query.trim(), ignoreCase = true) }
}

enum class FilesProblem {
    /** The computer won't let the app into this folder. */
    NoAccess,

    /** The folder was moved, renamed or unplugged. */
    Missing,

    /** No app on this computer opens that file. */
    CannotOpen,
}

sealed interface FilesIntent {
    data class Open(val path: String) : FilesIntent
    data class OpenFile(val path: String) : FilesIntent
    data class Select(val path: String?) : FilesIntent
    data class Search(val query: String) : FilesIntent
    data object Back : FilesIntent
    data object Forward : FilesIntent

    /** Files may have changed: the window came back to the front, or a move finished. */
    data object Refresh : FilesIntent
}

/** Nothing to do once: everything this screen shows is state. */
sealed interface FilesEffect
