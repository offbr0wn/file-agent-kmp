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
import java.io.File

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
    }

    private class FakeUpdates : AppUpdates {
        override val installedName = "1.0.142"
        override val selfUpdate = true
        var next: UpdateInfo? = UpdateInfo(150, "Faster", "https://x/app.apk", 10)
        var installed: File? = null

        override suspend fun check() = next

        override suspend fun download(info: UpdateInfo, onProgress: (Int) -> Unit): File {
            onProgress(40)
            return File("/cache/app.apk")
        }

        override fun install(apk: File) {
            installed = apk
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
        vm = SettingsViewModel(prefs, updates, bin, crash, undo, { binNotes++ }, io = dispatcher, now = { 10L * 24 * 60 * 60 * 1000 })
        scope.advanceUntilIdle()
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
        assertEquals(150, state.update?.build)
        assertNull(state.updateStatus)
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
            state.copy(appVersion = "", update = null, crash = null),
        )
    }

    @Test
    fun aManualCheckSaysUpToDate() {
        updates.next = null
        send(SettingsIntent.CheckUpdate())
        assertEquals("Up to date", state.updateStatus)
        assertNull(state.update)
        assertFalse(state.updateBusy)
    }

    @Test
    fun installingDownloadsThenAsksAndroid() {
        send(SettingsIntent.InstallUpdate)
        assertEquals(File("/cache/app.apk"), updates.installed)
        assertEquals("Tap Install when Android asks", state.updateStatus)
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
