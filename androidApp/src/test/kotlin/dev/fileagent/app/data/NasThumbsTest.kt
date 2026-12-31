package dev.fileagent.app.data

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import dev.fileagent.fs.AndroidFileSystem
import dev.fileagent.fs.PlacesFileSystem
import dev.fileagent.fs.RootBackend
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.IOException
import java.io.InputStream

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class NasThumbsTest {
    @get:Rule val tmp = TemporaryFolder()

    /** A folder standing in for a NAS share, counting the files read from it. */
    private class FakeNas(private val disk: AndroidFileSystem) : RootBackend by disk {
        var reads = 0
        var away = false
        override fun info(path: String) = if (away) null else disk.info(path)
        override fun openIn(path: String): InputStream {
            reads++
            if (away) throw IOException("NAS is off")
            return disk.openIn(path)
        }
    }

    private lateinit var share: File
    private lateinit var kept: File
    private lateinit var nas: FakeNas

    @Before
    fun setUp() {
        share = tmp.newFolder("share")
        kept = File(tmp.root, "kept")
        nas = FakeNas(AndroidFileSystem(share, emptySet()))
    }

    private fun thumbs(maxBytes: Long = 1_000_000) = NasThumbs(
        fs = { PlacesFileSystem(mapOf("NAS" to nas)) },
        isNas = { it.startsWith("NAS/") },
        dir = kept,
        maxBytes = maxBytes,
        shrink = { BitmapFactory.decodeFile(it.path)?.let { b -> Bitmap.createScaledBitmap(b, 64, 64, true) } },
    )

    private fun picture(name: String, color: Int = Color.RED) = File(share, name).also { f ->
        val b = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
        f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 90, it) }
    }

    @Test
    fun aPhotoIsReadOnceAndThenKept() = runBlocking {
        picture("a.jpg")
        val first = thumbs().fileFor("NAS/a.jpg")!!
        assertEquals(64, BitmapFactory.decodeFile(first.path).width)
        assertEquals(first, thumbs().fileFor("NAS/a.jpg")) // also after the app restarts
        assertEquals(1, nas.reads)
        assertEquals(listOf(first.name), kept.list()!!.toList()) // no half-made copies left
    }

    @Test
    fun aChangedPhotoGetsANewPicture() = runBlocking {
        val file = picture("a.jpg")
        val first = thumbs().fileFor("NAS/a.jpg")
        picture("a.jpg", Color.BLUE)
        file.setLastModified(1_600_000_000_000)
        assertNotEquals(first, thumbs().fileFor("NAS/a.jpg"))
    }

    @Test
    fun documentsAndPhoneFilesAreLeftAlone() = runBlocking {
        File(share, "a.pdf").writeText("x")
        assertNull(thumbs().fileFor("NAS/a.pdf"))
        assertNull(thumbs().fileFor("Download/a.jpg"))
        assertEquals(0, nas.reads)
    }

    @Test
    fun aBrokenPhotoIsOnlyTriedOnce() = runBlocking {
        File(share, "bad.jpg").writeText("not a picture")
        val t = thumbs()
        repeat(2) { assertNull(t.fileFor("NAS/bad.jpg")) }
        assertEquals(1, nas.reads)
    }

    @Test
    fun aNasThatWasAwayIsTriedAgain() = runBlocking {
        picture("a.jpg")
        val t = thumbs()
        nas.away = true
        assertNull(t.fileFor("NAS/a.jpg"))
        nas.away = false
        assertNotNull(t.fileFor("NAS/a.jpg"))
    }

    @Test
    fun oldPicturesGoWhenThereAreTooMany() = runBlocking {
        listOf("a.jpg", "b.jpg", "c.jpg").forEach { picture(it) }
        val t = thumbs(maxBytes = 1)
        val a = t.fileFor("NAS/a.jpg")!!
        t.fileFor("NAS/b.jpg")
        val c = t.fileFor("NAS/c.jpg")!!
        assertTrue(!a.exists() && c.exists())
    }
}
