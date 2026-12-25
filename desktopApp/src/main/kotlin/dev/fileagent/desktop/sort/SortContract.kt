package dev.fileagent.desktop.sort

import dev.fileagent.agent.Plan
import dev.fileagent.agent.PlannedAction
import dev.fileagent.desktop.tickGroup

/** A file in the preview, and where it would go. */
data class SortFile(val from: String, val to: String, val sizeBytes: Long, val modifiedMillis: Long) {
    val name: String get() = to.substringAfterLast('/')
}

/** The files going to one folder, such as "Downloads/Sorted/Images". */
data class SortGroup(val folder: String, val isNew: Boolean, val files: List<SortFile>)

data class SortPreview(val folder: String, val groups: List<SortGroup>, val unticked: Set<String> = emptySet()) {
    val files: List<SortFile> get() = groups.flatMap { it.files }
    val picked: List<SortFile> get() = files.filter { it.from !in unticked }

    fun pickedIn(group: SortGroup): Int = group.files.count { it.from !in unticked }

    /** The one tick of everything going to [folder]. */
    fun tickFolder(folder: String): SortPreview =
        copy(unticked = unticked.tickGroup(groups.filter { it.folder == folder }.flatMap { it.files }.map { it.from }))

    /** The same moves as a plan the AI can change. */
    fun asPlan(): Plan = Plan("Quick sort $folder", "", picked.map { PlannedAction.Move(it.from, it.to, "Quick sort") })
}

/** What Quick sort would do in the open folder, for its card. */
data class SortReady(val files: Int, val folders: Int)

data class MoveProgress(val done: Int, val total: Int)

/** A move that finished. [at] is its time in the undo history. */
data class SortResult(val folder: String, val moved: Int, val folders: Int, val failed: Int, val at: Long)

/** The newest change that can still be undone. */
data class LastMove(val files: Int, val at: Long)

data class SortState(
    val folder: String = "",
    /** Null while counting. */
    val ready: SortReady? = null,
    val preview: SortPreview? = null,
    val moving: MoveProgress? = null,
    val result: SortResult? = null,
    val lastMove: LastMove? = null,
    val undoing: Boolean = false,
    val note: SortNote? = null,
) {
    /** Files are being moved right now, so the app must not quit. */
    val busy: Boolean get() = moving != null || undoing
}

sealed interface SortNote {
    /** Undo worked. [stuck] files could not go back and stay where they are. */
    data class PutBack(val files: Int, val stuck: Int) : SortNote
    data object CouldNotRead : SortNote
    data object CouldNotMove : SortNote
}

sealed interface SortIntent {
    /** The open folder, or what is in it, changed. */
    data class FolderShown(val path: String) : SortIntent
    data object Preview : SortIntent
    data class Tick(val file: String) : SortIntent

    /** The tick of a whole folder in the preview. */
    data class TickFolder(val folder: String) : SortIntent
    data object Move : SortIntent

    /** "Not now", "Done" or a new chat: back to the start, with nothing moved. */
    data object Close : SortIntent
    data class Undo(val at: Long) : SortIntent
}

sealed interface SortEffect {
    /** Files moved: the file list should look again. */
    data object FilesChanged : SortEffect
}
