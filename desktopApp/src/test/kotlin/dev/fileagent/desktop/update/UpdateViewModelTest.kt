package dev.fileagent.desktop.update

import androidx.lifecycle.viewModelScope
import dev.fileagent.app.data.SavedValues
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class UpdateViewModelTest {
    private class Values : SavedValues {
        val all = mutableMapOf<String, String>()
        override fun get(name: String): String? = all[name]
        override fun put(vararg values: Pair<String, String?>) =
            values.forEach { (name, value) -> if (value == null) all.remove(name) else all[name] = value }
    }

    private val v57 = NewVersion(57, listOf("Faster"), "https://example.com/57", 100, "aa")

    private inner class Page : ReleaseSource {
        var newer: NewVersion? = v57
        var works = true
        var looks = 0

        override suspend fun look(build: Int): Releases {
            looks++
            if (!works) throw IOException("offline")
            return Releases(newer, listOf("Now $build"))
        }
    }

    private class FakeInstaller(override val build: Int?) : Installer {
        var obstacle: UpdateProblem? = null
        var tidied = 0
        val asked = mutableListOf<Int>()
        var progress: (Long) -> Unit = {}
        var end = CompletableDeferred<UpdateProblem?>()

        override fun obstacle() = obstacle

        override suspend fun prepare(version: NewVersion, onProgress: (Long) -> Unit): UpdateProblem? {
            asked += version.build
            progress = onProgress
            return end.await()
        }

        override fun swap(reopen: Boolean) = true

        override fun tidy() {
            tidied++
        }
    }

    private val saved = Values()
    private val memory = UpdateMemory(saved)
    private val page = Page()
    private var installer = FakeInstaller(52)
    private val main = StandardTestDispatcher()

    @Before fun setUp() = Dispatchers.setMain(main)

    @After fun tearDown() = Dispatchers.resetMain()

    private val models = mutableListOf<UpdateViewModel>()

    private fun TestScope.model() = UpdateViewModel(page, installer, memory, main) { 5 }.also {
        models += it
        runCurrent()
    }

    private fun TestScope.send(vm: UpdateViewModel, vararg intents: UpdateIntent) = intents.forEach {
        vm.onIntent(it)
        runCurrent()
    }

    /** The daily look never ends by itself. */
    private fun test(body: suspend TestScope.() -> Unit) = runTest(main) {
        try {
            body()
        } finally {
            models.forEach { it.viewModelScope.cancel() }
        }
    }

    @Test
    fun nothingShowsWhereTheAppCannotUpdateItself() = test {
        installer = FakeInstaller(null)
        val vm = model()
        assertFalse(vm.state.value.supported)
        assertNull(vm.state.value.card)
        assertEquals(0, page.looks)
    }

    @Test
    fun aNewVersionIsFoundOnOpeningButNotDownloaded() = test {
        val vm = model()
        assertEquals(UpdateCard.New, vm.state.value.card)
        assertEquals("1.0.57", vm.state.value.found?.name)
        assertEquals(5L, vm.state.value.checkedAt)
        assertTrue(installer.asked.isEmpty())
    }

    @Test
    fun looksAgainEveryDayUnlessTurnedOff() = test {
        val vm = model()
        advanceTimeBy(25 * 3_600_000L)
        assertEquals(2, page.looks)
        send(vm, UpdateIntent.LookByItself(false))
        advanceTimeBy(48 * 3_600_000L)
        assertEquals(2, page.looks)
        assertFalse(memory.byItself)
        send(vm, UpdateIntent.Check)
        assertEquals(3, page.looks)
    }

    @Test
    fun aClosedCardStaysAwayUntilTheNextVersion() = test {
        send(model(), UpdateIntent.HideCard)
        val again = model()
        assertNull(again.state.value.card)
        assertEquals(v57, again.state.value.found)
        page.newer = v57.copy(build = 58)
        send(again, UpdateIntent.Check)
        assertEquals(UpdateCard.New, again.state.value.card)
    }

    @Test
    fun downloadsAndThenWaitsForTheRestart() = test {
        val vm = model()
        send(vm, UpdateIntent.Download, UpdateIntent.Download)
        installer.progress(42)
        assertEquals(42, (vm.state.value.step as UpdateStep.Downloading).percent)
        assertEquals(listOf(57), installer.asked)
        installer.end.complete(null)
        runCurrent()
        assertEquals(UpdateCard.Ready, vm.state.value.card)
        // The daily look must not throw away what is ready.
        advanceTimeBy(25 * 3_600_000L)
        assertEquals(UpdateStep.Ready, vm.state.value.step)
        send(vm, UpdateIntent.HideCard)
        assertNull(vm.state.value.card)
        assertFalse(vm.state.value.restarting)
        send(vm, UpdateIntent.Restart)
        assertTrue(vm.state.value.restarting)
    }

    @Test
    fun stoppingClearsUpAndOffersItAgain() = test {
        val vm = model()
        send(vm, UpdateIntent.Download, UpdateIntent.Stop)
        assertEquals(UpdateCard.New, vm.state.value.card)
        assertEquals(2, installer.tidied)
        installer.progress(90)
        assertEquals(UpdateStep.Idle, vm.state.value.step)
        send(vm, UpdateIntent.Restart)
        assertFalse(vm.state.value.restarting)
    }

    @Test
    fun aProblemIsShownAndCanBeTriedAgain() = test {
        val vm = model()
        installer.obstacle = UpdateProblem.NotInApplications
        send(vm, UpdateIntent.Download)
        assertEquals(UpdateStep.Failed(UpdateProblem.NotInApplications), vm.state.value.step)
        assertTrue(installer.asked.isEmpty())
        installer.obstacle = null
        installer.end.complete(null)
        send(vm, UpdateIntent.Download)
        assertEquals(UpdateStep.Ready, vm.state.value.step)
    }

    @Test
    fun saysWhenTheUpdateWorked() = test {
        memory.swappingTo = 57
        installer = FakeInstaller(57)
        page.newer = null
        val vm = model()
        assertEquals(UpdateCard.Done, vm.state.value.card)
        assertEquals(listOf("Now 57"), vm.state.value.news)
        send(vm, UpdateIntent.OpenPage)
        assertNull(vm.state.value.card)
        assertTrue(vm.state.value.pageOpen)
        assertNull(model().state.value.card)
    }

    @Test
    fun saysWhenTheUpdateDidNotTakeItsPlace() = test {
        memory.swappingTo = 57
        val vm = model()
        assertEquals(UpdateStep.Failed(UpdateProblem.NotSwapped), vm.state.value.step)
        assertEquals(UpdateCard.Failed, vm.state.value.card)
        installer.end.complete(null)
        send(vm, UpdateIntent.Download)
        assertEquals(UpdateStep.Ready, vm.state.value.step)
    }

    @Test
    fun beingOfflineOnlyShowsWhenAskedToLook() = test {
        page.works = false
        val vm = model()
        assertEquals(UpdateStep.Idle, vm.state.value.step)
        assertNull(vm.state.value.checkedAt)
        send(vm, UpdateIntent.Check)
        assertEquals(UpdateStep.CouldNotCheck, vm.state.value.step)
        assertNull(vm.state.value.card)
    }
}
