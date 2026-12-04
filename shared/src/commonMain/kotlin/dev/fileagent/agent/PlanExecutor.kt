package dev.fileagent.agent

import dev.fileagent.fs.FileSystemGateway
import dev.fileagent.fs.parentOf
import kotlinx.serialization.Serializable

/**
 * Every applied change, so it can be reversed. [createdDirs] are the folders the change made
 * (not ones that were already there), so Undo can take them away again once they are empty.
 */
@Serializable
data class UndoBatch(
    val request: String,
    val appliedAtMillis: Long,
    val done: List<PlannedAction>,
    val createdDirs: List<String> = emptyList(),
) {
    /** True when undoing it would change something on disk. */
    val changesFiles: Boolean get() = done.any { it !is PlannedAction.Mkdir } || createdDirs.isNotEmpty()
}

data class ExecutionResult(val batch: UndoBatch, val failures: List<Pair<PlannedAction, String>>)

class PlanExecutor(private val fs: FileSystemGateway) {

    /**
     * Applies actions in order. A failed step is skipped and reported, never retried.
     * [onProgress] gets (step, total) before each step, for a progress bar.
     */
    fun apply(plan: Plan, nowMillis: Long, onProgress: (Int, Int) -> Unit = { _, _ -> }): ExecutionResult {
        val done = mutableListOf<PlannedAction>()
        val failures = mutableListOf<Pair<PlannedAction, String>>()
        val created = mutableListOf<String>()
        plan.actions.forEachIndexed { i, action ->
            onProgress(i, plan.actions.size)
            runCatching {
                when (action) {
                    is PlannedAction.Mkdir -> {
                        val missing = missingFolders(action.path)
                        if (missing.isNotEmpty()) fs.mkdirs(action.path)
                        created += missing
                        action
                    }
                    is PlannedAction.Move -> {
                        // The move makes the target's folder if it is missing: remember it too.
                        val missing = missingFolders(parentOf(action.to))
                        fs.move(action.from, action.to)
                        created += missing
                        action
                    }
                    is PlannedAction.Delete -> {
                        // Deleting = moving into the bin, recorded as a move so Undo brings it back.
                        val bin = binPathFor(action.path, nowMillis)
                        val missing = missingFolders(parentOf(bin))
                        fs.mkdirs(parentOf(bin))
                        created += missing
                        fs.move(action.path, bin)
                        PlannedAction.Move(action.path, bin, "deleted")
                    }
                }
            }.onSuccess { done += it }
                .onFailure { failures += action to (it.message ?: "failed") }
        }
        return ExecutionResult(UndoBatch(plan.request, nowMillis, done, created.distinct()), failures)
    }

    /** [path] and its parents that don't exist yet, deepest first. Never the place itself. */
    private fun missingFolders(path: String): List<String> {
        val missing = mutableListOf<String>()
        var p = path.trim('/')
        while ('/' in p && !fs.exists(p)) {
            missing += p
            p = parentOf(p)
        }
        return missing
    }

    /**
     * Reverses moves newest first, then removes the folders the change made, if they are empty.
     * Folders that already existed, or that hold anything now, are always left alone.
     */
    fun undo(batch: UndoBatch): List<String> {
        val problems = mutableListOf<String>()
        batch.done.asReversed().forEach { action ->
            runCatching {
                when (action) {
                    is PlannedAction.Move -> fs.move(action.to, action.from)
                    is PlannedAction.Mkdir -> Unit // Safe default: never delete folders.
                    is PlannedAction.Delete -> Unit // Never stored: applied deletes are recorded as moves.
                }
            }.onFailure { problems += "$action: ${it.message}" }
        }
        batch.createdDirs.sortedByDescending { it.count { c -> c == '/' } }.forEach { dir ->
            runCatching { fs.removeEmptyFolder(dir) }
        }
        return problems
    }
}
