package dev.fileagent.desktop.data

import dev.fileagent.agent.PlanExecutor
import dev.fileagent.agent.PlannedAction
import dev.fileagent.agent.UndoBatch
import java.io.File

/** [back] changes were put back. [left] is what can still be undone later, or null. */
data class Undone(val back: Int, val left: UndoBatch?)

/** Undoes a change made by Quick sort or the chat, and checks on the disk what really went back. */
fun undoFiles(places: PlacesRepository, batch: UndoBatch): Undone {
    val fs = places.fileSystem()
    PlanExecutor(fs).undo(batch)

    fun there(path: String) = runCatching { fs.exists(path) }.getOrDefault(true)

    // If the drive is gone nothing can be read, and that can be tried again too.
    fun reachable(path: String) = places.localFile(path.substringBefore('/'))?.let(File::isDirectory) ?: false

    // Still at its new place: in use, or something else has taken its old name.
    fun stuck(path: String) = there(path) || !reachable(path)
    val left = batch.done.filter { step ->
        when (step) {
            is PlannedAction.Move -> stuck(step.to)
            is PlannedAction.Copy -> step.made.any(::stuck)
            is PlannedAction.Zip -> stuck(step.to)
            is PlannedAction.Unzip -> stuck(step.to)
            is PlannedAction.Mkdir, is PlannedAction.Delete -> false
        }
    }
    val back = (batch.done - left.toSet()).count { step ->
        when (step) {
            is PlannedAction.Move -> runCatching { fs.exists(step.from) }.getOrDefault(false)
            is PlannedAction.Mkdir, is PlannedAction.Delete -> false
            else -> true
        }
    }
    return Undone(back, batch.copy(done = left).takeIf { left.isNotEmpty() })
}
