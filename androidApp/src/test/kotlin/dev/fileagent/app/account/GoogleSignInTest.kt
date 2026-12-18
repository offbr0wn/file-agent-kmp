package dev.fileagent.app.account

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GoogleSignInTest {
    @Test
    fun aRealCancelStaysSilent() {
        assertTrue(GoogleSignIn.userClosed("activity is cancelled by the user."))
        assertTrue(GoogleSignIn.userClosed(null))
    }

    @Test
    fun setUpProblemsReportedAsCancelShowAnError() {
        assertFalse(GoogleSignIn.userClosed("[16] Account reauth failed."))
        assertFalse(GoogleSignIn.userClosed("Developer console is not set up correctly."))
    }
}
