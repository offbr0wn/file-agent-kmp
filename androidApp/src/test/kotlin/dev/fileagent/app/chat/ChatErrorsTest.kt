package dev.fileagent.app.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChatErrorsTest {
    @Test fun `free plan with no quota for the model`() {
        val text = "AI error 429: You exceeded your current quota. * Quota exceeded for metric: " +
            "generate_content_free_tier_requests, limit: 0, model: gemini-3.1-pro. Please retry in 10h2m15.7s."
        assertEquals(ChatErrorKind.NoFreeQuota, ChatErrors.read(text).kind)
    }

    @Test fun `a used up limit says when it resets`() {
        val text = "AI error 429: Quota exceeded for metric: generate_content_free_tier_requests, limit: 20. Please retry in 10h2m15.7s."
        assertEquals(ChatError(ChatErrorKind.LimitReached, 603), ChatErrors.read(text))
        assertEquals(1, ChatErrors.retryMinutes("Please retry in 36.2s"))
        assertEquals(5, ChatErrors.retryMinutes("retry in 5m"))
        assertNull(ChatErrors.retryMinutes("Rate limit reached"))
        assertEquals(ChatError(ChatErrorKind.LimitReached), ChatErrors.read("AI error 429: Rate limit reached"))
    }

    @Test fun `key, busy and anything else`() {
        assertEquals(ChatErrorKind.KeyRefused, ChatErrors.read("AI error 401: Incorrect API key provided").kind)
        assertEquals(ChatErrorKind.KeyRefused, ChatErrors.read("AI error 403: Permission denied").kind)
        assertEquals(ChatErrorKind.Busy, ChatErrors.read("AI error 503: The model is overloaded").kind)
        assertEquals(ChatErrorKind.Other, ChatErrors.read("AI error 400: Bad request").kind)
        assertEquals(ChatErrorKind.Other, ChatErrors.read("Unable to resolve host").kind)
        // Our own server's problems keep the old card.
        assertEquals(ChatErrorKind.Other, ChatErrors.read("AI error 401: expired", ownKey = false).kind)
    }
}
