package dev.fileagent.app.settings

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.fileagent.agent.BIN_FOLDER
import dev.fileagent.agent.PlannedAction
import dev.fileagent.app.AppGraph
import dev.fileagent.app.BuildConfig
import dev.fileagent.app.Updater
import dev.fileagent.app.data.UndoHistory
import dev.fileagent.app.mvi.MviViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** App preferences, in-app updates, the bin and the crash note. */
class SettingsViewModel(
    private val prefs: PreferenceStore,
    private val updates: AppUpdates,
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
        textScale = prefs.textScale,
        replyStyle = prefs.replyStyle,
        onboarded = prefs.onboarded,
        autoSort = prefs.autoSort,
        appVersion = updates.installedName,
        crash = crashLog.read(),
    ),
) {
    init {
        // Pin the answer, so leaving the first-run guide half way shows it again next time.
        if (!prefs.onboarded) prefs.onboarded = false
        if (updates.selfUpdate) checkUpdate(quiet = true) // Play updates the Play version itself
        // The bin keeps deleted files for 7 days, then clears itself.
        viewModelScope.launch(io) { bin.purgeOlderThan(BIN_DAYS * 24 * 60 * 60 * 1000, now()) }
    }

    override fun onIntent(intent: SettingsIntent) {
        when (intent) {
            is SettingsIntent.SetTheme -> {
                prefs.theme = intent.theme
                setState { copy(theme = intent.theme) }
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
            is SettingsIntent.SetAutoSort -> {
                prefs.autoSort = intent.on
                setState { copy(autoSort = intent.on) }
            }
            is SettingsIntent.CheckUpdate -> checkUpdate(intent.quiet)
            SettingsIntent.InstallUpdate -> installUpdate()
            SettingsIntent.CountBin -> countBin()
            SettingsIntent.EmptyBin -> emptyBin()
            SettingsIntent.ClearCrash -> {
                crashLog.clear()
                setState { copy(crash = null) }
            }
        }
    }

    private fun checkUpdate(quiet: Boolean) {
        if (current.updateBusy) return
        setState { copy(updateBusy = true, updateStatus = if (quiet) null else "Checking") }
        viewModelScope.launch {
            val r = runCatching { updates.check() }
            setState {
                copy(
                    updateBusy = false,
                    update = r.getOrNull() ?: update.takeIf { r.isFailure },
                    updateStatus = when {
                        quiet -> null
                        r.isFailure -> r.exceptionOrNull()?.message ?: "Can't check right now"
                        r.getOrNull() == null -> "Up to date"
                        else -> null
                    },
                )
            }
        }
    }

    private fun installUpdate() {
        val info = current.update ?: return
        if (current.updateBusy) return
        setState { copy(updateBusy = true, updateStatus = "Downloading 0%") }
        viewModelScope.launch {
            val r = runCatching {
                val apk = updates.download(info) { pct -> setState { copy(updateStatus = "Downloading $pct%") } }
                updates.install(apk)
            }
            setState {
                copy(
                    updateBusy = false,
                    updateStatus =
                    r.exceptionOrNull()?.let { e -> e.message ?: "Update failed" } ?: "Tap Install when Android asks",
                )
            }
        }
    }

    private fun countBin() {
        viewModelScope.launch {
            val info = withContext(io) { bin.count() }
            setState { copy(bin = info) }
        }
    }

    private fun emptyBin() {
        viewModelScope.launch {
            withContext(io) { bin.empty() }
            undo.set(undo.batches.value.filterNot { batch -> batch.done.any { it is PlannedAction.Move && "$BIN_FOLDER/" in it.to } })
            onBinEmptied()
            countBin()
        }
    }

    companion object {
        private const val BIN_DAYS = 7L

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]!!
                val graph = AppGraph.get(app)
                SettingsViewModel(
                    GraphPreferences(graph, app),
                    UpdaterUpdates(Updater(app), selfUpdate = BuildConfig.SELF_UPDATE),
                    PlacesBin(graph),
                    FileCrashLog(File(app.filesDir, "last-crash.txt")),
                    graph.undoHistory,
                    onBinEmptied = { if (graph.runner.state.value.chatId != null) graph.runner.addNote("Bin emptied") },
                )
            }
        }
    }
}
