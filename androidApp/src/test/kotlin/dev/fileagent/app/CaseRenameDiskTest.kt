package dev.fileagent.app

import dev.fileagent.fs.AndroidFileSystem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.nio.file.Files

/** Renames that only change upper and lower case, on real files. */
class CaseRenameDiskTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun `case only rename works where the new name finds the file itself`() {
        val root = tmp.newFolder("storage")
        val old = File(root, "Download/photo.jpg").apply { parentFile!!.mkdirs(); writeText("pic") }
        // Phone storage ignores case, so "Photo.jpg" is the same file as "photo.jpg". This test
        // disk doesn't, so a second link to the same file stands in for that.
        Files.createLink(File(root, "Download/Photo.jpg").toPath(), old.toPath())

        AndroidFileSystem(root).move("Download/photo.jpg", "Download/Photo.jpg")

        assertEquals(listOf("Photo.jpg"), File(root, "Download").list()!!.toList())
        assertEquals("pic", File(root, "Download/Photo.jpg").readText())
    }

    @Test fun `a different file whose name differs only in case is never replaced`() {
        val root = tmp.newFolder("storage")
        File(root, "Download").mkdirs()
        File(root, "Download/photo.jpg").writeText("mine")
        File(root, "Download/Photo.jpg").writeText("other")

        val failed = runCatching { AndroidFileSystem(root).move("Download/photo.jpg", "Download/Photo.jpg") }
        assertTrue(failed.exceptionOrNull() is IOException)
        assertEquals("mine", File(root, "Download/photo.jpg").readText())
        assertEquals("other", File(root, "Download/Photo.jpg").readText())
        assertFalse(File(root, "Download").list()!!.any { it.startsWith(".") })
    }
}
