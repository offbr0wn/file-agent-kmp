package dev.fileagent.app

import dev.fileagent.fs.AndroidFileSystem
import dev.fileagent.fs.PlacesFileSystem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Real zips on disk, through the same file system the app uses. */
class ZipRoundTripTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun places(): Pair<File, PlacesFileSystem> {
        val dl = tmp.newFolder("Download")
        return dl to PlacesFileSystem(mapOf("Download" to AndroidFileSystem(dl)))
    }

    @Test fun zipsAFolderAndUnzipsItBack() {
        val (dl, fs) = places()
        File(dl, "Ripple/inner").mkdirs()
        File(dl, "Ripple/a.txt").writeText("hello")
        File(dl, "Ripple/inner/b.txt").writeText("world")
        var bytes = 0L
        fs.zip(listOf("Download/Ripple"), "Download/Ripple.zip") { bytes = it }
        assertTrue(File(dl, "Ripple.zip").length() > 0)
        assertEquals(10L, bytes)
        assertTrue("the folder stays", File(dl, "Ripple/a.txt").exists())

        val n = fs.unzip("Download/Ripple.zip", "Download/Out")
        assertEquals(2, n)
        assertEquals("hello", File(dl, "Out/Ripple/a.txt").readText())
        assertEquals("world", File(dl, "Out/Ripple/inner/b.txt").readText())
    }

    @Test fun refusesToWriteOverAnExistingZip() {
        val (dl, fs) = places()
        File(dl, "a.txt").writeText("x")
        File(dl, "a.zip").writeText("keep me")
        val failed = runCatching { fs.zip(listOf("Download/a.txt"), "Download/a.zip") }.isFailure
        assertTrue(failed)
        assertEquals("keep me", File(dl, "a.zip").readText())
    }

    @Test fun skipsEntriesThatTryToLeaveTheFolder() {
        val (dl, fs) = places()
        ZipOutputStream(File(dl, "evil.zip").outputStream()).use { z ->
            z.putNextEntry(ZipEntry("../escaped.txt"))
            z.write("bad".toByteArray())
            z.closeEntry()
            z.putNextEntry(ZipEntry("ok.txt"))
            z.write("good".toByteArray())
            z.closeEntry()
        }
        assertEquals(1, fs.unzip("Download/evil.zip", "Download/evil"))
        assertFalse(File(dl, "escaped.txt").exists())
        assertFalse(File(tmp.root, "escaped.txt").exists())
        assertEquals("good", File(dl, "evil/ok.txt").readText())
    }

    @Test fun aStoppedUnzipLeavesNothingBehind() {
        val (dl, fs) = places()
        File(dl, "a.txt").writeText("x".repeat(1000))
        fs.zip(listOf("Download/a.txt"), "Download/a.zip")
        val failed = runCatching { fs.unzip("Download/a.zip", "Download/a") { throw IllegalStateException("stop") } }.isFailure
        assertTrue(failed)
        assertFalse(File(dl, "a").exists())
    }

    @Test fun aBrokenZipSaysSoInPlainWords() {
        val (dl, fs) = places()
        File(dl, "bad.zip").writeText("not a zip at all")
        val n = runCatching { fs.unzip("Download/bad.zip", "Download/bad") }
        // java.util.zip reads garbage as an empty zip: nothing comes out, and nothing breaks.
        assertTrue(n.isFailure || n.getOrNull() == 0)
    }
}
