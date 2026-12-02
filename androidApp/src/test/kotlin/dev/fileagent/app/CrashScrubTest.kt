package dev.fileagent.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class CrashScrubTest {
    private fun assertNoLeak(raw: String, vararg secrets: String) {
        val out = CrashScrub.clean(raw)
        secrets.forEach { assertFalse("'$it' leaked in: $out", out.contains(it)) }
    }

    @Test
    fun removesPathsAndFileNames() {
        assertNoLeak("Missing Photos/Holiday 2024/beach.jpg", "Photos", "Holiday", "beach")
        assertNoLeak("Already exists: Documents/tax return.pdf", "Documents", "tax", "return")
        assertNoLeak("/storage/emulated/0/DCIM/secret.png: open failed: ENOENT", "DCIM", "secret")
        assertNoLeak("Could not create Work", "Work")
        assertNoLeak("\"Holidays\" is not an allowed place. Allowed: Phone, NAS", "Holidays")
        assertNoLeak("Not found: invoice.pdf", "invoice")
        assertNoLeak("Can't open report.docx now", "report")
    }

    @Test
    fun removesLinksEmailsQuotesAndIds() {
        assertNoLeak("Failed smb://192.168.1.4/share/kids", "192.168", "kids")
        assertNoLeak("No account for jane.doe@example.com", "jane", "example")
        assertNoLeak("Unexpected reply 'please sort my wedding photos'", "wedding")
        assertNoLeak("Can't open 'kids party' now", "kids", "party")
        assertNoLeak("Account 2d77b633-afb3-40fe-b3bf-c49c6ce59cd7 missing", "2d77b633")
    }

    @Test
    fun keepsPlainErrorText() {
        assertEquals("Index 5 out of bounds for length 3", CrashScrub.clean("Index 5 out of bounds for length 3"))
        assertEquals(
            "Caused by java.lang.IllegalStateException in a coroutine",
            CrashScrub.clean("Caused by java.lang.IllegalStateException in a coroutine"),
        )
    }
}
