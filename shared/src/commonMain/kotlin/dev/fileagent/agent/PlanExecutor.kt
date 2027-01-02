package dev.fileagent.agent

import dev.fileagent.fs.FileSystemGateway
import dev.fileagent.fs.join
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

/** [skipped] counts files a copy left out because the same file was already there. */
data class ExecutionResult(val batch: UndoBatch, val failures: List<Pair<PlannedAction, String>>, val skipped: Int = 0)

/** [problems] are the steps that could not be put back. [left] is what of them can be tried again later, or null. */
data class UndoResult(val problems: List<String>, val left: UndoBatch? = null)

class PlanExecutor(private val fs: FileSystemGateway) {
    /** Files this run's copies wrote, so a second file with the same name isn't taken for one already there. */
    private val copiedNow = mutableSetOf<String>()

    /**
     * Applies actions in order. A failed step is skipped and reported, never retried.
     * [onProgress] gets (step, total) before each step, for a progress bar.
     * [onBytes] gets (bytes done, bytes in all) while a zip, unzip or copy runs; it may throw to stop it.
     * All the copies in a plan share one count, so a copy of many files fills one bar.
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
        val copies = plan.actions.filterIsInstance<PlannedAction.Copy>()
        val copyTotal = copies.sumOf { fs.sizeOf(it.from) }
        // Room is checked for all the copies at once, so a copy that won't fit copies nothing.
        val noRoom = copies.groupBy { it.to.trim('/').substringBefore('/') }.firstNotNullOfOrNull { (_, list) ->
            runCatching { checkRoom(list.first().to, list.sumOf { fs.bytesToCopy(it.from, it.to) }) }.exceptionOrNull()?.message
        }
        var copied = 0L
        var skipped = 0
        copiedNow.clear()
        if (copies.isNotEmpty()) onBytes(0, copyTotal)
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
                        val total = action.paths.sumOf { fs.sizeOf(it) }
                        checkRoom(action.to, total)
                        onBytes(0, total)
                        fs.zip(action.paths, action.to) { onBytes(it.coerceAtMost(total), total) }
                        action
                    }
                    is PlannedAction.Copy -> {
                        if (noRoom != null) throw IllegalStateException(noRoom)
                        val missing = missingFolders(parentOf(action.to))
                        val made = mutableListOf<String>()
                        val base = copied
                        try {
                            if (parentOf(action.to).isNotEmpty()) fs.mkdirs(parentOf(action.to))
                            created += missing
                            skipped += copyTree(action.from, action.to, made, track = true) { n ->
                                copied = base + n
                                onBytes(copied.coerceAtMost(copyTotal), copyTotal)
                            }
                        } catch (e: Throwable) {
                            // Whatever was copied before a stop or a failure stays, and Undo can still take it away.
                            if (made.isNotEmpty()) done += action.copy(made = made.toList())
                            throw e
                        }
                        if (made.isEmpty()) return@forEachIndexed // all already there: nothing to undo
                        action.copy(made = made.toList())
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
                        return ExecutionResult(UndoBatch(plan.request, nowMillis, done, created.distinct()), failures, skipped)
                    }
                    failures += action to (it.message ?: "failed")
                }
        }
        return ExecutionResult(UndoBatch(plan.request, nowMillis, done, created.distinct()), failures, skipped)
    }

    /**
     * Copies [from] to [to] and returns how many files were skipped because the same file (same
     * name and size) was already there. A different file with the same name gets a "(2)" name.
     * A folder already at [to] gets the missing things added to it. With [track], each new file
     * or new folder is added to [made]; inside a new folder only the folder itself is.
     * [onBytes] gets the bytes copied so far by this call.
     */
    private fun copyTree(from: String, to: String, made: MutableList<String>, track: Boolean, onBytes: (Long) -> Unit): Int {
        val entry = fs.info(from) ?: throw IllegalStateException("Not found: $from")
        require(!to.startsWith("$from/")) { "Can't copy $from into itself" }
        var done = 0L
        var skipped = 0
        fun child(path: String, target: String, trackIt: Boolean) {
            val base = done
            skipped += copyTree(path, target, made, trackIt) { n ->
                done = base + n
                onBytes(done)
            }
        }
        // A copy into the folder it is already in is a second copy next to it ("name (2)").
        val there = if (to == from) entry.copy(sizeBytes = -1) else fs.info(to)
        if (entry.isDir) {
            if (there?.isDir == true && to != from) {
                fs.list(from).forEach { child(it.path, join(to, it.name), track) }
            } else {
                val target = if (there == null) to else freeName(to) { fs.exists(it) }
                fs.mkdirs(target)
                if (track) made += target
                fs.list(from).forEach { child(it.path, join(target, it.name), false) }
            }
        } else {
            // Same name and size as a file that was there before is the same file. One this run just
            // wrote is a different file that happens to share both (two "IMG_1.jpg" from two folders).
            if (there != null && !there.isDir && there.sizeBytes == entry.sizeBytes && to !in copiedNow) {
                onBytes(entry.sizeBytes) // counts toward the bar, so it still reaches the end
                return 1
            }
            val target = if (there == null) to else freeName(to) { fs.exists(it) }
            fs.copyFile(from, target) { n -> onBytes(n.coerceAtMost(entry.sizeBytes)) }
            copiedNow += target
            if (track) made += target
            done = entry.sizeBytes
            onBytes(done)
        }
        return skipped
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
     * What a copy or zip made goes to the bin as binned at [nowMillis], the time of the Undo: the bin
     * clears itself by that date, so the time of the change would have it gone at once.
     */
    fun undo(batch: UndoBatch, nowMillis: Long): List<String> = undoKeeping(batch, nowMillis).problems

    /** [undo], which also gives back the steps that can still be undone later (a NAS that is off, a name that is taken). */
    fun undoKeeping(batch: UndoBatch, nowMillis: Long): UndoResult {
        val problems = mutableListOf<String>()
        val left = mutableListOf<PlannedAction>()
        var created = batch.createdDirs
        batch.done.asReversed().forEach { action ->
            if (action is PlannedAction.Move) created = makeWay(action.from, created)
            runCatching {
                when (action) {
                    is PlannedAction.Move -> fs.move(action.to, action.from)
                    is PlannedAction.Mkdir -> Unit // Safe default: never delete folders.
                    is PlannedAction.Delete -> Unit // Never stored: applied deletes are recorded as moves.
                    // What a zip or unzip made goes to the bin, never straight away for good.
                    is PlannedAction.Zip -> toBin(action.to, nowMillis)
                    is PlannedAction.Unzip -> toBin(action.to, nowMillis)
                    // Only what the copy added goes to the bin; the originals were never touched.
                    is PlannedAction.Copy -> action.made.asReversed().forEach { toBin(it, nowMillis) }
                }
            }.onFailure {
                problems += "$action: ${it.message}"
                if (action.made().any(::stillThere)) left += action
            }
        }
        removeIfEmpty(created)
        return UndoResult(problems, batch.copy(done = left.asReversed().toList(), createdDirs = created).takeIf { left.isNotEmpty() })
    }

    /**
     * A change can bin a folder and then make it again for the files it moves. Before the old one comes back to
     * [path], the one made again has to go, if it is empty. Returns [created], the folders the change made, without
     * those that are gone now, so that the folder that came back isn't taken for one of them and removed.
     */
    fun makeWay(path: String, created: List<String>): List<String> {
        if (path !in created) return created
        return created - removeIfEmpty(created.filter { it == path || it.startsWith("$path/") }).toSet()
    }

    /** Removes those of [dirs] that are empty, deepest first, and returns the ones it removed. */
    private fun removeIfEmpty(dirs: List<String>): List<String> = dirs.sortedByDescending { it.count { c -> c == '/' } }
        .filter { runCatching { fs.removeEmptyFolder(it) }.getOrDefault(false) }

    /** Where this step left files that Undo takes away again. */
    private fun PlannedAction.made(): List<String> = when (this) {
        is PlannedAction.Move -> listOf(to)
        is PlannedAction.Zip -> listOf(to)
        is PlannedAction.Unzip -> listOf(to)
        is PlannedAction.Copy -> made
        is PlannedAction.Mkdir, is PlannedAction.Delete -> emptyList()
    }

    /** True too when nobody can tell, as with a NAS that is off. Not for a place taken out of the app. */
    private fun stillThere(path: String): Boolean = try {
        fs.existsOrThrow(path)
    } catch (e: Exception) {
        e !is SecurityException
    }

    private fun toBin(path: String, nowMillis: Long) {
        if (!fs.existsOrThrow(path)) return
        val bin = binPathFor(path, nowMillis)
        fs.mkdirs(parentOf(bin))
        fs.move(path, bin)
    }
}

/** Thrown from a progress callback to stop a zip, unzip or copy part way. */
class StoppedException : RuntimeException("Stopped")
