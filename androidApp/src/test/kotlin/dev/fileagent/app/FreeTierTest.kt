package dev.fileagent.app

import dev.fileagent.app.ai.ModelInfo
import dev.fileagent.app.ai.geminiThinks
import dev.fileagent.app.ai.noFreeQuota
import dev.fileagent.app.ai.startingModel
import dev.fileagent.llm.AiApiException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FreeTierTest {
    private val proOnFree = "You exceeded your current quota, please check your plan and billing details. " +
        "* Quota exceeded for metric: generativelanguage.googleapis.com/generate_content_free_tier_requests, limit: 0, " +
        "model: gemini-3.1-pro. Please retry in 10h2m15s."

    @Test fun `a free key with no Pro quota is spotted`() {
        assertTrue(noFreeQuota(AiApiException(429, proOnFree)))
    }

    @Test fun `a normal rate limit is not`() {
        val busy = "Quota exceeded for metric: generate_content_free_tier_requests, limit: 10, model: gemini-3.8-flash"
        assertFalse(noFreeQuota(AiApiException(429, busy)))
        assertFalse(noFreeQuota(AiApiException(400, proOnFree)))
        assertFalse(noFreeQuota(IllegalStateException(proOnFree)))
    }

    @Test fun `Gemini falls back to full Flash, others to their first model`() {
        val gemini = listOf(
            ModelInfo("gemini-3.1-pro-preview", "Pro", true),
            ModelInfo("gemini-3.5-flash-lite", "Flash Lite", true),
            ModelInfo("gemini-3.8-flash", "Flash", true),
        )
        assertEquals("gemini-3.8-flash", startingModel(Provider.Gemini, gemini)?.id)
        assertEquals("gemini-3.5-flash-lite", startingModel(Provider.Gemini, gemini.take(2))?.id)
        assertEquals("gemini-3.1-pro-preview", startingModel(Provider.OpenAI, gemini)?.id)
    }

    @Test fun `only Gemini models that think get reasoning_effort`() {
        assertTrue(geminiThinks("gemini-flash-latest"))
        assertTrue(geminiThinks("models/gemini-3.8-flash"))
        assertTrue(geminiThinks("gemini-2.5-flash-lite"))
        assertFalse(geminiThinks("gemini-2.0-flash"))
        assertFalse(geminiThinks("gemma-3-27b-it"))
    }
}
