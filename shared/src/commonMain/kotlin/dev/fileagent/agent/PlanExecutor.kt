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
     * [onBytes] gets (bytes done, bytes in all) while a zip or unzip runs; it may throw to stop it.
     */
    fun apply(
        plan: Plan,
        nowMillis: Long,
        onProgress: (Int, Int) -> Unit = { _, _ -> },
        onBytes: (Long, Long) -> Unit = { _, _ -> },
    ): ExecutionResult {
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
                    is PlannedAction.Zip -> {
                        val total = action.paths.sumOf { sizeOf(it) }
                        checkRoom(action.to, total)
                        onBytes(0, total)
                        fs.zip(action.paths, action.to) { onBytes(it.coerceAtMost(total), total) }
                        action
                    }
                    is PlannedAction.Unzip -> {
                        val total = fs.info(action.path)?.sizeBytes ?: 0L
                        // Unzipped files are usually bigger than the zip: ask for twice its size.
                        checkRoom(action.to, total * 2)
                        onBytes(0, total)
                        fs.unzip(action.path, action.to) { onBytes(it.coerceAtMost(total), total) }
                        action
                    }
                }
            }.onSuccess { done += it }
                .onFailure {
                    // A stopped zip or unzip stops the whole plan, so nothing after it runs.
                    if (it is StoppedException) {
                        failures += action to (it.message ?: "Stopped")
                        return ExecutionResult(UndoBatch(plan.request, nowMillis, done, created.distinct()), failures)
                    }
                    failures += action to (it.message ?: "failed")
                }
        }
        return ExecutionResult(UndoBatch(plan.request, nowMillis, done, created.distinct()), failures)
    }

    /** Bytes in a file, or in everything inside a folder. */
    private fun sizeOf(path: String): Long {
        val e = fs.info(path) ?: return 0
        return if (e.isDir) fs.list(path).sumOf { sizeOf(it.path) } else e.sizeBytes
    }

    private fun checkRoom(path: String, needed: Long) {
        val free = fs.freeBytes(path) ?: return
        if (needed > free) throw IllegalStateException("Not enough space: needs ${readableSize(needed)}, ${readableSize(free)} free")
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
    fun undo(batch: UndoBatch, nowMillis: Long = batch.appliedAtMillis): List<String> {
        val problems = mutableListOf<String>()
        batch.done.asReversed().forEach { action ->
            runCatching {
                when (action) {
                    is PlannedAction.Move -> fs.move(action.to, action.from)
                    is PlannedAction.Mkdir -> Unit // Safe default: never delete folders.
                    is PlannedAction.Delete -> Unit // Never stored: applied deletes are recorded as moves.
                    // What a zip or unzip made goes to the bin, never straight away for good.
                    is PlannedAction.Zip -> toBin(action.to, nowMillis)
                    is PlannedAction.Unzip -> toBin(action.to, nowMillis)
                }
            }.onFailure { problems += "$action: ${it.message}" }
        }
        batch.createdDirs.sortedByDescending { it.count { c -> c == '/' } }.forEach { dir ->
            runCatching { fs.removeEmptyFolder(dir) }
        }
        return problems
    }

    private fun toBin(path: String, nowMillis: Long) {
        if (!fs.exists(path)) return
        val bin = binPathFor(path, nowMillis)
        fs.mkdirs(parentOf(bin))
        fs.move(path, bin)
    }
}

/** Thrown from a progress callback to stop a zip or unzip part way. */
class StoppedException : RuntimeException("Stopped")
