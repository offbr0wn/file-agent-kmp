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
    fun removesApiKeys() {
        assertNoLeak("AI error 401: Incorrect API key provided: sk-proj-abc123DEF456ghi789. Check it.", "abc123", "sk-proj")
        assertNoLeak("AI error 401: Incorrect API key provided: sk-pr*****x9Zq", "x9Zq", "sk-pr")
        assertNoLeak("invalid x-api-key sk-ant-api03-AbCdEf123456", "AbCdEf", "sk-ant")
        assertNoLeak("API key not valid: AIzaSyD4f9Kq-1x2y3z4w5", "AIzaSy", "D4f9Kq")
        assertNoLeak("Invalid API Key gsk_8f7e6d5c4b3a2910 for Groq", "8f7e6d", "gsk_")
        assertNoLeak("Bad token xai-QWERTY123456 and fa_live9876abcd", "QWERTY", "fa_live")
        assertNoLeak("Unauthorized: Bearer a1B2c3D4e5F6g7H8i9J0k1L2m3N4", "a1B2c3D4")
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
