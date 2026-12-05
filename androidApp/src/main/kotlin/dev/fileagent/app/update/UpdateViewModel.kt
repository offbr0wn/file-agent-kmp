package dev.fileagent.app.update

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.fileagent.app.AppGraph
import dev.fileagent.app.Updater
import dev.fileagent.app.mvi.MviViewModel
import kotlinx.coroutines.launch

/** Checks for, downloads and installs newer builds of the app. */
class UpdateViewModel(
    private val prefs: UpdatePrefs,
    private val updates: AppUpdates,
) : MviViewModel<UpdateState, UpdateIntent, UpdateEffect>(
    UpdateState(
        appVersion = updates.installedName,
        autoCheck = prefs.autoCheck,
        restartsToInstall = updates.restartsToInstall,
    ),
) {
    init {
        if (prefs.autoCheck) check(quiet = true)
    }

    override fun onIntent(intent: UpdateIntent) {
        when (intent) {
            is UpdateIntent.Check -> check(intent.quiet)
            UpdateIntent.Install -> install()
            UpdateIntent.Finish -> finish()
            is UpdateIntent.SetAutoCheck -> {
                prefs.autoCheck = intent.on
                setState { copy(autoCheck = intent.on) }
            }
            is UpdateIntent.HideNotice -> {
                val shown = current.notice
                if (intent.later && shown != null) prefs.dismissedBuild = shown.build
                setState { copy(notice = null) }
            }
        }
    }

    private val busy get() = current.step.let { it is UpdateStep.Checking || it is UpdateStep.Downloading }

    private fun check(quiet: Boolean) {
        if (busy) return
        if (!quiet) setState { copy(step = UpdateStep.Checking) }
        viewModelScope.launch {
            val r = runCatching { updates.check() }
            val info = r.getOrNull()
            setState {
                copy(
                    step = when {
                        info?.ready == true -> UpdateStep.Ready(info)
                        info != null -> UpdateStep.Available(info)
                        quiet -> step
                        r.isFailure -> UpdateStep.Failed(r.exceptionOrNull()?.message, whileChecking = true)
                        else -> UpdateStep.UpToDate
                    },
                    notice = info.takeIf { quiet && it != null && it.build != prefs.dismissedBuild } ?: notice,
                )
            }
        }
    }

    private fun install() {
        val info = when (val step = current.step) {
            is UpdateStep.Available -> step.info
            is UpdateStep.Ready -> return finish()
            else -> current.notice ?: return
        }
        if (info.ready) return finish()
        if (busy) return
        setState { copy(step = UpdateStep.Downloading(info, 0), notice = null) }
        viewModelScope.launch {
            val r = runCatching {
                updates.download(info) { pct -> setState { copy(step = UpdateStep.Downloading(info, pct)) } }
            }
            setState {
                copy(
                    step = when {
                        r.isFailure -> UpdateStep.Failed(r.exceptionOrNull()?.message)
                        r.getOrNull() == true -> UpdateStep.Ready(info)
                        else -> UpdateStep.Available(info) // said no on Play's sheet
                    },
                )
            }
            // The GitHub version goes straight on to Android's install screen.
            if (r.getOrNull() == true && !updates.restartsToInstall) finish()
        }
    }

    private fun finish() {
        val r = runCatching { updates.finish() }
        r.exceptionOrNull()?.let { e -> setState { copy(step = UpdateStep.Failed(e.message)) } }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]!!
                UpdateViewModel(GraphUpdatePrefs(AppGraph.get(app)), UpdaterUpdates(Updater(app)))
            }
        }
    }
}
