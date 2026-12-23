package dev.fileagent.fs

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Moves from one picked folder to another: everything goes along, and nothing is lost. */
class MoveBetweenPlacesTest {
    private val top: File = Files.createTempDirectory("computer").toFile()
    private val downloads = File(top, "Downloads").apply { mkdirs() }
    private val documents = File(top, "Documents").apply { mkdirs() }
    private val fs = PlacesFileSystem(
        mapOf("Downloads" to DesktopFileSystem(downloads), "Documents" to DesktopFileSystem(documents)),
    )

    @AfterTest
    fun clean() {
        top.deleteRecursively()
    }

    private fun put(name: String, date: Long = OLD) = File(downloads, name).apply {
        parentFile.mkdirs()
        writeText(name)
        setLastModified(date)
    }

    @Test
    fun aFolderTakesItsHiddenFilesAlong() {
        listOf("Project/main.kt", "Project/.git/config", "Project/.env", "Project/film.mp4.part").forEach(::put)
        fs.move("Downloads/Project", "Documents/Project")

        assertFalse(File(downloads, "Project").exists())
        listOf("main.kt", ".git/config", ".env", "film.mp4.part").forEach {
            assertEquals("Project/$it", File(documents, "Project/$it").readText())
        }
    }

    @Test
    fun whatALinkPointsToIsLeftAlone() {
        val elsewhere = File(top, "Elsewhere/precious.txt").apply {
            parentFile.mkdirs()
            writeText("keep me")
        }
        put("Project/main.kt")
        Files.createSymbolicLink(File(downloads, "Project/link").toPath(), elsewhere.parentFile.toPath())
        fs.move("Downloads/Project", "Documents/Project")

        assertEquals("keep me", elsewhere.readText())
        assertTrue(Files.isSymbolicLink(File(documents, "Project/link").toPath()))
    }

    @Test
    fun aFileKeepsItsDate() {
        put("holiday.jpg")
        fs.move("Downloads/holiday.jpg", "Documents/2020/holiday.jpg")
        assertEquals(OLD, File(documents, "2020/holiday.jpg").lastModified())
    }

    @Test
    fun aFileAlreadyThereIsNeverReplaced() {
        put("cv.pdf")
        File(documents, "cv.pdf").writeText("another one")
        assertFailsWith<IOException> { fs.move("Downloads/cv.pdf", "Documents/cv.pdf") }
        assertEquals("cv.pdf", File(downloads, "cv.pdf").readText())
        assertEquals("another one", File(documents, "cv.pdf").readText())
    }

    @Test
    fun aFolderCannotGoInsideItselfThroughAnotherPlace() {
        put("Work/a.txt")
        val both = PlacesFileSystem(
            mapOf("Downloads" to DesktopFileSystem(downloads), "Work" to DesktopFileSystem(File(downloads, "Work"))),
        )
        assertFailsWith<IOException> { both.move("Downloads/Work", "Work/Inner") }
        assertTrue(File(downloads, "Work/a.txt").isFile)
        assertEquals(listOf("a.txt"), File(downloads, "Work").list()!!.toList())
    }

    /** Another drive can't be had in a test, so this is what a move to one does, on its own. */
    @Test
    fun aMoveToAnotherDriveCopiesEverythingFirst() {
        listOf("Project/main.kt", "Project/.git/config").forEach(::put)
        File(downloads, "Project/Empty").mkdirs()
        val elsewhere = File(top, "Elsewhere/precious.txt").apply {
            parentFile.mkdirs()
            writeText("keep me")
        }
        Files.createSymbolicLink(File(downloads, "Project/link").toPath(), elsewhere.parentFile.toPath())
        moveByCopy(File(downloads, "Project"), File(documents, "Project"))

        assertFalse(File(downloads, "Project").exists())
        assertEquals("Project/.git/config", File(documents, "Project/.git/config").readText())
        assertEquals(OLD, File(documents, "Project/main.kt").lastModified())
        assertTrue(File(documents, "Project/Empty").isDirectory)
        assertEquals("keep me", elsewhere.readText())
    }

    @Test
    fun aFolderWithHiddenFilesStaysWhenItCannotTakeThemToANas() {
        listOf("Project/main.kt", "Project/Sub/.env").forEach(::put)
        val nas = NasLike(File(top, "Nas").apply { mkdirs() })
        val places = PlacesFileSystem(mapOf("Downloads" to DesktopFileSystem(downloads), "NAS" to nas))

        assertFailsWith<IOException> { places.move("Downloads/Project", "NAS/Project") }
        assertTrue(File(downloads, "Project/main.kt").isFile)
        assertTrue(File(downloads, "Project/Sub/.env").isFile)
        assertFalse(File(top, "Nas/Project").exists())
    }

    @Test
    fun theSmallFilesSystemsLeaveBehindDoNotStopAMoveToANas() {
        listOf("Trip/a.jpg", "Trip/.nomedia", "Trip/.DS_Store", "Trip/.thumbnails/1").forEach(::put)
        val nas = NasLike(File(top, "Nas").apply { mkdirs() })
        val places = PlacesFileSystem(mapOf("Downloads" to AndroidFileSystem(downloads), "NAS" to nas))

        places.move("Downloads/Trip", "NAS/Trip")
        assertFalse(File(downloads, "Trip").exists())
        assertTrue(File(top, "Nas/Trip/a.jpg").isFile)
    }

    /** A place that isn't on this computer's own disk. */
    private class NasLike(root: File) : RootBackend {
        private val disk = AndroidFileSystem(root, emptySet())
        override val root = "nas"
        override fun list(path: String) = disk.list(path)
        override fun info(path: String) = disk.info(path)
        override fun exists(path: String) = disk.exists(path)
        override fun mkdirs(path: String) = disk.mkdirs(path)
        override fun move(from: String, to: String) = disk.move(from, to)
        override fun removeEmptyFolder(path: String) = disk.removeEmptyFolder(path)
        override fun openIn(path: String): InputStream = disk.openIn(path)
        override fun openOut(path: String): OutputStream = disk.openOut(path)
        override fun delete(path: String) = disk.delete(path)
    }

    private companion object {
        const val OLD = 1_577_880_000_000L
    }
}
