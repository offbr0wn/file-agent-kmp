package dev.fileagent.app.review

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.fileagent.app.AppGraph
import dev.fileagent.app.StoreReview
import dev.fileagent.app.data.UndoHistory
import dev.fileagent.app.mvi.MviViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.seconds

/**
 * Picks the moment for Google's rating card: a little after a tidy that went well, once someone has
 * had a few of them. Google's rules: no question of our own first, and no button that opens the card.
 */
class ReviewViewModel(
    private val prefs: ReviewPrefs,
    private val card: ReviewCard,
    private val tidies: GoodTidies,
    private val undoHistory: UndoHistory,
    private val now: () -> Long = System::currentTimeMillis,
) : MviViewModel<ReviewState, ReviewIntent, ReviewEffect>(ReviewState(onPlay = card.onPlay)) {
    private var waiting: Job? = null

    init {
        if (card.onPlay) {
            viewModelScope.launch { tidies.done.collect(::tidied) }
            viewModelScope.launch { forgetUndone() }
        }
    }

    override fun onIntent(intent: ReviewIntent) {
        when (intent) {
            is ReviewIntent.SetCalm -> setState { copy(calm = intent.calm) }
            ReviewIntent.OpenStorePage -> {
                // They may well rate it there, so the card doesn't ask again soon after.
                prefs.askedAt = now()
                sendEffect(ReviewEffect.OpenStorePage)
            }
        }
    }

    private fun tidied(appliedAt: Long) {
        prefs.goodTidies = (prefs.goodTidies + appliedAt).takeLast(TIDIES)
        waiting?.cancel()
        if (!due()) return
        waiting = viewModelScope.launch {
            delay(PAUSE) // the result and its Undo are seen first
            // Undone, or already busy with something else: the next good tidy gets another go.
            if (current.calm && appliedAt in prefs.goodTidies && due()) ask()
        }
    }

    private fun due(): Boolean {
        val at = now()
        return prefs.goodTidies.size >= TIDIES &&
            at - prefs.installedAt >= SETTLE_IN.inWholeMilliseconds &&
            at - prefs.askedAt >= BETWEEN.inWholeMilliseconds
    }

    private suspend fun ask() {
        val before = prefs.askedAt
        // Saved first, so closing the app under the card can't make it ask twice.
        prefs.askedAt = now()
        val asked = try {
            card.show()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false // no Google Play, or it can't be reached: nothing to tell the person
        }
        if (!asked) prefs.askedAt = before
    }

    /** A change that leaves the undo history was undone, from the chat, Files or by asking the AI. */
    private suspend fun forgetUndone() {
        var before = emptySet<Long>()
        undoHistory.batches.collect { batches ->
            val kept = batches.map { it.appliedAtMillis }.toSet()
            val undone = before - kept
            before = kept
            if (prefs.goodTidies.any { it in undone }) prefs.goodTidies = prefs.goodTidies.filterNot { it in undone }
        }
    }

    companion object {
        /** Good tidies before the first ask. */
        const val TIDIES = 3

        /** Time with the app before the first ask. */
        val SETTLE_IN = 3.days

        /** About four months between asks. */
        val BETWEEN = 120.days

        val PAUSE = 2.seconds

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]!!
                val graph = AppGraph.get(app)
                ReviewViewModel(GraphReviewPrefs(graph, app), StoreReviewCard(StoreReview(app)), graph.goodTidies, graph.undoHistory)
            }
        }
    }
}
