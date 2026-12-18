package dev.fileagent.app.update

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayUpdateErrorsTest {
    @Test
    fun notOwnedAndNoPlayStoreAreExpected() {
        assertTrue(PlayUpdateErrors.isNotFromPlay(-10))
        assertTrue(PlayUpdateErrors.isNotFromPlay(-9))
    }

    @Test
    fun otherPlayErrorsAreStillReported() {
        // API not available, internal error, download not present.
        listOf(-3, -100, -7, 0).forEach { assertFalse(PlayUpdateErrors.isNotFromPlay(it)) }
        listOf(-3, -100, -7, -10, 0).forEach { assertFalse(PlayUpdateErrors.isDeviceNotReady(it)) }
    }

    @Test
    fun deviceStateBlockIsExpected() {
        assertTrue(PlayUpdateErrors.isDeviceNotReady(-6))
        assertFalse(PlayUpdateErrors.isNotFromPlay(-6))
    }
}
