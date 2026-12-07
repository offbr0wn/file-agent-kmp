package dev.fileagent

import dev.fileagent.agent.FileAgent
import dev.fileagent.agent.PlanExecutor
import dev.fileagent.agent.PlannedAction
import dev.fileagent.agent.StoppedException
import dev.fileagent.agent.freeName
import dev.fileagent.agent.unzipFolderFor
import dev.fileagent.agent.zipNameFor
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ZipTest {
    private fun fs(vararg files: String, free: Long? = null) = object : dev.fileagent.fs.FileSystemGateway {
        val inner = FakeFs(files.toList())
        override val root = "/"
        override fun list(path: String) = inner.list(path)
        override fun info(path: String) = inner.info(path)
        override fun exists(path: String) = inner.exists(path)
        override fun mkdirs(path: String) = inner.mkdirs(path)
        override fun move(from: String, to: String) = inner.move(from, to)
        override fun removeEmptyFolder(path: String) = inner.removeEmptyFolder(path)
        override fun freeBytes(path: String) = free
        override fun zip(sources: List<String>, to: String, onBytes: (Long) -> Unit) {
            check(!exists(to))
            onBytes(5)
            onBytes(10)
            inner.fileSet += to
        }
        override fun unzip(from: String, toDir: String, onBytes: (Long) -> Unit): Int {
            check(!exists(toDir))
            onBytes(10)
            inner.fileSet += "$toDir/inside.txt"
            inner.dirSet += toDir
            return 1
        }
    }

    @Test
    fun names() {
        assertEquals("Ripple wallpaper pack.zip", zipNameFor("Download/Ripple wallpaper pack"))
        assertEquals("cv.zip", zipNameFor("Download/cv.pdf"))
        assertEquals(".hidden.zip", zipNameFor("Download/.hidden"))
        assertEquals("Download/Backup-2023", unzipFolderFor("Download/Backup-2023.zip"))
        assertEquals("Download/a (3).zip", freeName("Download/a.zip") { it == "Download/a.zip" || it == "Download/a (2).zip" })
        assertEquals("Download/Backup (2)", freeName("Download/Backup") { it == "Download/Backup" })
    }

    @Test
    fun agentPlansZipNextToTheFolderWithAFreeName() = runTest {
        val fs = FakeFs(listOf("Download/Ripple/1.jpg", "Download/Ripple.zip"))
        val llm = ScriptedLlm(
            listOf(
                listOf("propose_zip" to mapOf("paths" to "Download/Ripple", "reason" to "asked")),
                listOf("finish" to mapOf("summary" to "Zip Ripple")),
            ),
        )
        val plan = FileAgent(llm, fs).plan("zip the ripple folder")
        assertEquals(listOf(PlannedAction.Zip(listOf("Download/Ripple"), "Download/Ripple (2).zip", "asked")), plan.actions)
    }

    @Test
    fun agentPlansUnzipIntoANewFolderAndRefusesRar() = runTest {
        val fs = FakeFs(listOf("Download/B.zip", "Download/old.rar"))
        val llm = ScriptedLlm(
            listOf(
                listOf(
                    "propose_unzip" to mapOf("path" to "Download/B.zip"),
                    "propose_unzip" to mapOf("path" to "Download/old.rar"),
                ),
                listOf("finish" to mapOf("summary" to "Unzip B")),
            ),
        )
        val plan = FileAgent(llm, fs).plan("unzip")
        assertEquals(listOf(PlannedAction.Unzip("Download/B.zip", "Download/B", "")), plan.actions)
    }

    @Test
    fun zipThenUndoSendsTheZipToTheBin() {
        val fs = fs("Download/Ripple/1.jpg")
        val exec = PlanExecutor(fs)
        val bytes = mutableListOf<Pair<Long, Long>>()
        val result = exec.apply(
            dev.fileagent.agent.Plan("zip", "zip", listOf(PlannedAction.Zip(listOf("Download/Ripple"), "Download/Ripple.zip", ""))),
            7,
            onBytes = { d, t -> bytes += d to t },
        )
        assertTrue(result.failures.isEmpty())
        assertTrue(fs.exists("Download/Ripple.zip"))
        assertEquals(10L to 10L, bytes.last())
        exec.undo(result.batch, 9)
        assertTrue(!fs.exists("Download/Ripple.zip"))
        assertTrue(fs.exists("Download/FileAgent Bin/9/Ripple.zip"))
        assertTrue(fs.exists("Download/Ripple/1.jpg"), "the folder itself is never touched")
    }

    @Test
    fun unzipThenUndoSendsTheNewFolderToTheBin() {
        val fs = fs("Download/B.zip")
        val exec = PlanExecutor(fs)
        val result = exec.apply(
            dev.fileagent.agent.Plan("u", "u", listOf(PlannedAction.Unzip("Download/B.zip", "Download/B", ""))),
            7,
        )
        assertTrue(result.failures.isEmpty())
        assertTrue(fs.exists("Download/B/inside.txt"))
        exec.undo(result.batch, 9)
        assertTrue(fs.exists("Download/B.zip"), "the zip stays")
    }

    @Test
    fun notEnoughSpaceFailsBeforeWriting() {
        val fs = fs("Download/Ripple/1.jpg", "Download/Ripple/2.jpg", free = 5)
        val result = PlanExecutor(fs).apply(
            dev.fileagent.agent.Plan("zip", "zip", listOf(PlannedAction.Zip(listOf("Download/Ripple"), "Download/Ripple.zip", ""))),
            7,
        )
        assertTrue(result.failures.single().second.startsWith("Not enough space"))
        assertTrue(!fs.exists("Download/Ripple.zip"))
    }

    @Test
    fun stopEndsThePlanThere() {
        val fs = fs("Download/a/1.jpg", "Download/b/1.jpg")
        val result = PlanExecutor(fs).apply(
            dev.fileagent.agent.Plan(
                "zip",
                "zip",
                listOf(
                    PlannedAction.Zip(listOf("Download/a"), "Download/a.zip", ""),
                    PlannedAction.Zip(listOf("Download/b"), "Download/b.zip", ""),
                ),
            ),
            7,
            onBytes = { d, _ -> if (d > 0) throw StoppedException() },
        )
        assertEquals(listOf("Stopped"), result.failures.map { it.second })
        assertTrue(result.batch.done.isEmpty())
    }
}
