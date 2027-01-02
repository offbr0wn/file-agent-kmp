package dev.fileagent.desktop.data

import dev.fileagent.agent.PlanExecutor
import dev.fileagent.agent.PlannedAction
import dev.fileagent.agent.UndoBatch
import dev.fileagent.app.data.UndoHistory
import java.io.File

/** [back] changes were put back. [left] is what can still be undone later, or null. */
data class Undone(val back: Int, val left: UndoBatch?)

/** Undoes a change made by Quick sort or the chat, newest step first, and tells what really went back. */
fun undoFiles(places: PlacesRepository, batch: UndoBatch): Undone {
    val fs = places.fileSystem()
    val executor = PlanExecutor(fs)
    val now = System.currentTimeMillis()

    fun there(path: String) = runCatching { fs.exists(path) }.getOrDefault(true)

    // If the drive is gone nothing can be read, and that can be tried again too.
    fun reachable(path: String) = places.localFile(path.substringBefore('/'))?.let(File::isDirectory) ?: false

    // Still at its new place: in use, or something else has taken its old name.
    fun stuck(path: String) = there(path) || !reachable(path)

    var back = 0
    val left = mutableListOf<PlannedAction>()
    var created = batch.createdDirs
    // One step at a time: looking only at the end would take a file that got its own name back for one that is stuck
    // (2 to 3 after 3 to 4, or "photo" to "Photo" where capitals don't count).
    batch.done.asReversed().forEach { step ->
        val made = when (step) {
            is PlannedAction.Move -> listOf(step.to)
            is PlannedAction.Copy -> step.made
            is PlannedAction.Zip -> listOf(step.to)
            is PlannedAction.Unzip -> listOf(step.to)
            is PlannedAction.Mkdir, is PlannedAction.Delete -> return@forEach
        }
        if (step is PlannedAction.Move) created = executor.makeWay(step.from, created)
        val worked = executor.undo(batch.copy(done = listOf(step), createdDirs = emptyList()), now).isEmpty() && made.all(::reachable)
        when {
            worked -> back++
            made.any(::stuck) -> left += step
            // Its new place is empty: the person may have put it back, or deleted it, by hand.
            step is PlannedAction.Move -> if (runCatching { fs.exists(step.from) }.getOrDefault(false)) back++
            else -> back++
        }
    }
    // Then the folders the change made, where they are empty now.
    executor.undo(batch.copy(done = emptyList(), createdDirs = created), now)
    return Undone(back, batch.copy(done = left.asReversed().toList(), createdDirs = created).takeIf { left.isNotEmpty() })
}

/**
 * Undo typed in the chat. What could not go back stays in [history], like with the Undo buttons,
 * and is what the AI is told about.
 */
fun undoTyped(places: PlacesRepository, history: UndoHistory, batch: UndoBatch): List<String> {
    val left = undoFiles(places, batch).left ?: return emptyList()
    history.add(left)
    return left.done.map { "it may be open in another app, or its old name is taken. Undo can be tried again. $it" }
}
