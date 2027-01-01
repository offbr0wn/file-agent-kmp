package dev.fileagent.app.files

import dev.fileagent.agent.BIN_FOLDER
import dev.fileagent.agent.ExecutionResult
import dev.fileagent.agent.Plan
import dev.fileagent.agent.PlanExecutor
import dev.fileagent.agent.PlannedAction
import dev.fileagent.agent.UndoBatch
import dev.fileagent.agent.UndoResult
import dev.fileagent.fs.FileEntry
import dev.fileagent.fs.FileSystemGateway

/** What the file manager reads and changes. Calls block: run them off the main thread. */
interface FilesRepository {
    /** What is in [path], folders first, without the bin. "" lists the places. */
    fun list(path: String): List<FileEntry>

    /** Applies [actions] in order; [onProgress] gets (step, total) before each one. */
    fun apply(actions: List<PlannedAction>, nowMillis: Long, onProgress: (Int, Int) -> Unit): ExecutionResult

    /** Runs zips, unzips or copies; [onBytes] gets (done, total) bytes as they go. */
    fun pack(actions: List<PlannedAction>, nowMillis: Long, onBytes: (Long, Long) -> Unit): ExecutionResult =
        apply(actions, nowMillis) { _, _ -> }

    /** Reverses [batch]. Returns the steps that could not be put back. */
    fun undo(batch: UndoBatch): UndoResult

    /**
     * Every file under [root] (not folders), skipping the bin and hidden files.
     * Stops after looking at [max] entries so a huge NAS share can't stall the app.
     */
    fun walk(root: String, max: Int): List<FileEntry>
}

/** The saved places (phone folders and NAS shares), through the same executor as plans. */
class PlacesFilesRepository(private val fs: () -> FileSystemGateway) : FilesRepository {
    override fun list(path: String): List<FileEntry> = fs().list(path)
        .filter { it.name != BIN_FOLDER }
        .sortedWith(compareBy({ !it.isDir }, { it.name.lowercase() }))

    override fun apply(actions: List<PlannedAction>, nowMillis: Long, onProgress: (Int, Int) -> Unit): ExecutionResult =
        PlanExecutor(fs()).apply(Plan("Files", "Files", actions), nowMillis, onProgress)

    override fun pack(actions: List<PlannedAction>, nowMillis: Long, onBytes: (Long, Long) -> Unit): ExecutionResult =
        PlanExecutor(fs()).apply(Plan("Files", "Files", actions), nowMillis, onBytes = onBytes)

    override fun undo(batch: UndoBatch): UndoResult = PlanExecutor(fs()).undoKeeping(batch, System.currentTimeMillis())

    override fun walk(root: String, max: Int): List<FileEntry> {
        val gateway = fs()
        val out = mutableListOf<FileEntry>()
        val todo = ArrayDeque(listOf(root))
        var seen = 0
        while (todo.isNotEmpty() && seen < max) {
            val dir = todo.removeFirst()
            val items = runCatching { gateway.list(dir) }.getOrDefault(emptyList())
            for (e in items) {
                if (seen++ >= max) break
                if (e.name == BIN_FOLDER || e.name.startsWith(".")) continue
                if (e.isDir) todo += e.path else out += e
            }
        }
        return out
    }
}
