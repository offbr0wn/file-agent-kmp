package dev.fileagent.app.data

import android.app.Application
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import dev.fileagent.app.PlaceConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** "Use copies" for files another app shared: all of them, or none left behind. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class SaveCopiesTest {
    @get:Rule
    val storage = TemporaryFolder()

    private var saved = emptyList<PlaceConfig>()

    private fun shared(name: String) = IncomingFile(Uri.fromFile(File(storage.root, "WhatsApp/$name")).toString(), name)

    private fun copies() = File(storage.root, IncomingFiles.COPIES_FOLDER).list().orEmpty().sorted()

    @Test fun aCopyThatFailsLeavesNoneBehindAndTryingAgainMakesNoDoubles() {
        val whatsApp = storage.newFolder("WhatsApp")
        File(whatsApp, "a.jpg").writeText("a")
        val files = GraphIncomingFiles(
            ApplicationProvider.getApplicationContext(),
            PlacesRepository({ saved }, { saved = it }),
            storage.root,
        )
        // The second file can't be read yet.
        val both = listOf(shared("a.jpg"), shared("b.jpg"))
        assertTrue(runCatching { files.saveCopies(both) }.isFailure)
        assertEquals(emptyList<String>(), copies())
        assertEquals(emptyList<PlaceConfig>(), saved)

        File(whatsApp, "b.jpg").writeText("b")
        assertEquals(listOf("From other apps/a.jpg", "From other apps/b.jpg"), files.saveCopies(both).map { it.placePath })
        assertEquals(listOf("a.jpg", "b.jpg"), copies())
        assertEquals(listOf(IncomingFiles.COPIES_FOLDER), saved.map { it.localPath })
    }
}
