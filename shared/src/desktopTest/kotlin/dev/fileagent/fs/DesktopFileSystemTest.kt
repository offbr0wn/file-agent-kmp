package dev.fileagent.fs

import dev.fileagent.agent.PlanExecutor
import dev.fileagent.rules.RuleSorter
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DesktopFileSystemTest {
    private val dir: File = Files.createTempDirectory("downloads").toFile()
    private val fs = PlacesFileSystem(mapOf("Downloads" to DesktopFileSystem(dir)))

    @AfterTest
    fun clean() {
        dir.deleteRecursively()
    }

    private fun put(name: String) = File(dir, name).apply {
        parentFile.mkdirs()
        writeText(name)
    }

    @Test
    fun leavesSystemFilesLinksAndRunningDownloadsOut() {
        listOf("a.pdf", ".DS_Store", "film.mp4.crdownload", "Photos Library.photoslibrary/db", "Trips/b.jpg").forEach(::put)
        val outside = Files.createTempDirectory("outside").toFile()
        Files.createSymbolicLink(File(dir, "link").toPath(), outside.toPath())

        assertEquals(setOf("a.pdf", "Trips"), fs.list("Downloads").map { it.name }.toSet())
        assertEquals(listOf("Downloads/Trips/b.jpg"), fs.list("Downloads/Trips").map { it.path })
        assertFailsWith<SecurityException> { fs.list("Downloads/link") }
        assertFailsWith<SecurityException> { fs.mkdirs("Downloads/link/new") }
        assertFailsWith<SecurityException> { fs.list("Downloads/../..") }
        outside.delete()
    }

    @Test
    fun installersAreSortedAndUndoLeavesNothingBehind() {
        listOf("setup.exe", "app.dmg", "cv.pdf").forEach(::put)
        val plan = RuleSorter(fs, RuleSorter.DESKTOP_CATEGORIES, minAgeMillis = 0).plan("Downloads", System.currentTimeMillis())
        val done = PlanExecutor(fs).apply(plan, 1L)

        assertTrue(done.failures.isEmpty(), done.failures.toString())
        assertTrue(File(dir, "Sorted/Installers/setup.exe").isFile)
        assertTrue(File(dir, "Sorted/Installers/app.dmg").isFile)

        File(dir, "Sorted/Installers/.DS_Store").writeText("Finder looked in here")
        assertTrue(PlanExecutor(fs).undo(done.batch, 9).isEmpty())
        assertEquals(setOf("setup.exe", "app.dmg", "cv.pdf"), dir.list()!!.toSet())
    }

    @Test
    fun aFolderHoldingSomethingElseIsKept() {
        put("Sorted/.hidden-notes")
        assertFalse(fs.removeEmptyFolder("Downloads/Sorted"))
        assertTrue(File(dir, "Sorted/.hidden-notes").exists())
    }

    @Test
    fun aWholeDriveWorksAsAPlace() {
        // "/" stands in for "D:\": both end with the separator.
        val top = File("/").listFiles()!!.first { it.isDirectory && !it.isHidden && !Files.isSymbolicLink(it.toPath()) }.name
        assertTrue(DesktopFileSystem(File("/")).exists(top))
    }
}
