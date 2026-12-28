package dev.fileagent.fs

import java.io.File
import java.nio.charset.Charset
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

/** Zips made by older Windows tools, whose names aren't in UTF-8. */
class OldZipNamesTest {
    private val top: File = Files.createTempDirectory("zips").toFile()
    private val disk = DesktopFileSystem(top)

    /** Names as the unzip asked for them: a computer set to plain English letters can't show them on its disk. */
    private val written = mutableListOf<String>()
    private val fs = PlacesFileSystem(
        mapOf(
            "Downloads" to object : RootBackend by disk {
                override fun openOut(path: String) = disk.openOut(path).also { written += path }
            },
        ),
    )

    @AfterTest
    fun clean() {
        top.deleteRecursively()
    }

    private fun zip(letters: Charset, vararg names: String) = ZipOutputStream(File(top, "old.zip").outputStream(), letters).use { zip ->
        names.forEach {
            zip.putNextEntry(ZipEntry(it))
            zip.write(it.toByteArray())
            zip.closeEntry()
        }
    }

    @Test
    fun oldWindowsNamesKeepTheirAccents() {
        zip(Charset.forName("IBM437"), "plain.txt", "Café/résumé.txt")

        assertEquals(2, fs.unzip("Downloads/old.zip", "Downloads/old") {})
        assertEquals(listOf("old/plain.txt", "old/Café/résumé.txt"), written.takeLast(2))
        assertEquals("Café/résumé.txt", File(top, "old/Café/résumé.txt").readText())
    }

    @Test
    fun newNamesAreStillReadAsTheyAre() {
        zip(Charsets.UTF_8, "Café/日本.txt")

        assertEquals(1, fs.unzip("Downloads/old.zip", "Downloads/old") {})
        assertEquals(listOf("old/Café/日本.txt"), written)
        assertEquals("Café/日本.txt", File(top, "old/Café/日本.txt").readText())
    }

    @Test
    fun stoppingTheSecondTryLeavesNothing() {
        zip(Charset.forName("IBM437"), "plain.txt", "résumé.txt")
        var starts = 0
        assertFailsWith<IllegalStateException> {
            fs.unzip("Downloads/old.zip", "Downloads/old") { if (++starts > 1) error("stop") }
        }
        assertFalse(File(top, "old").exists())
    }
}
