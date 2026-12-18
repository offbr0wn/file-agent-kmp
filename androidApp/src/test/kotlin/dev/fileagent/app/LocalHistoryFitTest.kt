package dev.fileagent.app

import dev.fileagent.app.ai.LocalLlm
import org.junit.Assert.assertEquals
import org.junit.Test

class LocalHistoryFitTest {
    private fun fit(sizes: List<Int>, turns: List<Boolean>, budget: Int) = LocalLlm.fitFrom(sizes, turns, budget)

    @Test
    fun keepsEverythingWhenItFits() {
        assertEquals(0, fit(listOf(10, 10, 10), listOf(true, false, true), 100))
    }

    @Test
    fun dropsOldestAndStartsOnAQuestion() {
        // user, model, tool, model, user(new question): the first 3 are too much.
        val sizes = listOf(100, 100, 5000, 100, 50)
        val turns = listOf(true, false, false, false, true)
        assertEquals(4, fit(sizes, turns, 1000))
        assertEquals(0, fit(sizes, turns, 10_000))
    }

    @Test
    fun neverCutsTheQuestionBeingWorkedOn() {
        // user question, then a long run of tool steps that alone is over budget.
        val sizes = listOf(50, 100, 3000, 100, 3000)
        val turns = listOf(true, false, false, false, false)
        assertEquals(0, fit(sizes, turns, 1000))
    }

    @Test
    fun emptyHistory() {
        assertEquals(0, fit(emptyList(), emptyList(), 10))
    }

    @Test
    fun oldWrappedFollowUpsBecomeTheQuestionAlone() {
        val old = "New message from the user (the current plan has 0 changes): okay then tell me\nReply briefly. If the question " +
            "is about files, use list_dir first. Then call finish with a one-line summary."
        assertEquals("okay then tell me", LocalLlm.plainQuestion(old))
        assertEquals("tidy Download", LocalLlm.plainQuestion("tidy Download"))
    }
}
