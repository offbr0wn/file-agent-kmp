package dev.fileagent.agent

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** A change the agent wants to make. Nothing runs until the user approves it. */
@Serializable
sealed interface PlannedAction {
    val reason: String

    @Serializable
    @SerialName("mkdir")
    data class Mkdir(val path: String, override val reason: String) : PlannedAction

    @Serializable
    @SerialName("move")
    data class Move(val from: String, val to: String, override val reason: String) : PlannedAction

    /** Sends a file or folder to the bin (see [binPathFor]), so it can be undone until the bin is emptied. */
    @Serializable
    @SerialName("delete")
    data class Delete(val path: String, override val reason: String) : PlannedAction

    /**
     * Packs [paths] (files or folders, all in one place) into a new zip file at [to].
     * The originals stay. Undo sends the zip to the bin.
     */
    @Serializable
    @SerialName("zip")
    data class Zip(val paths: List<String>, val to: String, override val reason: String) : PlannedAction

    /** Unpacks the zip at [path] into the new folder [to]. The zip stays. Undo sends the folder to the bin. */
    @Serializable
    @SerialName("unzip")
    data class Unzip(val path: String, val to: String, override val reason: String) : PlannedAction

    /**
     * Copies the file or folder [from] to [to]. The original stays. A file already at [to] with
     * the same size is skipped, a different one gets a "(2)" name, and a folder already at [to]
     * gets the missing things added to it. Nothing is ever overwritten.
     * Once applied, [made] lists what the copy added (files, or whole new folders), so Undo can
     * send exactly those to the bin.
     */
    @Serializable
    @SerialName("copy")
    data class Copy(val from: String, val to: String, override val reason: String, val made: List<String> = emptyList()) : PlannedAction
}

/**
 * A zip, unzip or copy: a step that makes new files and leaves the originals alone. These run
 * with a progress bar by bytes and a Stop button.
 */
fun PlannedAction.isPacking(): Boolean = this is PlannedAction.Zip || this is PlannedAction.Unzip || this is PlannedAction.Copy

/** "Ripple wallpaper pack" -> "Ripple wallpaper pack.zip", "a.jpg" -> "a.zip". */
fun zipNameFor(path: String): String {
    val name = path.trim('/').substringAfterLast('/')
    val stem = if ('.' in name.drop(1)) name.substringBeforeLast('.') else name
    return "$stem.zip"
}

/** "Download/Backup-2023.zip" -> "Download/Backup-2023". */
fun unzipFolderFor(path: String): String = path.trim('/').let { p ->
    if (p.endsWith(".zip", ignoreCase = true)) p.dropLast(4) else "$p files"
}

/** [path], or "name (2).ext", "name (3).ext"... the first that [taken] says is free. */
fun freeName(path: String, taken: (String) -> Boolean): String {
    if (!taken(path)) return path
    val dir = path.substringBeforeLast('/', "")
    val name = path.substringAfterLast('/')
    val dot = name.lastIndexOf('.').takeIf { it > 0 } ?: name.length
    val stem = name.substring(0, dot)
    val ext = name.substring(dot)
    var n = 2
    while (true) {
        val candidate = (if (dir.isEmpty()) "" else "$dir/") + "$stem ($n)$ext"
        if (!taken(candidate)) return candidate
        n++
    }
}

/** A move that stays in the same folder and only changes the name. */
fun PlannedAction.isRename(): Boolean = this is PlannedAction.Move &&
    from.trim('/').substringBeforeLast('/', "") == to.trim('/').substringBeforeLast('/', "") &&
    from.trim('/').substringAfterLast('/') != to.trim('/').substringAfterLast('/')

/**
 * The whole folder a move or copy puts its file in, such as "Download/Sorted/Images".
 * Renames stay where they are, and other steps have no single folder, so they have none.
 */
fun PlannedAction.destinationFolder(): String? = when {
    this is PlannedAction.Move && !isRename() -> to.trim('/').substringBeforeLast('/', "")
    this is PlannedAction.Copy -> to.trim('/').substringBeforeLast('/', "")
    else -> null
}?.takeIf { it.isNotEmpty() }

/**
 * [rows] in the order the plan card shows them: steps with no folder (bin, renames, zips) first,
 * then one group per folder, in the order each folder first comes up. Order within a group stays.
 */
fun groupByDestination(rows: List<IndexedValue<PlannedAction>>): List<IndexedValue<PlannedAction>> {
    val loose = rows.filter { it.value.destinationFolder() == null }
    val grouped = rows.filter { it.value.destinationFolder() != null }.groupBy { it.value.destinationFolder() }
    return loose + grouped.values.flatten()
}

/** Name of the bin folder kept at the top of each place. */
const val BIN_FOLDER = "FileAgent Bin"

/** Where a deleted path goes: "<place>/FileAgent Bin/<time>/<rest of path>". */
fun binPathFor(path: String, nowMillis: Long): String {
    val p = path.trim('/')
    val place = p.substringBefore('/', "")
    val rest = p.substringAfter('/', p)
    return if (place.isEmpty()) "$BIN_FOLDER/$nowMillis/$p" else "$place/$BIN_FOLDER/$nowMillis/$rest"
}

@Serializable
data class Plan(val request: String, val summary: String, val actions: List<PlannedAction>)

/**
 * The steps to carry out: the ticked ones, and only the new folders that still get something. New folders are
 * rows with a tick only in a plan that makes nothing else, so next to other steps their own ticks don't count.
 */
fun Plan.keeping(picked: Set<Int>): Plan {
    if (actions.all { it is PlannedAction.Mkdir }) return copy(actions = actions.filterIndexed { i, _ -> i in picked })
    fun targets(steps: List<PlannedAction>) = steps.mapNotNull {
        when (it) {
            is PlannedAction.Move -> it.to
            is PlannedAction.Copy -> it.to
            is PlannedAction.Zip -> it.to
            is PlannedAction.Unzip -> it.to
            else -> null
        }
    }
    val all = targets(actions)
    val ticked = actions.filterIndexed { i, step -> i in picked && step !is PlannedAction.Mkdir }
    val kept = targets(ticked)
    return copy(
        actions = actions.filterIndexed { i, step ->
            if (step !is PlannedAction.Mkdir) {
                i in picked
            } else {
                val inside = "${step.path.trim('/')}/"
                kept.any { it.startsWith(inside) } || (all.none { it.startsWith(inside) } && ticked.isNotEmpty())
            }
        },
    )
}

/** What the UI shows while the agent works. */
sealed interface AgentEvent {
    data class Thinking(val text: String) : AgentEvent

    /** Text the AI wrote while still working ("Let me check the folders..."). Shown in the steps log, not as a reply. */
    data class Note(val text: String) : AgentEvent
    data class ToolUsed(val name: String, val detail: String) : AgentEvent
    data class Proposed(val action: PlannedAction) : AgentEvent
    data class Rejected(val reason: String) : AgentEvent
    data class Unproposed(val path: String, val count: Int) : AgentEvent

    /** The AI wants the user to see these files as pictures, to open them or pick some. */
    data class ShowFiles(val paths: List<String>, val title: String) : AgentEvent

    /** The AI wants to take the user to this folder in the Files tab. "" is the Files home. */
    data class OpenFolder(val path: String) : AgentEvent
}
