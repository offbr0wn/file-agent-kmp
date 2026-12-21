package dev.fileagent.app.settings

import dev.fileagent.agent.PlannedAction
import dev.fileagent.agent.UndoBatch
import dev.fileagent.app.AppFont
import dev.fileagent.app.AppStyle
import dev.fileagent.app.ReplyStyle
import dev.fileagent.app.ThemeMode
import dev.fileagent.app.bin.Bin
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
        override var font = AppFont.Original
        override var style = AppStyle.Classic
        override var glassEasyRead = false
        override var textScale = 1f
        override var replyStyle = ReplyStyle.Short
        override var onboarded = false
    }

    private class FakeBin : Bin {
        var files = 3
        var purgedBefore: Long? = null

        override fun count() = files to 300L

        /** Places whose bin empties; a NAS that is off is left out. */
        var emptied = listOf("Phone")

        override fun empty(): List<String> {
            files = 0
            return emptied
        }

        /** Batch folders the purge removes. */
        var purges = emptyList<String>()

        override fun purgeOlderThan(maxAgeMillis: Long, nowMillis: Long): List<String> {
            purgedBefore = nowMillis - maxAgeMillis
            return purges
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

    private fun restart() {
        vm = SettingsViewModel(prefs, bin, crash, undo, { binNotes++ }, io = dispatcher, now = { 10L * 24 * 60 * 60 * 1000 })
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
    fun startupReadsPrefsAndPurgesOldBins() {
        assertEquals("NullPointerException", state.crash)
        assertEquals(3L * 24 * 60 * 60 * 1000, bin.purgedBefore)
    }

    @Test
    fun theBinClearingItselfDropsTheUndoStepsForWhatItRemoved() {
        // A delete from 8 days ago, a change that binned one file then and moved another, and a
        // delete from today: the purge removes the old batch only.
        val old = UndoBatch(
            "tidy downloads",
            1,
            listOf(
                PlannedAction.Move("Phone/x.apk", "Phone/FileAgent Bin/1/x.apk", "deleted"),
                PlannedAction.Move("Phone/y.jpg", "Phone/Pictures/y.jpg", "moved"),
            ),
        )
        val today = UndoBatch("Files", 9, listOf(PlannedAction.Move("Phone/z", "Phone/FileAgent Bin/9/z", "deleted")))
        undo.set(listOf(binned, old, moved, today))
        bin.purges = listOf("Phone/FileAgent Bin/1")
        restart()
        // Undo can't put the purged files back, so it doesn't try; the rest still undo.
        assertEquals(listOf(old.copy(done = listOf(old.done[1])), moved, today), undo.batches.value)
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
    fun fontStartsOriginalAndIsSaved() {
        assertEquals(AppFont.Original, state.font)
        assertEquals(AppFont.Original, AppFont.from(null))
        assertEquals(AppFont.Original, AppFont.from("unknown"))
        send(SettingsIntent.SetFont(AppFont.Nunito))
        assertEquals(AppFont.Nunito, state.font)
        assertEquals(AppFont.Nunito, prefs.font)
        restart()
        assertEquals(AppFont.Nunito, state.font)
        assertEquals(AppFont.Nunito, AppFont.from(AppFont.Nunito.key))
    }

    @Test
    fun glassStyleIsSavedAndShown() {
        assertEquals(AppStyle.Classic, state.style)
        assertEquals(AppStyle.Classic, AppStyle.from(null))
        assertEquals(AppStyle.Classic, AppStyle.from("unknown"))
        send(SettingsIntent.SetStyle(AppStyle.Glass))
        send(SettingsIntent.SetGlassEasyRead(true))
        assertEquals(AppStyle.Glass, prefs.style)
        assertTrue(prefs.glassEasyRead)
        restart()
        assertEquals(AppStyle.Glass, state.style)
        assertTrue(state.glassEasyRead)
    }

    @Test
    fun preferencesAreSavedAndShown() {
        send(SettingsIntent.SetTheme(ThemeMode.Dark))
        send(SettingsIntent.SetTextScale(1.3f))
        send(SettingsIntent.SetReplyStyle(ReplyStyle.Detailed))
        send(SettingsIntent.FinishOnboarding)
        assertEquals(ThemeMode.Dark, prefs.theme)
        assertEquals(1.3f, prefs.textScale)
        assertEquals(ReplyStyle.Detailed, prefs.replyStyle)
        assertTrue(prefs.onboarded)
        assertEquals(
            SettingsState(theme = ThemeMode.Dark, textScale = 1.3f, replyStyle = ReplyStyle.Detailed, onboarded = true),
            state.copy(crash = null),
        )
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
    fun emptyingTheBinKeepsTheOtherStepsOfAMixedChange() {
        // A chat plan that binned 1 file and moved another: after Empty bin, Undo still moves it back.
        val mixed = UndoBatch(
            "tidy downloads",
            3,
            listOf(
                PlannedAction.Mkdir("Phone/Pictures", "made"),
                PlannedAction.Move("Phone/x.apk", "Phone/FileAgent Bin/3/x.apk", "deleted"),
                PlannedAction.Move("Phone/y.jpg", "Phone/Pictures/y.jpg", "moved"),
            ),
            createdDirs = listOf("Phone/Pictures"),
        )
        undo.add(mixed)
        send(SettingsIntent.EmptyBin)
        assertEquals(
            listOf(moved, mixed.copy(done = listOf(mixed.done[0], mixed.done[2]))),
            undo.batches.value,
        )
    }

    /**
     * Empty bin with the NAS off cleared only the phone's bin, but dropped the NAS's undo steps
     * too, so files still sitting in the NAS bin could no longer be put back with Undo.
     */
    @Test
    fun emptyingTheBinKeepsUndoForABinThatWasNotReached() {
        val nas = UndoBatch("Files", 4, listOf(PlannedAction.Move("NAS/p.jpg", "NAS/FileAgent Bin/4/p.jpg", "deleted")))
        undo.add(nas)
        bin.emptied = listOf("Phone")
        send(SettingsIntent.EmptyBin)
        assertEquals(listOf(moved, nas), undo.batches.value)
    }

    @Test
    fun theCrashNoteCanBeCleared() {
        send(SettingsIntent.ClearCrash)
        assertNull(state.crash)
        assertNull(crash.text)
    }
}
