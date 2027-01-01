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

    @Test
    fun aFolderStaysWholeWhenTheNasStopsHalfway() {
        listOf("Trip/a.jpg", "Trip/Day 2/b.jpg", "Trip/c.jpg").forEach(::put)
        val nas = NasLike(File(top, "Nas").apply { mkdirs() })
        val places = PlacesFileSystem(mapOf("Downloads" to AndroidFileSystem(downloads), "NAS" to nas))

        nas.whileWriting = { path -> if (path.endsWith("b.jpg")) throw IOException("NAS is full") }
        assertFailsWith<IOException> { places.move("Downloads/Trip", "NAS/Trip") }
        listOf("a.jpg", "Day 2/b.jpg", "c.jpg").forEach { assertEquals("Trip/$it", File(downloads, "Trip/$it").readText()) }
        assertFalse(File(top, "Nas/Trip").exists())

        // Nothing half-made is in the way, so trying again works.
        nas.whileWriting = {}
        places.move("Downloads/Trip", "NAS/Trip")
        assertFalse(File(downloads, "Trip").exists())
        assertEquals("Trip/Day 2/b.jpg", File(top, "Nas/Trip/Day 2/b.jpg").readText())
    }

    @Test
    fun aHalfWrittenFileIsNotLeftOnTheNas() {
        put("film.mp4")
        val nas = NasLike(File(top, "Nas").apply { mkdirs() })
        val places = PlacesFileSystem(mapOf("Downloads" to AndroidFileSystem(downloads), "NAS" to nas))

        nas.whileWriting = { throw IOException("NAS went away") }
        assertFailsWith<IOException> { places.move("Downloads/film.mp4", "NAS/film.mp4") }
        assertTrue(File(downloads, "film.mp4").isFile)
        assertFalse(File(top, "Nas/film.mp4").exists())
    }

    @Test
    fun aPhotoTakenWhileItsFolderMovesToTheNasIsKept() {
        listOf("Camera/a.jpg", "Camera/b.jpg").forEach(::put)
        val nas = NasLike(File(top, "Nas").apply { mkdirs() })
        val places = PlacesFileSystem(mapOf("Downloads" to AndroidFileSystem(downloads), "NAS" to nas))

        nas.whileWriting = { put("Camera/new.jpg") }
        places.move("Downloads/Camera", "NAS/Camera")
        assertEquals(listOf("new.jpg"), File(downloads, "Camera").list()!!.toList())
        assertEquals(listOf("a.jpg", "b.jpg"), File(top, "Nas/Camera").list()!!.sorted())
    }

    @Test
    fun aCopyOrZipThatCannotStartLeavesTheFileAlreadyThere() {
        put("report.pdf")
        val nas = NasLike(File(top, "Nas").apply { mkdirs() })
        val places = PlacesFileSystem(mapOf("Downloads" to AndroidFileSystem(downloads, emptySet()), "NAS" to nas))
        // These two turn up between the look and the write, as when a NAS drops out for a moment.
        val report = File(top, "Nas/report.pdf").apply { writeText("mine") }
        val zip = File(top, "Nas/old.zip").apply { writeText("mine too") }
        nas.missedOnce = true
        assertFailsWith<IOException> { places.copyFile("Downloads/report.pdf", "NAS/report.pdf") }
        nas.missedOnce = true
        assertFailsWith<IOException> { places.zip(listOf("Downloads/report.pdf"), "NAS/old.zip") }

        assertEquals("mine", report.readText())
        assertEquals("mine too", zip.readText())
    }

    @Test
    fun aNasThatIsOffIsNotTakenForAnEmptyOne() {
        // No such device, like a NAS that is switched off. (Windows shares files itself on 127.0.0.1.)
        val places = PlacesFileSystem(mapOf("NAS" to SmbFileSystem("nas.invalid", "share", "", "")))
        assertFalse(places.exists("NAS/film.mp4"))
        assertFailsWith<IOException> { places.existsOrThrow("NAS/film.mp4") }
    }

    /** A place that isn't on this computer's own disk. [whileWriting] runs once a new file is started. */
    private class NasLike(root: File) : RootBackend {
        var whileWriting: (String) -> Unit = {}

        /** The next look finds nothing, whatever is there. */
        var missedOnce = false
        private val disk = AndroidFileSystem(root, emptySet())
        override val root = "nas"
        override fun list(path: String) = disk.list(path)
        override fun info(path: String) = disk.info(path)
        override fun exists(path: String) = !missedOnce.also { missedOnce = false } && disk.exists(path)
        override fun mkdirs(path: String) = disk.mkdirs(path)
        override fun move(from: String, to: String) = disk.move(from, to)
        override fun removeEmptyFolder(path: String) = disk.removeEmptyFolder(path)
        override fun openIn(path: String): InputStream = disk.openIn(path)
        override fun openOut(path: String): OutputStream = disk.openOut(path).also { out ->
            runCatching { whileWriting(path) }.onFailure { e ->
                return object : OutputStream() {
                    override fun write(b: Int) = throw e
                    override fun close() = out.close()
                }
            }
        }
        override fun delete(path: String) = disk.delete(path)
    }

    private companion object {
        const val OLD = 1_577_880_000_000L
    }
}
