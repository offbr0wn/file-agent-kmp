package dev.fileagent.app.backup

import dev.fileagent.app.BackupNotes
import dev.fileagent.app.Crypto
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class BackupNotesTest {
    @Test
    fun backUpNowAlwaysSaysHowItWent() {
        assertEquals("All backed up. Nothing new to send.", BackupNotes.backedUp(0))
        assertEquals("Backed up 1 new file.", BackupNotes.backedUp(1))
        assertEquals("Backed up 3 new files.", BackupNotes.backedUp(3))
    }

    @Test
    fun lastBackupUnderAMinuteAgoReadsJustNow() {
        val now = 10_000_000L
        assertEquals("just now", BackupNotes.lastBackup(now - 20_000, now) { "0 minutes ago" })
        assertEquals("5 minutes ago", BackupNotes.lastBackup(now - 300_000, now) { "5 minutes ago" })
    }

    @Test
    fun lastBackupMovesOnlyWhenTheCloudCopyChanged() {
        assertEquals(100L, BackupNotes.lastBackupAfterSync(previous = 100L, changed = false, now = 900L))
        assertEquals(900L, BackupNotes.lastBackupAfterSync(previous = 100L, changed = true, now = 900L))
        assertEquals(900L, BackupNotes.lastBackupAfterSync(previous = 0L, changed = false, now = 900L))
    }

    @Test
    fun sealedFilesOpenOnlyUnderTheirOwnName() {
        val key = ByteArray(32) { it.toByte() }
        val sealed = Crypto.seal(key, "hello".toByteArray(), "a")
        assertArrayEquals("hello".toByteArray(), Crypto.open(key, sealed, "a"))
        assertThrows(Exception::class.java) { Crypto.open(key, sealed, "b") }
    }
}
