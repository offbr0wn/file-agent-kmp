package dev.fileagent.app.data

import android.app.Application
import android.graphics.Bitmap
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class SavePictureTest {
    private val picture = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888)

    /** A phone that fills up after a few bytes. */
    private class Full : OutputStream() {
        private var room = 100

        override fun write(b: Int) {
            if (room-- <= 0) throw IOException("No space left on device")
        }
    }

    @Test
    fun aPictureThatDoesNotFitIsAFailure() {
        Bitmap.CompressFormat.entries.filter { it.name == "JPEG" || it.name == "PNG" }.forEach { format ->
            assertTrue(format.name, runCatching { picture.writeTo(Full(), format) }.exceptionOrNull() is IOException)
        }
    }

    @Test
    fun aPictureThatFitsIsSaved() {
        val out = ByteArrayOutputStream()
        picture.writeTo(out, Bitmap.CompressFormat.JPEG)
        assertTrue(out.size() > 0)
    }
}
