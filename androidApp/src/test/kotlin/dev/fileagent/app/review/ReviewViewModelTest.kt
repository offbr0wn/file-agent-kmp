package dev.fileagent.app.review

import dev.fileagent.agent.PlannedAction
import dev.fileagent.agent.UndoBatch
import dev.fileagent.app.data.UndoHistory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ReviewViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val scope = TestScope(dispatcher)

    private class FakePrefs : ReviewPrefs {
        override var goodTidies = emptyList<Long>()
        override var askedAt = 0L
        override var installedAt = START
    }

    private class FakeCard : ReviewCard {
        override var onPlay = true
        var shown = 0
        var offline = false

        override suspend fun show(): Boolean {
            if (offline) error("no Google Play")
            shown++
            return true
        }
    }

    private val prefs = FakePrefs()
    private val card = FakeCard()
    private val tidies = GoodTidies()
    private val undo = UndoHistory({ emptyList() }, {})
    private var now = START + 10 * DAY

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun vm(calm: Boolean = true) = ReviewViewModel(prefs, card, tidies, undo) { now }.also {
        it.onIntent(ReviewIntent.SetCalm(calm))
        scope.advanceUntilIdle()
    }

    /** A plan that went well, without waiting for what comes after it. */
    private fun apply(): Long {
        val at = ++now
        undo.add(UndoBatch("tidy", at, listOf(PlannedAction.Move("a", "b", ""))))
        tidies.report(at)
        scope.runCurrent()
        return at
    }

    private fun tidy(times: Int = 1) = repeat(times) {
        apply()
        scope.advanceUntilIdle()
    }

    @Test
    fun theThirdGoodTidyAsks() {
        vm()
        tidy(2)
        assertEquals(0, card.shown)
        tidy()
        assertEquals(1, card.shown)
        assertEquals(now, prefs.askedAt)
    }

    @Test
    fun theResultIsSeenFirst() {
        vm()
        tidy(2)
        apply()
        scope.advanceTimeBy(1_900)
        assertEquals(0, card.shown)
        scope.advanceTimeBy(200)
        assertEquals(1, card.shown)
    }

    @Test
    fun notInTheFirstThreeDays() {
        prefs.installedAt = now - 2 * DAY
        vm()
        tidy(5)
        assertEquals(0, card.shown)
        now += 2 * DAY
        tidy()
        assertEquals(1, card.shown)
    }

    @Test
    fun asksAgainOnlyAfterFourMonths() {
        vm()
        tidy(6)
        assertEquals(1, card.shown)
        now += 119 * DAY
        tidy()
        assertEquals(1, card.shown)
        now += 2 * DAY
        tidy()
        assertEquals(2, card.shown)
    }

    @Test
    fun anUndoneTidyDoesntCount() {
        vm()
        tidy(2)
        val third = apply()
        undo.take(third)
        scope.advanceUntilIdle()
        assertEquals(0, card.shown)
        assertEquals(2, prefs.goodTidies.size)
        tidy()
        assertEquals(1, card.shown)
    }

    @Test
    fun aBusyChatIsLeftAlone() {
        val vm = vm()
        tidy(2)
        apply()
        vm.onIntent(ReviewIntent.SetCalm(false)) // another plan came, or the app was left
        scope.advanceUntilIdle()
        assertEquals(0, card.shown)
        assertEquals(0L, prefs.askedAt)
        vm.onIntent(ReviewIntent.SetCalm(true))
        tidy()
        assertEquals(1, card.shown)
    }

    @Test
    fun aCardThatCouldntBeAskedForIsTriedAgain() {
        card.offline = true
        vm()
        tidy(3)
        assertEquals(0L, prefs.askedAt)
        card.offline = false
        tidy()
        assertEquals(1, card.shown)
    }

    @Test
    fun theSettingsRowOpensTheStorePageAndNeverTheCard() {
        val vm = vm()
        val effects = mutableListOf<ReviewEffect>()
        val job = scope.launch { vm.effects.collect { effects += it } }
        vm.onIntent(ReviewIntent.OpenStorePage)
        scope.advanceUntilIdle()
        assertEquals(listOf(ReviewEffect.OpenStorePage), effects)
        tidy(4) // they have just been there
        assertEquals(0, card.shown)
        job.cancel()
    }

    @Test
    fun theGithubVersionNeverAsks() {
        card.onPlay = false
        val vm = vm()
        tidy(5)
        assertEquals(0, card.shown)
        assertTrue(prefs.goodTidies.isEmpty())
        assertEquals(false, vm.state.value.onPlay)
    }

    private companion object {
        const val DAY = 86_400_000L
        const val START = 1_800_000_000_000L
    }
}
