package dev.fileagent.app.ui

import dev.fileagent.app.chat.ReplyBlocks
import org.junit.Assert.assertEquals
import org.junit.Test

class ReplySettledTest {
    @Test
    fun appliedPlanDropsWaitingWords() {
        val reply = "::tags Nothing moved yet | Undo any time\n" +
            "The Ripple wallpaper pack folder is planned to move to Download. Tap apply to make the move."
        assertEquals(
            "::tags Undo any time\nThe Ripple wallpaper pack folder is planned to move to Download.",
            ReplyBlocks.settled(reply),
        )
    }

    @Test
    fun dropsTagsLineWhenAllLabelsWereWaiting() {
        assertEquals("Ready.", ReplyBlocks.settled("::tags Nothing deleted yet\nReady."))
    }

    @Test
    fun dropsLineThatOnlySaidToTap() {
        assertEquals("12 photos go to Pictures/2024.", ReplyBlocks.settled("12 photos go to Pictures/2024.\nTap Review plan to check it."))
    }

    @Test
    fun keepsOtherWordsAndBlocks() {
        val reply = "::stat 42 files | Sorted by type\n::tags Nothing deleted | Undo any time\nAll **done**."
        assertEquals(reply, ReplyBlocks.settled(reply))
    }
}
