package dev.fileagent.app.data

import dev.fileagent.app.PlaceConfig
import dev.fileagent.app.PlaceType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class IncomingFilesTest {
    private val places = listOf(
        PlaceConfig("Download", PlaceType.Local, localPath = "Download"),
        PlaceConfig("Screenshots", PlaceType.Local, localPath = "DCIM/Screenshots"),
        PlaceConfig("NAS", PlaceType.Smb, host = "1.2.3.4", share = "x"),
    )

    @Test fun findsThePlaceThatHoldsAFile() {
        assertEquals("Download/a.pdf", IncomingFiles.placePathFor("Download/a.pdf", places))
        assertEquals("Download/Old/a.pdf", IncomingFiles.placePathFor("/Download/Old/a.pdf", places))
        assertEquals("Screenshots/s.png", IncomingFiles.placePathFor("DCIM/Screenshots/s.png", places))
    }

    @Test fun noPlaceForOtherFolders() {
        assertNull(IncomingFiles.placePathFor("WhatsApp/Media/a.jpg", places))
        assertNull(IncomingFiles.placePathFor("Downloads2/a.jpg", places))
        assertNull(IncomingFiles.placePathFor("DCIM/a.jpg", places))
    }

    @Test fun theClosestPlaceWins() {
        val nested = places + PlaceConfig("DCIM", PlaceType.Local, localPath = "DCIM")
        assertEquals("Screenshots/s.png", IncomingFiles.placePathFor("DCIM/Screenshots/s.png", nested))
        assertEquals("DCIM/Camera/c.jpg", IncomingFiles.placePathFor("DCIM/Camera/c.jpg", nested))
    }

    @Test fun newPlacesGetFreeNames() {
        assertEquals("Media", IncomingFiles.newPlaceName("WhatsApp/Media", listOf("Download")))
        assertEquals("Download 2", IncomingFiles.newPlaceName("Other/Download", listOf("Download")))
        assertEquals("Download 3", IncomingFiles.newPlaceName("Other/Download", listOf("Download", "Download 2")))
    }

    @Test fun copiesGetFreeFileNames() {
        val taken = setOf("a.jpg", "a (2).jpg", "notes")
        assertEquals("b.jpg", IncomingFiles.freeName("b.jpg") { it in taken })
        assertEquals("a (3).jpg", IncomingFiles.freeName("a.jpg") { it in taken })
        assertEquals("notes (2)", IncomingFiles.freeName("notes") { it in taken })
    }

    @Test fun addsOnlyFoldersNoPlaceHolds() {
        val list = IncomingFiles.withFolders(listOf("WhatsApp/Media", "Download/Old", "WhatsApp/Media/"), places)
        assertEquals(places + PlaceConfig("Media", PlaceType.Local, localPath = "WhatsApp/Media"), list)
        assertSame(places, IncomingFiles.withFolders(listOf("Download/From other apps"), places))
    }

    private val own = "dev.fileagent.app"

    @Test fun readsFilesInSharedStorage() {
        val root = kotlin.io.path.createTempDirectory().toFile()
        val storage = java.io.File(root, "storage/emulated/0").apply { mkdirs() }
        assertTrue(IncomingFiles.mayRead("file", null, "${storage.path}/Download/a.pdf", own, storage.path))
        assertTrue(IncomingFiles.mayRead("content", "com.whatsapp.provider", "/external/a.jpg", own, storage.path))
        root.deleteRecursively()
    }

    @Test fun refusesFileLinksToTheAppsPrivateFiles() {
        val root = kotlin.io.path.createTempDirectory().toFile()
        val storage = java.io.File(root, "storage/emulated/0").apply { mkdirs() }
        val private = java.io.File(root, "data/data/$own/files").apply { mkdirs() }
        assertFalse(IncomingFiles.mayRead("file", null, "${private.path}/chats/1.json", own, storage.path))
        // ".." can't climb out of storage.
        assertFalse(IncomingFiles.mayRead("file", null, "${storage.path}/../../../data/data/$own/files/x", own, storage.path))
        // A folder whose name only starts like storage isn't in it.
        assertFalse(IncomingFiles.mayRead("file", null, "${storage.path}2/a.pdf", own, storage.path))
        assertFalse(IncomingFiles.mayRead("file", null, null, own, storage.path))
        root.deleteRecursively()
    }

    @Test fun refusesTheAppsOwnProviderForPrivateFiles() {
        val storage = "/storage/emulated/0"
        assertFalse(IncomingFiles.mayRead("content", "$own.files", "/app/chats/1.json", own, storage))
        assertFalse(IncomingFiles.mayRead("content", "$own.files", "/cache/view/a.jpg", own, storage))
        assertFalse(IncomingFiles.mayRead("content", "$own.debug.files", "/app/x", "$own.debug", storage))
        // File Agent's own link to a shared file (Open with File Agent from its own Files tab) still works.
        assertTrue(IncomingFiles.mayRead("content", "$own.files", "/storage/Download/a.pdf", own, storage))
        assertFalse(IncomingFiles.mayRead("content", null, "/a", own, storage))
        assertFalse(IncomingFiles.mayRead("http", "example.com", "/a", own, storage))
    }

    @Test fun aUserNumberInFrontDoesNotHideTheAppsOwnProvider() {
        val storage = "/storage/emulated/0"
        // Android reads "0@name" as "name", for the phone's first user.
        assertFalse(IncomingFiles.mayRead("content", "0@$own.files", "/app/chats/1.json", own, storage))
        assertFalse(IncomingFiles.mayRead("content", "0@", "/app/chats/1.json", own, storage))
        assertTrue(IncomingFiles.mayRead("content", "0@$own.files", "/storage/Download/a.pdf", own, storage))
        assertTrue(IncomingFiles.mayRead("content", "10@media", "/external/images/media/1", own, storage))
    }
}
