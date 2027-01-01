package dev.fileagent.app.settings

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.fileagent.agent.BIN_FOLDER
import dev.fileagent.agent.PlannedAction
import dev.fileagent.app.AppGraph
import dev.fileagent.app.bin.Bin
import dev.fileagent.app.bin.PlacesBin
import dev.fileagent.app.data.UndoHistory
import dev.fileagent.app.mvi.MviViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** App preferences, the bin and the crash note. */
class SettingsViewModel(
    private val prefs: PreferenceStore,
    private val bin: Bin,
    private val crashLog: CrashLog,
    private val undo: UndoHistory,
    /** The bin was emptied: tell the open chat. */
    private val onBinEmptied: () -> Unit,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val now: () -> Long = System::currentTimeMillis,
) : MviViewModel<SettingsState, SettingsIntent, SettingsEffect>(
    SettingsState(
        theme = prefs.theme,
        font = prefs.font,
        style = prefs.style,
        glassEasyRead = prefs.glassEasyRead,
        textScale = prefs.textScale,
        replyStyle = prefs.replyStyle,
        onboarded = prefs.onboarded,
        crash = crashLog.read(),
    ),
) {
    init {
        // Pin the answer, so leaving the first-run guide half way shows it again next time.
        if (!prefs.onboarded) prefs.onboarded = false
        // The bin keeps deleted files for 7 days, then clears itself.
        // Undo can't bring those files back any more, so their steps leave the undo history too.
        viewModelScope.launch(io) {
            val purged = bin.purgeOlderThan(BIN_DAYS * 24 * 60 * 60 * 1000, now())
            if (purged.isNotEmpty()) forgetBinned { to -> purged.any { to.startsWith("$it/") } }
        }
    }

    override fun onIntent(intent: SettingsIntent) {
        when (intent) {
            is SettingsIntent.SetTheme -> {
                prefs.theme = intent.theme
                setState { copy(theme = intent.theme) }
            }
            is SettingsIntent.SetFont -> {
                prefs.font = intent.font
                setState { copy(font = intent.font) }
            }
            is SettingsIntent.SetStyle -> {
                prefs.style = intent.style
                setState { copy(style = intent.style) }
            }
            is SettingsIntent.SetGlassEasyRead -> {
                prefs.glassEasyRead = intent.on
                setState { copy(glassEasyRead = intent.on) }
            }
            is SettingsIntent.SetTextScale -> {
                prefs.textScale = intent.scale
                setState { copy(textScale = intent.scale) }
            }
            is SettingsIntent.SetReplyStyle -> {
                prefs.replyStyle = intent.style
                setState { copy(replyStyle = intent.style) }
            }
            SettingsIntent.FinishOnboarding -> {
                prefs.onboarded = true
                setState { copy(onboarded = true) }
            }
            SettingsIntent.CountBin -> countBin()
            SettingsIntent.EmptyBin -> emptyBin()
            SettingsIntent.ClearCrash -> {
                crashLog.clear()
                setState { copy(crash = null) }
            }
        }
    }

    private fun countBin() {
        // Drop the last count first, so an old "Empty" is never shown while the bin is re-read.
        setState { copy(bin = null) }
        viewModelScope.launch {
            val info = withContext(io) { bin.count() }
            setState { copy(bin = info) }
        }
    }

    private fun emptyBin() {
        viewModelScope.launch {
            val emptied = withContext(io) { bin.empty() }
            // Only the bins that were cleared: a NAS that was off still holds its files, so Undo can bring them back.
            forgetBinned { to -> emptied.any { to.startsWith("$it/$BIN_FOLDER/") } }
            onBinEmptied()
            countBin()
        }
    }

    /**
     * Drops the undo steps that put files in the bin at a place [gone] says no longer holds them.
     * Only those steps go: a plan that also moved or renamed files ("3 in bin, 10 moved") keeps
     * the rest, so its Undo still puts them back.
     */
    private fun forgetBinned(gone: (String) -> Boolean) {
        fun binned(a: PlannedAction) = a is PlannedAction.Move && "$BIN_FOLDER/" in a.to && gone(a.to)
        undo.set(
            undo.batches.value.mapNotNull { batch ->
                if (batch.done.none(::binned)) return@mapNotNull batch
                batch.copy(done = batch.done.filterNot(::binned)).takeIf { b -> b.done.any { it !is PlannedAction.Mkdir } }
            },
        )
    }

    companion object {
        private const val BIN_DAYS = 7L

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]!!
                val graph = AppGraph.get(app)
                SettingsViewModel(
                    GraphPreferences(graph, app),
                    PlacesBin.forGraph(graph),
                    FileCrashLog(File(app.filesDir, "last-crash.txt")),
                    graph.undoHistory,
                    onBinEmptied = { if (graph.runner.state.value.chatId != null) graph.runner.addNote("Bin emptied") },
                )
            }
        }
    }
}
