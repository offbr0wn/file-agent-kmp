package dev.fileagent.app

import android.app.Application
import android.content.Intent
import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class IncomingIntentTest {
    private val link = Uri.parse("content://com.example.files/a.pdf")
    private val open = Intent(Intent.ACTION_VIEW, link)
    private val share = Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, link)

    @Test fun readsWhatAnotherAppSent() {
        assertEquals(Incoming.View(link.toString()), incomingFrom(open))
        assertEquals(Incoming.Share(listOf(link.toString())), incomingFrom(share))
    }

    @Test fun comingBackFromRecentAppsDoesNotSendItAgain() {
        for (old in listOf(open, share)) {
            assertNull(incomingFrom(Intent(old).addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)))
        }
    }
}
