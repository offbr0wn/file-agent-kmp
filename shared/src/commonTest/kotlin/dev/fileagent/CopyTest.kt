package dev.fileagent

import dev.fileagent.agent.FileAgent
import dev.fileagent.agent.Plan
import dev.fileagent.agent.PlanExecutor
import dev.fileagent.agent.PlannedAction
import dev.fileagent.agent.StoppedException
import dev.fileagent.fs.FileEntry
import dev.fileagent.fs.FileSystemGateway
import dev.fileagent.fs.parentOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** In-memory file system where each file has its own size, and copies are real. */
private class SizedFs(files: Map<String, Long>, private val free: Long? = null) : FileSystemGateway {
    val sizes = files.toMutableMap()
    val dirs = files.keys.flatMap { p -> generateSequence(parentOf(p)) { parentOf(it).takeIf { d -> d.isNotEmpty() } }.toList() }
        .filter { it.isNotEmpty() }.toMutableSet()
    var copiedFiles = 0
    override val root = "/"
    override fun list(path: String): List<FileEntry> {
        val prefix = if (path.isBlank()) "" else "$path/"
        return (sizes.keys + dirs).filter { it.startsWith(prefix) && '/' !in it.removePrefix(prefix) && it != path }
            .map { FileEntry(it, it.substringAfterLast('/'), it in dirs, sizes[it] ?: 0, 0) }
    }
    override fun info(path: String) = list(parentOf(path)).firstOrNull { it.path == path }
    override fun exists(path: String) = path in sizes || path in dirs
    override fun mkdirs(path: String) {
        var p = path
        while (p.isNotEmpty()) {
            dirs += p
            p = parentOf(p)
        }
    }
    override fun move(from: String, to: String) {
        check(!exists(to))
        if (from in dirs) {
            val inside = (sizes.keys + dirs).filter { it == from || it.startsWith("$from/") }
            inside.forEach { old ->
                val new = to + old.removePrefix(from)
                if (old in dirs) {
                    dirs -= old
                    dirs += new
                } else {
                    sizes[new] = sizes.remove(old)!!
                }
            }
        } else {
            sizes[to] = sizes.remove(from)!!
        }
        mkdirs(parentOf(to))
    }
    override fun copyFile(from: String, to: String, onBytes: (Long) -> Unit) {
        check(!exists(to)) { "Already exists: $to" }
        val size = sizes.getValue(from)
        onBytes(size / 2)
        onBytes(size)
        mkdirs(parentOf(to))
        sizes[to] = size
        copiedFiles++
    }
    override fun removeEmptyFolder(path: String): Boolean {
        if (path !in dirs || (sizes.keys + dirs).any { it.startsWith("$path/") }) return false
        return dirs.remove(path)
    }
    override fun freeBytes(path: String) = free
}

class CopyTest {
    private fun apply(fs: SizedFs, vararg actions: PlannedAction, onBytes: (Long, Long) -> Unit = { _, _ -> }) =
        PlanExecutor(fs).apply(Plan("copy", "copy", actions.toList()), 1_000, onBytes = onBytes)

    @Test
    fun copyKeepsTheOriginalAndUndoTakesOnlyTheCopy() {
        val fs = SizedFs(mapOf("Camera/a.jpg" to 40L, "NAS/Photos/old.jpg" to 5L))
        val result = apply(fs, PlannedAction.Copy("Camera/a.jpg", "NAS/Photos/2026/a.jpg", ""))
        assertTrue(result.failures.isEmpty())
        assertTrue("Camera/a.jpg" in fs.sizes)
        assertEquals(40L, fs.sizes["NAS/Photos/2026/a.jpg"])

        PlanExecutor(fs).undo(result.batch, 2_000)
        assertTrue("Camera/a.jpg" in fs.sizes, "original never touched")
        assertFalse("NAS/Photos/2026/a.jpg" in fs.sizes)
        assertTrue(fs.sizes.keys.any { it.startsWith("NAS/FileAgent Bin/2000/") }, "copy went to the bin")
        assertFalse("NAS/Photos/2026" in fs.dirs, "folder the copy made is gone again")
        assertTrue("NAS/Photos" in fs.dirs)
    }

    @Test
    fun sameFileIsSkippedDifferentFileGetsASecondName() {
        val fs = SizedFs(
            mapOf("Camera/a.jpg" to 40L, "Camera/b.jpg" to 30L, "NAS/a.jpg" to 40L, "NAS/b.jpg" to 7L),
        )
        val result = apply(
            fs,
            PlannedAction.Copy("Camera/a.jpg", "NAS/a.jpg", ""),
            PlannedAction.Copy("Camera/b.jpg", "NAS/b.jpg", ""),
        )
        assertEquals(1, result.skipped)
        assertEquals(1, fs.copiedFiles)
        assertEquals(30L, fs.sizes["NAS/b (2).jpg"])
        assertEquals(7L, fs.sizes["NAS/b.jpg"], "never overwritten")
        assertEquals(listOf(listOf("NAS/b (2).jpg")), result.batch.done.map { (it as PlannedAction.Copy).made })
    }

    @Test
    fun folderCopyAddsWhatIsMissingAndProgressCoversEverything() {
        val fs = SizedFs(
            mapOf("Camera/Trip/1.jpg" to 10L, "Camera/Trip/2.jpg" to 30L, "NAS/Trip/1.jpg" to 10L),
        )
        var last = 0L to 0L
        val result = apply(fs, PlannedAction.Copy("Camera/Trip", "NAS/Trip", "")) { d, t -> last = d to t }
        assertEquals(40L to 40L, last)
        assertEquals(1, result.skipped)
        assertEquals(30L, fs.sizes["NAS/Trip/2.jpg"])
        assertEquals(listOf("NAS/Trip/2.jpg"), (result.batch.done.single() as PlannedAction.Copy).made)
    }

    @Test
    fun twoFilesWithTheSameNameAndSizeAreBothCopied() {
        // Two different "IMG_1.jpg" of the same size, from two folders, into one: neither is lost.
        val fs = SizedFs(mapOf("Camera/IMG_1.jpg" to 40L, "WhatsApp/IMG_1.jpg" to 40L, "NAS/x" to 1L))
        val result = apply(
            fs,
            PlannedAction.Copy("Camera/IMG_1.jpg", "NAS/IMG_1.jpg", ""),
            PlannedAction.Copy("WhatsApp/IMG_1.jpg", "NAS/IMG_1.jpg", ""),
        )
        assertEquals(0, result.skipped)
        assertEquals(40L, fs.sizes["NAS/IMG_1.jpg"])
        assertEquals(40L, fs.sizes["NAS/IMG_1 (2).jpg"])
    }

    @Test
    fun copyIntoTheSameFolderMakesASecondCopy() {
        val fs = SizedFs(mapOf("Download/cv.pdf" to 9L))
        apply(fs, PlannedAction.Copy("Download/cv.pdf", "Download/cv.pdf", ""))
        assertEquals(9L, fs.sizes["Download/cv (2).pdf"])
        assertTrue("Download/cv.pdf" in fs.sizes)
    }

    @Test
    fun noRoomCopiesNothing() {
        val fs = SizedFs(mapOf("Camera/a.jpg" to 40L, "Camera/b.jpg" to 40L, "NAS/x" to 1L), free = 50)
        val result = apply(
            fs,
            PlannedAction.Copy("Camera/a.jpg", "NAS/a.jpg", ""),
            PlannedAction.Copy("Camera/b.jpg", "NAS/b.jpg", ""),
        )
        assertEquals(0, fs.copiedFiles)
        assertEquals(2, result.failures.size)
        assertTrue(result.failures.first().second.startsWith("Not enough space"))
        assertFalse(result.batch.changesFiles)
    }

    /** A copy to the NAS that was stopped: most of it is there, and there is room for the rest but not for all of it. */
    private fun halfCopied() = SizedFs(
        mapOf(
            "Camera/Trip/1.mp4" to 60L,
            "Camera/Trip/Day 2/2.mp4" to 50L,
            "Camera/Trip/3.mp4" to 20L,
            "NAS/Trip/1.mp4" to 60L,
            "NAS/Trip/Day 2/2.mp4" to 50L,
        ),
        free = 25,
    )

    @Test
    fun aStoppedCopyCanBeFinishedWithRoomForTheRestOnly() {
        val fs = halfCopied()
        val result = apply(fs, PlannedAction.Copy("Camera/Trip", "NAS/Trip", ""))
        assertEquals(emptyList(), result.failures)
        assertEquals(2, result.skipped)
        assertEquals(20L, fs.sizes["NAS/Trip/3.mp4"])
    }

    @Test
    fun aDifferentFileWithTheSameNameStillNeedsRoom() {
        val fs = SizedFs(mapOf("Camera/Trip/1.mp4" to 60L, "NAS/Trip/1.mp4" to 10L), free = 25)
        val result = apply(fs, PlannedAction.Copy("Camera/Trip", "NAS/Trip", ""))
        assertTrue(result.failures.single().second.startsWith("Not enough space"))
        assertEquals(0, fs.copiedFiles)
    }

    @Test
    fun agentPlansTheRestOfAStoppedCopy() = runTest {
        val llm = ScriptedLlm(
            listOf(
                listOf("propose_copy" to mapOf("paths" to "Camera/Trip", "to_folder" to "NAS")),
                listOf("finish" to mapOf("summary" to "Copy the rest")),
            ),
        )
        val plan = FileAgent(llm, halfCopied()).plan("carry on copying Trip to the nas")
        assertEquals(listOf(PlannedAction.Copy("Camera/Trip", "NAS/Trip", "")), plan.actions)
    }

    @Test
    fun stopKeepsWhatWasCopiedAndUndoCanTakeIt() {
        val fs = SizedFs(mapOf("Camera/a.jpg" to 10L, "Camera/b.jpg" to 10L))
        var calls = 0
        val result = apply(
            fs,
            PlannedAction.Copy("Camera/a.jpg", "NAS/a.jpg", ""),
            PlannedAction.Copy("Camera/b.jpg", "NAS/b.jpg", ""),
        ) { _, _ -> if (++calls > 4) throw StoppedException() }
        assertTrue(result.failures.any { it.second == "Stopped" })
        assertTrue("NAS/a.jpg" in fs.sizes)
        assertFalse("NAS/b.jpg" in fs.sizes)
        assertEquals(listOf("NAS/a.jpg"), result.batch.done.flatMap { (it as PlannedAction.Copy).made })
    }

    @Test
    fun agentPlansCopiesAndLeavesOutFilesAlreadyThere() = runTest {
        val fs = SizedFs(mapOf("Camera/a.jpg" to 40L, "Camera/b.jpg" to 30L, "NAS/Photos/a.jpg" to 40L))
        val llm = ScriptedLlm(
            listOf(
                listOf(
                    "propose_copy" to mapOf(
                        "paths" to "Camera/a.jpg, Camera/b.jpg",
                        "to_folder" to "NAS/Photos",
                        "reason" to "backup",
                    ),
                ),
                listOf("finish" to mapOf("summary" to "Copy photos to NAS")),
            ),
        )
        val plan = FileAgent(llm, fs).plan("copy my photos to the nas")
        assertEquals(listOf(PlannedAction.Copy("Camera/b.jpg", "NAS/Photos/b.jpg", "backup")), plan.actions)
    }

    @Test
    fun agentDuplicatesAFileOrFolderWhereItIs() = runTest {
        val fs = SizedFs(mapOf("Download/cv.pdf" to 9L, "Download/Work/a.txt" to 3L))
        val llm = ScriptedLlm(
            listOf(
                listOf("propose_copy" to mapOf("paths" to "Download/cv.pdf, Download/Work", "to_folder" to "Download")),
                listOf("finish" to mapOf("summary" to "Duplicated")),
            ),
        )
        val plan = FileAgent(llm, fs).plan("duplicate my cv and the Work folder")
        assertEquals(
            listOf("Download/cv.pdf" to "Download/cv (2).pdf", "Download/Work" to "Download/Work (2)"),
            plan.actions.map { (it as PlannedAction.Copy).from to it.to },
        )
        PlanExecutor(fs).apply(plan, 1)
        assertEquals(9L, fs.sizes["Download/cv (2).pdf"])
        assertEquals(3L, fs.sizes["Download/Work (2)/a.txt"])
        assertTrue("Download/cv.pdf" in fs.sizes && "Download/Work/a.txt" in fs.sizes)
    }

    @Test
    fun agentGivesTwoFilesWithOneNameTwoTargets() = runTest {
        val fs = SizedFs(mapOf("Camera/IMG_1.jpg" to 40L, "WhatsApp/IMG_1.jpg" to 30L, "NAS/x" to 1L))
        val llm = ScriptedLlm(
            listOf(
                listOf("propose_copy" to mapOf("paths" to "Camera/IMG_1.jpg, WhatsApp/IMG_1.jpg", "to_folder" to "NAS")),
                listOf("finish" to mapOf("summary" to "Copy")),
            ),
        )
        val plan = FileAgent(llm, fs).plan("copy to nas")
        assertEquals(listOf("NAS/IMG_1.jpg", "NAS/IMG_1 (2).jpg"), plan.actions.map { (it as PlannedAction.Copy).to })
    }

    @Test
    fun agentRefusesACopyThatWontFit() = runTest {
        val fs = SizedFs(mapOf("Camera/a.jpg" to 400L, "NAS/x" to 1L), free = 100)
        val llm = ScriptedLlm(
            listOf(
                listOf("propose_copy" to mapOf("paths" to "Camera/a.jpg", "to_folder" to "NAS/Photos")),
                listOf("finish" to mapOf("summary" to "Copy")),
            ),
        )
        val plan = FileAgent(llm, fs).plan("copy to nas")
        assertTrue(plan.actions.isEmpty())
    }
}
