package dev.fileagent.app.files

import dev.fileagent.agent.BIN_FOLDER
import dev.fileagent.agent.ExecutionResult
import dev.fileagent.agent.Plan
import dev.fileagent.agent.PlanExecutor
import dev.fileagent.agent.PlannedAction
import dev.fileagent.agent.UndoBatch
import dev.fileagent.fs.FileEntry
import dev.fileagent.fs.FileSystemGateway

/** What the file manager reads and changes. Calls block: run them off the main thread. */
interface FilesRepository {
    /** What is in [path], folders first, without the bin. "" lists the places. */
    fun list(path: String): List<FileEntry>

    /** Applies [actions] in order; [onProgress] gets (step, total) before each one. */
    fun apply(actions: List<PlannedAction>, nowMillis: Long, onProgress: (Int, Int) -> Unit): ExecutionResult

    /** Reverses [batch]. Returns the steps that could not be put back. */
    fun undo(batch: UndoBatch): List<String>
}

/** The saved places (phone folders and NAS shares), through the same executor as plans. */
class PlacesFilesRepository(private val fs: () -> FileSystemGateway) : FilesRepository {
    override fun list(path: String): List<FileEntry> = fs().list(path)
        .filter { it.name != BIN_FOLDER }
        .sortedWith(compareBy({ !it.isDir }, { it.name.lowercase() }))

    override fun apply(actions: List<PlannedAction>, nowMillis: Long, onProgress: (Int, Int) -> Unit): ExecutionResult =
        PlanExecutor(fs()).apply(Plan("Files", "Files", actions), nowMillis, onProgress)

    override fun undo(batch: UndoBatch): List<String> = PlanExecutor(fs()).undo(batch)
}
