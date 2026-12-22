package dev.fileagent.desktop.data

import dev.fileagent.desktop.HostOs
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SystemFoldersTest {
    private val home = File("/Users/me")

    private fun offLimits(path: String) = SystemFolders.isOffLimits(File(path), HostOs.Mac, home)

    @Test
    fun theMacsOwnFoldersCannotBePicked() {
        listOf("/", "/System", "/System/Library/Fonts", "/Applications", "/Users/me/Library/Mail", "/Volumes", "/Users/someone-else")
            .forEach { assertTrue(it, offLimits(it)) }
    }

    @Test
    fun thePersonsFoldersAndOtherDisksCan() {
        listOf("/Users/me", "/Users/me/Work", "/Users/me/Downloads/Trips", "/Volumes/Backup", "/Volumes/Backup/Films")
            .forEach { assertFalse(it, offLimits(it)) }
    }

    @Test
    fun theHomeFolderHidesTheLibrary() = assertTrue("Library" in SystemFolders.inside(home, HostOs.Mac, home))
}
