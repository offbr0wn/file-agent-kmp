package dev.fileagent.app.settings

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.fileagent.agent.BIN_FOLDER
import dev.fileagent.agent.PlannedAction
import dev.fileagent.app.AppGraph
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
        autoCheckUpdates = prefs.autoCheckUpdates,
        restartsToInstall = updates.restartsToInstall,
        crash = crashLog.read(),
    ),
) {
    init {
        // Pin the answer, so leaving the first-run guide half way shows it again next time.
        if (!prefs.onboarded) prefs.onboarded = false
        if (prefs.autoCheckUpdates) checkUpdate(quiet = true)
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
            SettingsIntent.FinishUpdate -> finishUpdate()
            is SettingsIntent.SetAutoCheckUpdates -> {
                prefs.autoCheckUpdates = intent.on
                setState { copy(autoCheckUpdates = intent.on) }
            }
            is SettingsIntent.HideUpdateNotice -> {
                val shown = current.updateNotice
                if (intent.later && shown != null) prefs.dismissedUpdateBuild = shown.build
                setState { copy(updateNotice = null) }
            }
            SettingsIntent.CountBin -> countBin()
            SettingsIntent.EmptyBin -> emptyBin()
            SettingsIntent.ClearCrash -> {
                crashLog.clear()
                setState { copy(crash = null) }
            }
        }
    }

    private val updateBusy get() = current.update.let { it is UpdateStep.Checking || it is UpdateStep.Downloading }

    private fun checkUpdate(quiet: Boolean) {
        if (updateBusy) return
        if (!quiet) setState { copy(update = UpdateStep.Checking) }
        viewModelScope.launch {
            val r = runCatching { updates.check() }
            val info = r.getOrNull()
            setState {
                copy(
                    update = when {
                        info?.ready == true -> UpdateStep.Ready(info)
                        info != null -> UpdateStep.Available(info)
                        quiet -> update
                        r.isFailure -> UpdateStep.Failed(r.exceptionOrNull()?.message ?: "Can't check right now")
                        else -> UpdateStep.UpToDate
                    },
                    updateNotice = info.takeIf { quiet && it != null && it.build != prefs.dismissedUpdateBuild } ?: updateNotice,
                )
            }
        }
    }

    private fun installUpdate() {
        val info = when (val step = current.update) {
            is UpdateStep.Available -> step.info
            is UpdateStep.Ready -> return finishUpdate()
            else -> current.updateNotice ?: return
        }
        if (info.ready) return finishUpdate()
        if (updateBusy) return
        setState { copy(update = UpdateStep.Downloading(info, 0), updateNotice = null) }
        viewModelScope.launch {
            val r = runCatching {
                updates.download(info) { pct -> setState { copy(update = UpdateStep.Downloading(info, pct)) } }
            }
            setState {
                copy(
                    update = when {
                        r.isFailure -> UpdateStep.Failed(r.exceptionOrNull()?.message ?: "Update failed")
                        r.getOrNull() == true -> UpdateStep.Ready(info)
                        else -> UpdateStep.Available(info) // said no on Play's sheet
                    },
                )
            }
            // The GitHub version goes straight on to Android's install screen.
            if (r.getOrNull() == true && !updates.restartsToInstall) finishUpdate()
        }
    }

    private fun finishUpdate() {
        val r = runCatching { updates.finish() }
        r.exceptionOrNull()?.let { e -> setState { copy(update = UpdateStep.Failed(e.message ?: "Update failed")) } }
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
                    UpdaterUpdates(Updater(app)),
                    PlacesBin(graph),
                    FileCrashLog(File(app.filesDir, "last-crash.txt")),
                    graph.undoHistory,
                    onBinEmptied = { if (graph.runner.state.value.chatId != null) graph.runner.addNote("Bin emptied") },
                )
            }
        }
    }
}
