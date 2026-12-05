package dev.fileagent.app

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
    }
}
