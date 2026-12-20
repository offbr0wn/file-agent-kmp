package dev.fileagent.app.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class FitTextScaleTest {
    @Test fun normalSizeIsUntouched() {
        assertEquals(1f, fitTextScale(phone = 1f, app = 1f, widthDp = 390), 0.001f)
        assertEquals(0.85f, fitTextScale(phone = 0.85f, app = 1f, widthDp = 320), 0.001f)
    }

    @Test fun phoneAndAppSizesMultiplyBelowTheCap() {
        assertEquals(1.3f * 1.15f, fitTextScale(phone = 1.3f, app = 1.15f, widthDp = 390), 0.001f)
    }

    @Test fun biggestTextStopsAtTheCap() {
        assertEquals(MAX_TEXT_SCALE, fitTextScale(phone = 2f, app = 1.3f, widthDp = 390), 0.001f)
        assertEquals(MAX_TEXT_SCALE, fitTextScale(phone = 2f, app = 1f, widthDp = 800), 0.001f)
    }

    @Test fun smallPhonesStopSooner() {
        assertEquals(SMALL_PHONE_MAX_SCALE, fitTextScale(phone = 2f, app = 1f, widthDp = 320), 0.001f)
        assertEquals(MAX_TEXT_SCALE, fitTextScale(phone = 2f, app = 1f, widthDp = SMALL_PHONE_DP), 0.001f)
    }

    @Test fun unknownWidthUsesTheNormalCap() {
        assertEquals(MAX_TEXT_SCALE, fitTextScale(phone = 2f, app = 1f, widthDp = 0), 0.001f)
    }
}
