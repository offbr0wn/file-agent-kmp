package dev.fileagent.app.files

import dev.fileagent.fs.FileEntry

/** Everything the file manager screen shows. */
data class FilesState(
    /** Folder open now. "" is the list of places. */
    val path: String = "",
    /** What is in that folder. Null while loading. */
    val entries: List<FileEntry>? = null,
    val error: String? = null,
    val picked: Set<String> = emptySet(),
    /** Files waiting for "Move here". */
    val clip: List<String> = emptyList(),
    /** e.g. "Moving 2 of 5" while a change runs. */
    val busy: String? = null,
    /** Short result line, e.g. "3 in bin", shown with an Undo button. */
    val note: String? = null,
    /** The rename or new folder box, when open. */
    val nameDialog: NameDialog? = null,
) {
    val atRoot: Boolean get() = path.isEmpty()
    val picking: Boolean get() = picked.isNotEmpty()
}

/** Asks for a name, and shows why the last one was refused. */
sealed interface NameDialog {
    val problem: String?

    data class Rename(val path: String, override val problem: String? = null) : NameDialog

    data class NewFolder(override val problem: String? = null) : NameDialog
}

/** What the user can do in the file manager. */
sealed interface FilesIntent {
    /** The screen opened: start fresh in the last folder. */
    data object Opened : FilesIntent

    data class Browse(val path: String) : FilesIntent

    /** Clears picks, else goes up a folder, else closes. */
    data object Back : FilesIntent

    data class TogglePick(val path: String) : FilesIntent

    data object ClearPicks : FilesIntent

    data object PickAll : FilesIntent

    /** Holds the picked files so another folder can take them. */
    data object Cut : FilesIntent

    data object CancelClip : FilesIntent

    data object Paste : FilesIntent

    data object BinPicked : FilesIntent

    data class StartRename(val path: String) : FilesIntent

    data object StartNewFolder : FilesIntent

    /** The name was edited, so the old problem no longer applies. */
    data object NameEdited : FilesIntent

    data class SubmitName(val name: String) : FilesIntent

    data object CloseNameDialog : FilesIntent

    /** Puts back the last change (from here or from a chat plan). */
    data object Undo : FilesIntent
}

/** One-off things the screen does. */
sealed interface FilesEffect {
    data object Close : FilesEffect
}
