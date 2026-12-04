package dev.fileagent.app.settings

import dev.fileagent.agent.PlannedAction
import dev.fileagent.agent.UndoBatch
import dev.fileagent.app.ReplyStyle
import dev.fileagent.app.ThemeMode
import dev.fileagent.app.UpdateInfo
import dev.fileagent.app.data.UndoHistory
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val scope = TestScope(dispatcher)

    private class FakePrefs : PreferenceStore {
        override var theme = ThemeMode.System
        override var textScale = 1f
        override var replyStyle = ReplyStyle.Short
        override var onboarded = false
        override var autoSort = false
        override var autoCheckUpdates = true
        override var dismissedUpdateBuild = 0
    }

    private class FakeUpdates : AppUpdates {
        override val installedName = "1.0.142"
        override var restartsToInstall = true
        var next: UpdateInfo? = UpdateInfo(150)
        var failCheck = false
        var accept = true
        var finished = 0

        override suspend fun check(): UpdateInfo? {
            if (failCheck) error("Can't reach Google Play right now")
            return next
        }

        override suspend fun download(info: UpdateInfo, onProgress: (Int) -> Unit): Boolean {
            onProgress(40)
            return accept
        }

        override fun finish() {
            finished++
        }
    }

    private class FakeBin : Bin {
        var files = 3
        var purgedBefore: Long? = null

        override fun count() = files to 300L

        override fun empty() {
            files = 0
        }

        override fun purgeOlderThan(maxAgeMillis: Long, nowMillis: Long) {
            purgedBefore = nowMillis - maxAgeMillis
        }
    }

    private class FakeCrash : CrashLog {
        var text: String? = "NullPointerException"

        override fun read() = text

        override fun clear() {
            text = null
        }
    }

    private val prefs = FakePrefs()
    private val updates = FakeUpdates()

    private fun restart() {
        vm = SettingsViewModel(prefs, updates, bin, crash, undo, { binNotes++ }, io = dispatcher, now = { 10L * 24 * 60 * 60 * 1000 })
        scope.advanceUntilIdle()
    }
    private val bin = FakeBin()
    private val crash = FakeCrash()
    private val binned = UndoBatch("Files", 1, listOf(PlannedAction.Move("Phone/a", "Phone/FileAgent Bin/1/a", "deleted")))
    private val moved = UndoBatch("Files", 2, listOf(PlannedAction.Move("Phone/b", "Phone/c", "moved")))
    private val undo = UndoHistory({ listOf(binned, moved) }, {})
    private var binNotes = 0
    private lateinit var vm: SettingsViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        restart()
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val state get() = vm.state.value

    private fun send(intent: SettingsIntent) {
        vm.onIntent(intent)
        scope.advanceUntilIdle()
    }

    @Test
    fun startupReadsPrefsChecksQuietlyAndPurgesOldBins() {
        assertEquals("1.0.142", state.appVersion)
        assertEquals("NullPointerException", state.crash)
        assertEquals(UpdateStep.Available(UpdateInfo(150)), state.update)
        assertEquals(UpdateInfo(150), state.updateNotice)
        assertEquals(3L * 24 * 60 * 60 * 1000, bin.purgedBefore)
    }

    @Test
    fun savedKeysDontChange() {
        // Older builds saved these strings: the enums must read them back.
        assertEquals(listOf("system", "light", "dark"), ThemeMode.entries.map { it.key })
        assertEquals(listOf("short", "detailed"), ReplyStyle.entries.map { it.key })
        assertEquals(ThemeMode.System, ThemeMode.from("unknown"))
        assertEquals(ReplyStyle.Short, ReplyStyle.from(null))
    }

    @Test
    fun preferencesAreSavedAndShown() {
        send(SettingsIntent.SetTheme(ThemeMode.Dark))
        send(SettingsIntent.SetTextScale(1.3f))
        send(SettingsIntent.SetReplyStyle(ReplyStyle.Detailed))
        send(SettingsIntent.SetAutoSort(true))
        send(SettingsIntent.FinishOnboarding)
        assertEquals(ThemeMode.Dark, prefs.theme)
        assertEquals(1.3f, prefs.textScale)
        assertEquals(ReplyStyle.Detailed, prefs.replyStyle)
        assertTrue(prefs.autoSort)
        assertTrue(prefs.onboarded)
        assertEquals(
            SettingsState(theme = ThemeMode.Dark, textScale = 1.3f, replyStyle = ReplyStyle.Detailed, onboarded = true, autoSort = true),
            state.copy(appVersion = "", update = UpdateStep.Idle, updateNotice = null, crash = null),
        )
    }

    @Test
    fun aManualCheckSaysUpToDate() {
        updates.next = null
        send(SettingsIntent.CheckUpdate())
        assertEquals(UpdateStep.UpToDate, state.update)
    }

    @Test
    fun aFailedCheckSaysWhy() {
        updates.failCheck = true
        send(SettingsIntent.CheckUpdate())
        assertEquals(UpdateStep.Failed("Can't reach Google Play right now"), state.update)
    }

    @Test
    fun noCheckOnOpenWhenTheSwitchIsOff() {
        send(SettingsIntent.SetAutoCheckUpdates(false))
        assertFalse(prefs.autoCheckUpdates)
        restart()
        assertEquals(UpdateStep.Idle, state.update)
        assertNull(state.updateNotice)
    }

    @Test
    fun laterHidesTheNoticeForThatVersionOnly() {
        send(SettingsIntent.HideUpdateNotice(later = true))
        assertNull(state.updateNotice)
        assertEquals(150, prefs.dismissedUpdateBuild)
        restart()
        assertNull(state.updateNotice)
        updates.next = UpdateInfo(151)
        restart()
        assertEquals(UpdateInfo(151), state.updateNotice)
    }

    @Test
    fun playDownloadsThenWaitsForARestart() {
        send(SettingsIntent.InstallUpdate)
        assertEquals(UpdateStep.Ready(UpdateInfo(150)), state.update)
        assertEquals(0, updates.finished)
        send(SettingsIntent.FinishUpdate)
        assertEquals(1, updates.finished)
    }

    @Test
    fun githubDownloadsThenOpensAndroidsInstaller() {
        updates.restartsToInstall = false
        restart()
        send(SettingsIntent.InstallUpdate)
        assertEquals(UpdateStep.Ready(UpdateInfo(150)), state.update)
        assertEquals(1, updates.finished)
    }

    @Test
    fun sayingNoOnPlaysSheetKeepsTheOffer() {
        updates.accept = false
        send(SettingsIntent.InstallUpdate)
        assertEquals(UpdateStep.Available(UpdateInfo(150)), state.update)
    }

    @Test
    fun anUpdateAlreadyDownloadedOnlyNeedsARestart() {
        updates.next = UpdateInfo(150, ready = true)
        restart()
        assertEquals(UpdateStep.Ready(UpdateInfo(150, ready = true)), state.update)
        send(SettingsIntent.InstallUpdate)
        assertEquals(1, updates.finished)
    }

    @Test
    fun recountingTheBinNeverShowsTheOldCount() {
        send(SettingsIntent.CountBin)
        assertEquals(3 to 300L, state.bin)
        bin.files = 8 // files were binned from the chat meanwhile
        vm.onIntent(SettingsIntent.CountBin)
        assertEquals(null, state.bin)
        scope.advanceUntilIdle()
        assertEquals(8 to 300L, state.bin)
    }

    @Test
    fun emptyingTheBinDropsItsUndoStepsAndRecounts() {
        send(SettingsIntent.CountBin)
        assertEquals(3 to 300L, state.bin)
        send(SettingsIntent.EmptyBin)
        assertEquals(listOf(moved), undo.batches.value)
        assertEquals(0 to 300L, state.bin)
        assertEquals(1, binNotes)
    }

    @Test
    fun theCrashNoteCanBeCleared() {
        send(SettingsIntent.ClearCrash)
        assertNull(state.crash)
        assertNull(crash.text)
    }
}
