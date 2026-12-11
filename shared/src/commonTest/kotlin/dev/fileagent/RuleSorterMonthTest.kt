package dev.fileagent

import dev.fileagent.agent.PlannedAction
import dev.fileagent.rules.RuleSorter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RuleSorterMonthTest {
    @Test
    fun monthOfKnownDates() {
        assertEquals("1970-01", RuleSorter.monthOf(0))
        assertEquals("2026-12", RuleSorter.monthOf(1_796_990_000_000)) // 11 Dec 2026
        assertEquals("2024-02", RuleSorter.monthOf(1_709_164_800_000)) // 29 Feb 2024
        assertEquals("1969-12", RuleSorter.monthOf(-1))
    }

    @Test
    fun byMonthMovesIntoMonthFoldersWithoutSorted() {
        val fs = FakeFs(listOf("Screenshots/a.png", "Screenshots/b.png"))
        val plan = RuleSorter(fs, minAgeMillis = 0).plan("Screenshots", 1, byMonth = true)
        val moves = plan.actions.filterIsInstance<PlannedAction.Move>()
        assertEquals(listOf("Screenshots/1970-01/a.png", "Screenshots/1970-01/b.png"), moves.map { it.to })
        assertTrue(plan.actions.none { it is PlannedAction.Mkdir && it.path.endsWith("Sorted") })
    }

    @Test
    fun byMonthUsesThePhonesTimeZone() {
        // FakeFs files changed at 00:00 UTC on 1 Jan 1970: an hour behind UTC that is still December 1969.
        val fs = FakeFs(listOf("Shots/a.png"))
        val plan = RuleSorter(fs, minAgeMillis = 0, zoneOffsetMillis = { -3_600_000L }).plan("Shots", 1, byMonth = true)
        assertEquals("Shots/1969-12/a.png", plan.actions.filterIsInstance<PlannedAction.Move>().single().to)
    }

    @Test
    fun photosOnlyNeedsPicturesOrVideos() {
        val sorter = RuleSorter(FakeFs(listOf("Shots/a.png", "Shots/b.mp4", "Docs/c.pdf", "Docs/d.png")))
        assertTrue(sorter.photosOnly("Shots"))
        assertFalse(sorter.photosOnly("Docs"))
        assertFalse(sorter.photosOnly("Empty"))
    }
}
