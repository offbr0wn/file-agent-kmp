package dev.fileagent.desktop.chat

import dev.fileagent.agent.BIN_FOLDER
import dev.fileagent.agent.Plan
import dev.fileagent.agent.PlannedAction
import dev.fileagent.agent.destinationFolder
import dev.fileagent.agent.isRename
import dev.fileagent.desktop.tickGroup
import dev.fileagent.fs.FileEntry

/** What a plan does, for its headline and its button. */
enum class PlanKind { Move, Rename, Bin, Copy, Zip, Unzip, NewFolder, Mixed }

/** One line of a plan. [index] is its place in the AI's plan. */
data class PlanRow(
    val index: Int,
    val action: PlannedAction,
    val kind: PlanKind,
    /** The file it is about, where it is now. */
    val path: String,
    /** Its name once the plan is carried out. */
    val name: String,
    /** The folder it goes to, such as "Downloads/Invoices". Empty when it stays where it is. */
    val folder: String,
    val isFolder: Boolean = false,
    val sizeBytes: Long = 0,
    val modifiedMillis: Long = 0,
) {
    /** The folder it is shown under: where it goes, or where it stays. */
    val shownIn: String get() = folder.ifEmpty { path.substringBeforeLast('/') }
}

data class ChatPlan(val rows: List<PlanRow>, val newFolders: Set<String>, val unticked: Set<Int> = emptySet()) {
    val picked: List<PlanRow> get() = rows.filter { it.index !in unticked }
    val kind: PlanKind get() = picked.ifEmpty { rows }.map { it.kind }.distinct().singleOrNull() ?: PlanKind.Mixed

    /** The one tick of everything shown under [folder]. */
    fun tickFolder(folder: String): ChatPlan = copy(unticked = unticked.tickGroup(rows.filter { it.shownIn == folder }.map { it.index }))

    /** Too long for the chat, so the middle of the window shows it folder by folder. */
    val isLong: Boolean get() = rows.size > SHORT

    companion object {
        const val SHORT = 4

        /** [plan] as rows to draw. [fact] looks a file up on the disk. */
        fun of(plan: Plan, fact: (String) -> FileEntry?): ChatPlan {
            val folders = plan.actions.filterIsInstance<PlannedAction.Mkdir>().map { it.path }
            val real = plan.actions.withIndex().filter { it.value !is PlannedAction.Mkdir }
            // New folders are part of what goes in them. Only a plan that makes nothing else lists them.
            val shown = real.ifEmpty { plan.actions.withIndex().toList() }
            return ChatPlan(shown.map { (i, action) -> row(i, action, fact) }, folders.toSet())
        }

        private fun row(index: Int, action: PlannedAction, fact: (String) -> FileEntry?): PlanRow {
            val from = when (action) {
                is PlannedAction.Move -> action.from
                is PlannedAction.Copy -> action.from
                is PlannedAction.Delete -> action.path
                is PlannedAction.Unzip -> action.path
                is PlannedAction.Zip -> action.paths.first()
                is PlannedAction.Mkdir -> action.path
            }
            val file = fact(from)
            val kind = when (action) {
                is PlannedAction.Move -> if (action.isRename()) PlanKind.Rename else PlanKind.Move
                is PlannedAction.Copy -> PlanKind.Copy
                is PlannedAction.Delete -> PlanKind.Bin
                is PlannedAction.Unzip -> PlanKind.Unzip
                is PlannedAction.Zip -> PlanKind.Zip
                is PlannedAction.Mkdir -> PlanKind.NewFolder
            }
            return PlanRow(
                index = index,
                action = action,
                kind = kind,
                path = from,
                name = when (action) {
                    is PlannedAction.Move -> action.to
                    is PlannedAction.Copy -> action.to
                    is PlannedAction.Zip -> action.to
                    else -> from
                }.substringAfterLast('/'),
                folder = when (action) {
                    is PlannedAction.Delete -> "${from.substringBefore('/')}/$BIN_FOLDER"
                    is PlannedAction.Unzip -> action.to
                    else -> action.destinationFolder().orEmpty()
                },
                isFolder = file?.isDir ?: (action is PlannedAction.Mkdir),
                sizeBytes = file?.sizeBytes ?: 0,
                modifiedMillis = file?.modifiedMillis ?: 0,
            )
        }
    }
}

/** The steps to carry out: the ticked rows, and only the new folders that still get something. */
fun Plan.keeping(picked: Set<Int>): Plan {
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
    val kept = targets(actions.filterIndexed { i, _ -> i in picked })
    return copy(
        actions = actions.filterIndexed { i, step ->
            if (step !is PlannedAction.Mkdir) {
                i in picked
            } else {
                val inside = "${step.path.trim('/')}/"
                i in picked || kept.any { it.startsWith(inside) } || (all.none { it.startsWith(inside) } && picked.isNotEmpty())
            }
        },
    )
}

/** The file a step of the AI is about, from the line that describes it. Null when it is about a folder. */
fun pathIn(step: String): String? = STEPS.firstOrNull { step.startsWith(it) }?.let { step.removePrefix(it) }
    ?.substringBefore(" → ")?.substringBefore(", ")?.takeIf { '/' in it }

private val STEPS = listOf("Watched ", "Checked details of ", "Planned: Delete ", "Planned: Copy ", "Planned: ")
