package dev.fileagent.app.chat

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The plan card's progress and the notification read the same as when the ViewModel wrote them. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ChatTextTest {
    private val t = ResourceChatText(RuntimeEnvironment.getApplication().resources)

    @Test
    fun planLines() {
        assertEquals("Moving 3 of 10", t.progress(ApplyProgress(ApplyTask.Move, step = 3, total = 10)))
        assertEquals("Renaming 1 of 2", t.progress(ApplyProgress(ApplyTask.Rename, step = 1, total = 2)))
        assertEquals("Copying 12 files…", t.working(ApplyTask.Copy, 12))
        assertEquals("Moving…", t.working(ApplyTask.Move, 1))
        assertEquals("Putting files back…", t.undoing())
    }

    @Test
    fun bigCountsHaveCommas() {
        assertEquals("Moving 1,200 of 1,780", t.progress(ApplyProgress(ApplyTask.Move, step = 1200, total = 1780)))
        assertEquals("Moving 1,780 files…", t.working(ApplyTask.Move, 1780))
    }

    @Test
    fun packingLines() {
        val zip = ApplyProgress(ApplyTask.Zip, packing = true, name = "Photos.zip")
        assertEquals("Zipping Photos.zip…", t.progress(zip))
        assertEquals("Zipping Photos.zip · 40%", t.progress(zip.copy(percent = 40)))
        val copies = ApplyProgress(ApplyTask.Copy, total = 4, packing = true)
        assertEquals("Copying 4 files…", t.progress(copies))
        assertEquals("Copying 4 files · 7%", t.progress(copies.copy(percent = 7)))
    }
}
