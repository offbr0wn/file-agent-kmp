package dev.fileagent.desktop.update

import androidx.lifecycle.viewModelScope
import dev.fileagent.app.mvi.MviViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Updating the app from inside: looking, downloading, and saying when it is ready to restart. */
class UpdateViewModel(
    private val releases: ReleaseSource,
    private val installer: Installer,
    private val memory: UpdateMemory,
    private val io: CoroutineDispatcher,
    private val now: () -> Long = System::currentTimeMillis,
) : MviViewModel<UpdateState, UpdateIntent, Nothing>(
    UpdateState(supported = installer.build != null, build = installer.build ?: 0, byItself = memory.byItself),
) {
    private var getting: Job? = null

    init {
        if (current.supported) {
            welcomeBack()
            viewModelScope.launch {
                withContext(io) { installer.tidy() }
                while (true) {
                    if (current.byItself) look(quiet = true)
                    delay(DAY)
                }
            }
        }
    }

    override fun onIntent(intent: UpdateIntent) {
        when (intent) {
            UpdateIntent.Check -> viewModelScope.launch { look(quiet = false) }
            UpdateIntent.Download -> download()
            UpdateIntent.Stop -> stop()
            UpdateIntent.Restart -> if (current.step == UpdateStep.Ready) setState { copy(restarting = true, hidden = false) }
            UpdateIntent.HideCard -> hide()
            is UpdateIntent.LookByItself -> {
                memory.byItself = intent.on
                setState { copy(byItself = intent.on) }
                if (intent.on) viewModelScope.launch { look(quiet = true) }
            }
            UpdateIntent.OpenPage -> setState { copy(pageOpen = true, justUpdated = false) }
            UpdateIntent.ClosePage -> setState { copy(pageOpen = false) }
        }
    }

    /** Did the update asked for before the app closed work? */
    private fun welcomeBack() {
        val wanted = memory.swappingTo ?: return
        memory.swappingTo = null
        setState {
            if (build >= wanted) copy(justUpdated = true) else copy(step = UpdateStep.Failed(UpdateProblem.NotSwapped))
        }
    }

    private suspend fun look(quiet: Boolean) {
        val before = current.step
        if (before is UpdateStep.Checking || before is UpdateStep.Downloading || before is UpdateStep.Ready) return
        if (!quiet) setState { copy(step = UpdateStep.Checking) }
        val answer = try {
            withContext(io) { releases.look(current.build) }
        } catch (stopped: CancellationException) {
            throw stopped
        } catch (_: Exception) {
            null
        }
        setState {
            // Someone pressed Update while this was still looking.
            val calm = step is UpdateStep.Idle || step is UpdateStep.Checking || step == before
            when {
                !calm -> this
                answer == null -> if (quiet) this else copy(step = UpdateStep.CouldNotCheck)
                else -> copy(
                    // What went wrong last time stays on screen until the person closes it or tries again.
                    step = if (quiet && step is UpdateStep.Failed) step else UpdateStep.Idle,
                    found = answer.newer,
                    news = answer.news,
                    checkedAt = now(),
                    hidden = !justUpdated && step !is UpdateStep.Failed && answer.newer?.build == memory.closed,
                )
            }
        }
    }

    private fun download() {
        val version = current.found
        if (current.step is UpdateStep.Downloading || current.step == UpdateStep.Ready) return
        if (version == null) {
            // The swap failed last time, and the page hasn't answered yet since.
            viewModelScope.launch { look(quiet = false) }
            return
        }
        setState { copy(step = UpdateStep.Downloading(0, version.bytes), hidden = false, justUpdated = false) }
        val last = getting
        getting = viewModelScope.launch {
            last?.cancelAndJoin()
            val problem = withContext(io) {
                installer.obstacle() ?: installer.prepare(version) { done ->
                    setState { if (step is UpdateStep.Downloading) copy(step = UpdateStep.Downloading(done, version.bytes)) else this }
                }
            }
            setState { copy(step = if (problem == null) UpdateStep.Ready else UpdateStep.Failed(problem), hidden = false) }
        }
    }

    private fun stop() {
        if (current.step !is UpdateStep.Downloading) return
        val job = getting
        job?.cancel()
        setState { copy(step = UpdateStep.Idle) }
        viewModelScope.launch {
            job?.join()
            // Unless it was asked for again right away.
            if (getting === job) withContext(io) { installer.tidy() }
        }
    }

    private fun hide() {
        when (current.card) {
            UpdateCard.New -> {
                memory.closed = current.found?.build
                setState { copy(hidden = true) }
            }
            // The next version, if there is one already, may show its own card.
            UpdateCard.Done -> setState { copy(justUpdated = false) }
            UpdateCard.Failed -> setState { copy(step = UpdateStep.Idle, hidden = true) }
            UpdateCard.Ready -> setState { copy(hidden = true) }
            UpdateCard.Downloading, null -> Unit
        }
    }

    private companion object {
        const val DAY = 24 * 60 * 60 * 1000L
    }
}
