package dev.fileagent.app.data

import dev.fileagent.app.PlaceConfig
import dev.fileagent.app.PlaceType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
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
}
