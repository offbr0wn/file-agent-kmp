package dev.fileagent.app.files

import dev.fileagent.fs.FileEntry

/** Everything the file manager screen shows. */
data class FilesState(
    /** Folder open now. "" is the list of places. */
    val path: String = "",
    /** What is in that folder. Null while loading. */
    val entries: List<FileEntry>? = null,
    val error: FilesError? = null,
    val picked: Set<String> = emptySet(),
    /** Files waiting for "Move here" or "Copy here". */
    val clip: List<String> = emptyList(),
    /** Whether the held files are moved or copied. Kept after a paste, so the last choice sticks. */
    val clipMode: ClipMode = ClipMode.Move,
    /** The change running now, e.g. moving 2 of 5. */
    val busy: FilesBusy? = null,
    /** Short result line, e.g. "3 in bin", shown with an Undo button. */
    val note: FilesNote? = null,
    /**
     * The change [note] reports, by its time in the undo history. Undo puts back only that one,
     * never a newer change made elsewhere (an evening Auto-tidy, a chat plan). Null: nothing to undo.
     */
    val undoAt: Long? = null,
    /** The rename or new folder box, when open. */
    val nameDialog: NameDialog? = null,
    val sort: FileSort = FileSort.Name,
    /** Only files of this kind (folders always show). Null shows everything. */
    val kind: FileKind? = null,
    /** Big tiles with previews instead of rows. */
    val grid: Boolean = false,
    /** Files home: what was typed in the search box. */
    val query: String = "",
    /** Files home: the quick filter that is on, if any. */
    val find: FindFilter? = null,
    /** Files home: matches for [query] or [find]. Null when neither is set. */
    val found: List<FileEntry>? = null,
    /** True while the places are being looked through for search. */
    val indexing: Boolean = false,
    /** Files home: how many things are directly in each place, by place name. */
    val counts: Map<String, Int> = emptyMap(),
    /** Files home: the newest files in the places being looked in. */
    val recent: List<FileEntry> = emptyList(),
    /** Files home: every saved place, by name. */
    val placeNames: List<String> = emptyList(),
    /** The folders ticked for the chat. Search, quick filters and Recently added only look in these. */
    val scope: List<String> = emptyList(),
    /** True after "Look in all places": this search looks everywhere, ticks or not. */
    val everywhere: Boolean = false,
    /** Files home: true after "Show", so places not ticked for the chat are listed too. */
    val showUnticked: Boolean = false,
    /** True while a pull to refresh looks at the open folder again. The list stays on screen. */
    val refreshing: Boolean = false,
    /** Files that just arrived in the open folder, so their rows can play a landing once. */
    val landing: Landing? = null,
    /** The last pull to refresh finished; how many new files it found. */
    val refreshed: Refreshed? = null,
) {
    val searching: Boolean get() = query.isNotBlank() || find != null

    /** The places search looks in: the ticked ones, or every place when none is ticked (or for [everywhere]). */
    val lookingIn: List<String> get() {
        val ticked = placeNames.filter { it in scope }
        return if (everywhere || ticked.isEmpty()) placeNames else ticked
    }

    /** Places not ticked for the chat. Empty when nothing is ticked, as then every place is in use. */
    val untickedPlaces: List<String> get() {
        if (placeNames.none { it in scope }) return emptyList()
        return placeNames.filter { it !in scope }
    }

    /** True when some places are left out of search. */
    val narrowed: Boolean get() = lookingIn.size < placeNames.size

    val atRoot: Boolean get() = path.isEmpty()
    val picking: Boolean get() = picked.isNotEmpty()

    /** [entries] after the kind filter and sort, folders first. The list of places is never filtered. */
    val shown: List<FileEntry>? get() = entries?.let { all -> if (atRoot) all else ShownMemo.of(all, kind, sort) }
}

/**
 * Remembers the last sorted folder list, so picking a file or any other change that leaves the
 * folder, filter and sort alone doesn't sort a big folder again on every frame.
 */
private object ShownMemo {
    private var all: List<FileEntry>? = null
    private var kind: FileKind? = null
    private var sort: FileSort? = null
    private var out: List<FileEntry> = emptyList()

    @Synchronized
    fun of(all: List<FileEntry>, kind: FileKind?, sort: FileSort): List<FileEntry> {
        if (all === this.all && kind == this.kind && sort == this.sort) return out
        val kept = all.filter { it.isDir || kind == null || FileKind.of(it.name) == kind }
        // Names are lower-cased once each rather than twice per comparison.
        val sorted = when (sort) {
            FileSort.Name -> kept.map { it to it.name.lowercase() }
                .sortedWith(compareBy<Pair<FileEntry, String>> { !it.first.isDir }.thenBy { it.second })
                .map { it.first }
            FileSort.Newest -> kept.sortedWith(compareBy<FileEntry> { !it.isDir }.thenByDescending { it.modifiedMillis })
            FileSort.Largest -> kept.sortedWith(compareBy<FileEntry> { !it.isDir }.thenByDescending { it.sizeBytes })
        }
        this.all = all
        this.kind = kind
        this.sort = sort
        out = sorted
        return sorted
    }
}

/** Why files just appeared in the open folder. */
enum class LandingWhy { Moved, Renamed, Refreshed }

/** What "here" does with the held files: move them, or copy them and keep the originals. */
enum class ClipMode { Move, Copy }

/**
 * Files that just arrived in the open folder: moved here, renamed, or found by a pull to refresh.
 * [from] maps a renamed file's new path to its old path, so its row keeps its place in the list
 * and can glide, and its old name can roll away. [id] changes with every landing.
 */
data class Landing(val id: Long, val why: LandingWhy, val paths: Set<String>, val from: Map<String, String> = emptyMap())

/** A pull to refresh finished. [found] new files (0: up to date). [id] changes every time. */
data class Refreshed(val id: Long, val found: Int)

/** How a folder is ordered. Folders always come first. */
enum class FileSort { Name, Newest, Largest }

/** The quick filters on the Files home, across the ticked places. */
enum class FindFilter(val kind: FileKind?) {
    Photos(FileKind.Photos),
    Videos(FileKind.Videos),
    Documents(FileKind.Documents),
    Installers(FileKind.Installers),

    /** Files of 100 MB or more, largest first. */
    BigFiles(null),
}

/** The quick filters inside a folder, by file extension. */
enum class FileKind(val extensions: Set<String>) {
    Photos(setOf("jpg", "jpeg", "png", "gif", "webp", "heic", "bmp", "dng", "arw")),
    Videos(setOf("mp4", "mkv", "mov", "webm", "avi", "3gp", "m4v")),
    Documents(setOf("pdf", "doc", "docx", "txt", "md", "rtf", "odt", "xls", "xlsx", "csv", "ods", "ppt", "pptx")),
    Installers(setOf("apk", "apks", "xapk")),
    ;

    companion object {
        fun of(name: String): FileKind? {
            val ext = name.substringAfterLast('.', "").lowercase()
            return entries.firstOrNull { ext in it.extensions }
        }
    }
}

/** Asks for a name, and shows why the last one was refused. */
sealed interface NameDialog {
    val problem: NameProblem?

    data class Rename(val path: String, override val problem: NameProblem? = null) : NameDialog

    data class NewFolder(override val problem: NameProblem? = null) : NameDialog

    /** Names the zip that [paths] go into; [suggested] is filled in. */
    data class Zip(val paths: List<String>, val suggested: String, override val problem: NameProblem? = null) : NameDialog
}

/** Why a typed name was refused. The screen picks the words. */
enum class NameProblem { Empty, BadCharacters, Dots, NoPlaceOpen }

/** A change made in Files. */
enum class FilesTask { Bin, Move, Rename, NewFolder, Copy, Zip, Unzip }

/** A change that is running: [step] of [total] items, or a [percent] for zip, unzip and copy. */
data class FilesBusy(val task: FilesTask, val step: Int = 1, val total: Int = 1, val percent: Int? = null)

/** The result line after a change. */
sealed interface FilesNote {
    /** [done] of [total] items went through. */
    data class Done(val task: FilesTask, val done: Int, val total: Int) : FilesNote

    data object Zipped : FilesNote

    data object Unzipped : FilesNote

    /** [copied] files copied, [skipped] were already there. */
    data class Copied(val copied: Int, val skipped: Int) : FilesNote
}

/** What went wrong. [reason] is the system's own words. */
sealed interface FilesError {
    /** The folder couldn't be read. */
    data class CantOpen(val reason: String?) : FilesError

    /** [failed] items of a [task] failed; [reason] is the first one's. */
    data class Failed(val task: FilesTask, val failed: Int, val reason: String) : FilesError

    /** Undo couldn't put [count] files back. */
    data class NotPutBack(val count: Int) : FilesError
}

/** What the user can do in the file manager. */
sealed interface FilesIntent {
    /** The screen opened: start fresh in the last folder. */
    data object Opened : FilesIntent

    data class Browse(val path: String) : FilesIntent

    /** Pulled down: look at the open folder again, keeping the list on screen. */
    data object Refresh : FilesIntent

    /** Opened at a given folder, e.g. one tapped in the chat. */
    data class OpenAt(val path: String) : FilesIntent

    /** Clears picks, else goes up a folder, else closes. */
    data object Back : FilesIntent

    data class TogglePick(val path: String) : FilesIntent

    data object ClearPicks : FilesIntent

    data object PickAll : FilesIntent

    /** Holds the picked files so another folder can take them. */
    data object Cut : FilesIntent

    data object CancelClip : FilesIntent

    data object Paste : FilesIntent

    /** The Move / Copy switch above the "here" button. */
    data class SetClipMode(val mode: ClipMode) : FilesIntent

    data object BinPicked : FilesIntent

    /** Zips the picked files and folders (asks for the zip's name), or unzips a single picked zip. */
    data object ZipPicked : FilesIntent

    data class StartRename(val path: String) : FilesIntent

    data object StartNewFolder : FilesIntent

    /** The name was edited, so the old problem no longer applies. */
    data object NameEdited : FilesIntent

    data class SubmitName(val name: String) : FilesIntent

    data object CloseNameDialog : FilesIntent

    /** Puts back the last change (from here or from a chat plan). */
    data object Undo : FilesIntent

    data class SetSort(val sort: FileSort) : FilesIntent

    /** Null shows every kind. Picking the kind already on turns it off. */
    data class SetKind(val kind: FileKind?) : FilesIntent

    data object ToggleGrid : FilesIntent

    /** Quick sort the open folder by type, in the chat. */
    data object TidyHere : FilesIntent

    /** Sends the picked files to another app. */
    data object SharePicked : FilesIntent

    /** Files home: the search box changed. */
    data class Search(val query: String) : FilesIntent

    /** Files home: a quick filter was tapped. Tapping the one that is on turns it off. */
    data class Find(val filter: FindFilter) : FilesIntent

    /** Files home: clears the search and the quick filter. */
    data object ClearSearch : FilesIntent

    /** The folders ticked for the chat changed. */
    data class SetScope(val names: List<String>) : FilesIntent

    /** Files home: look in every place for this search, without changing the ticks. */
    data object LookEverywhere : FilesIntent

    /** Files home: list the places not ticked for the chat too (true), or hide them again (false). */
    data class ShowUnticked(val show: Boolean) : FilesIntent
}

/** One-off things the screen does. */
sealed interface FilesEffect {
    data object Close : FilesEffect

    /** Run Quick sort on [path] and show its plan in the chat. */
    data class TidyFolder(val path: String) : FilesEffect

    /** Open Android's share sheet for [paths]. */
    data class Share(val paths: List<String>) : FilesEffect
}
