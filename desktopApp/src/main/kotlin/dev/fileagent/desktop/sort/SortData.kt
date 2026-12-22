package dev.fileagent.desktop.sort

import dev.fileagent.agent.Plan
import dev.fileagent.agent.PlanExecutor
import dev.fileagent.agent.PlannedAction
import dev.fileagent.agent.UndoBatch
import dev.fileagent.desktop.data.PlacesRepository
import dev.fileagent.fs.parentOf
import dev.fileagent.rules.RuleSorter
import java.io.File

/** [batch] undoes the move; [failed] files stayed where they were. */
data class Moved(val batch: UndoBatch, val failed: Int)

/** [back] files are where they were. [left] is what can still be undone later, or null. */
data class Undone(val back: Int, val left: UndoBatch?)

interface SortData {
    /** What Quick sort would do in [folder]. Touches nothing. */
    fun preview(folder: String): SortPreview
    fun move(folder: String, files: List<SortFile>, nowMillis: Long, onProgress: (Int, Int) -> Unit): Moved

    /** Puts the files back where they were. */
    fun undo(batch: UndoBatch): Undone
}

class DiskSortData(private val places: PlacesRepository) : SortData {
    override fun preview(folder: String): SortPreview {
        // Files that were sorted already stay where they are, rather than getting a Sorted folder of their own.
        if (folder.split('/').drop(1).firstOrNull() == "Sorted") return SortPreview(folder, emptyList())
        val fs = places.fileSystem()
        val plan = RuleSorter(fs, RuleSorter.DESKTOP_CATEGORIES, minAgeMillis = 0).plan(folder, System.currentTimeMillis())
        val entries = fs.list(folder).associateBy { it.path }
        val newFolders = plan.actions.filterIsInstance<PlannedAction.Mkdir>().map { it.path }.toSet()
        val groups = plan.actions.filterIsInstance<PlannedAction.Move>().groupBy { parentOf(it.to) }.map { (to, moves) ->
            SortGroup(
                folder = to,
                isNew = to in newFolders,
                files = moves.mapNotNull { m -> entries[m.from]?.let { SortFile(m.from, m.to, it.sizeBytes, it.modifiedMillis) } },
            )
        }
        return SortPreview(folder, groups.sortedByDescending { it.files.size })
    }

    override fun move(folder: String, files: List<SortFile>, nowMillis: Long, onProgress: (Int, Int) -> Unit): Moved {
        // No separate steps for the new folders: each move makes the one it needs, so a folder with nothing ticked is never made.
        val moves = files.map { PlannedAction.Move(it.from, it.to, "Quick sort") }
        val done = PlanExecutor(places.fileSystem()).apply(Plan("Quick sort $folder", "", moves), nowMillis, onProgress)
        return Moved(done.batch, done.failures.size)
    }

    override fun undo(batch: UndoBatch): Undone {
        val fs = places.fileSystem()
        PlanExecutor(fs).undo(batch)
        val moves = batch.done.filterIsInstance<PlannedAction.Move>()
        // Still at its new place: in use, or something else has taken its old name. If the drive is
        // gone nothing can be read, and that can be tried again too.
        val stuck = moves.filter { runCatching { fs.exists(it.to) }.getOrDefault(true) || !reachable(it.to) }
        val back = (moves - stuck.toSet()).count { runCatching { fs.exists(it.from) }.getOrDefault(false) }
        return Undone(back, batch.copy(done = stuck).takeIf { stuck.isNotEmpty() })
    }

    private fun reachable(path: String): Boolean =
        places.places.value.any { it.name == path.substringBefore('/') && File(it.path).isDirectory }
}
