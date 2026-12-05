package dev.fileagent.app.update

import dev.fileagent.app.UpdateInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class UpdateViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val scope = TestScope(dispatcher)

    private class FakePrefs : UpdatePrefs {
        override var autoCheck = true
        override var dismissedBuild = 0
    }

    private class FakeUpdates : AppUpdates {
        override val installedName = "1.0.142"
        override var restartsToInstall = true
        var next: UpdateInfo? = UpdateInfo(150)
        var failCheck: String? = null
        var failDownload = false
        var accept = true
        var finished = 0

        override suspend fun check(): UpdateInfo? {
            failCheck?.let { error(it) }
            return next
        }

        override suspend fun download(info: UpdateInfo, onProgress: (Int) -> Unit): Boolean {
            onProgress(40)
            if (failDownload) throw IllegalStateException()
            return accept
        }

        override fun finish() {
            finished++
        }
    }

    private val prefs = FakePrefs()
    private val updates = FakeUpdates()
    private lateinit var vm: UpdateViewModel

    private fun restart() {
        vm = UpdateViewModel(prefs, updates)
        scope.advanceUntilIdle()
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        restart()
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val state get() = vm.state.value

    private fun send(intent: UpdateIntent) {
        vm.onIntent(intent)
        scope.advanceUntilIdle()
    }

    @Test
    fun startupChecksQuietly() {
        assertEquals("1.0.142", state.appVersion)
        assertEquals(UpdateStep.Available(UpdateInfo(150)), state.step)
        assertEquals(UpdateInfo(150), state.notice)
    }

    @Test
    fun aManualCheckSaysUpToDate() {
        updates.next = null
        send(UpdateIntent.Check())
        assertEquals(UpdateStep.UpToDate, state.step)
    }

    @Test
    fun aFailedCheckSaysWhy() {
        updates.failCheck = "Can't reach Google Play right now"
        send(UpdateIntent.Check())
        assertEquals(UpdateStep.Failed("Can't reach Google Play right now", whileChecking = true), state.step)
    }

    @Test
    fun aFailedDownloadWithoutAReasonLetsTheScreenSayIt() {
        updates.failDownload = true
        send(UpdateIntent.Install)
        assertEquals(UpdateStep.Failed(null), state.step)
    }

    @Test
    fun noCheckOnOpenWhenTheSwitchIsOff() {
        send(UpdateIntent.SetAutoCheck(false))
        assertFalse(prefs.autoCheck)
        restart()
        assertEquals(UpdateStep.Idle, state.step)
        assertNull(state.notice)
    }

    @Test
    fun laterHidesTheNoticeForThatVersionOnly() {
        send(UpdateIntent.HideNotice(later = true))
        assertNull(state.notice)
        assertEquals(150, prefs.dismissedBuild)
        restart()
        assertNull(state.notice)
        updates.next = UpdateInfo(151)
        restart()
        assertEquals(UpdateInfo(151), state.notice)
    }

    @Test
    fun playDownloadsThenWaitsForARestart() {
        send(UpdateIntent.Install)
        assertEquals(UpdateStep.Ready(UpdateInfo(150)), state.step)
        assertEquals(0, updates.finished)
        send(UpdateIntent.Finish)
        assertEquals(1, updates.finished)
    }

    @Test
    fun githubDownloadsThenOpensAndroidsInstaller() {
        updates.restartsToInstall = false
        restart()
        send(UpdateIntent.Install)
        assertEquals(UpdateStep.Ready(UpdateInfo(150)), state.step)
        assertEquals(1, updates.finished)
    }

    @Test
    fun sayingNoOnPlaysSheetKeepsTheOffer() {
        updates.accept = false
        send(UpdateIntent.Install)
        assertEquals(UpdateStep.Available(UpdateInfo(150)), state.step)
    }

    @Test
    fun anUpdateAlreadyDownloadedOnlyNeedsARestart() {
        updates.next = UpdateInfo(150, ready = true)
        restart()
        assertEquals(UpdateStep.Ready(UpdateInfo(150, ready = true)), state.step)
        send(UpdateIntent.Install)
        assertEquals(1, updates.finished)
    }
}
