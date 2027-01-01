package dev.fileagent.app.review

import android.content.Context
import dev.fileagent.app.AppGraph
import dev.fileagent.app.StoreReview
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/** Plans that were carried out with nothing going wrong. The chat reports them, the rating card waits for them. */
class GoodTidies {
    private val _done = MutableSharedFlow<Long>(extraBufferCapacity = 8)

    /** When each one was applied, the same time its undo is kept under. */
    val done: SharedFlow<Long> = _done.asSharedFlow()

    fun report(appliedAtMillis: Long) {
        _done.tryEmit(appliedAtMillis)
    }
}

/** What is remembered about asking for a rating, saved on the phone. */
interface ReviewPrefs {
    /** When the last few good tidies were applied. One that is undone is taken out again. */
    var goodTidies: List<Long>

    /** When the person was last asked, or opened the store page themselves. 0 = never. */
    var askedAt: Long

    /** When the app was first installed. */
    val installedAt: Long
}

class GraphReviewPrefs(private val graph: AppGraph, private val context: Context) : ReviewPrefs {
    override var goodTidies by graph::goodTidyTimes
    override var askedAt by graph::reviewAskedAt
    override val installedAt: Long
        get() = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).firstInstallTime }
            .getOrDefault(System.currentTimeMillis())
}

/** Google's own rating card. Google decides whether it really shows, and never says. */
interface ReviewCard {
    val onPlay: Boolean

    /** Asks Google to show the card and waits until it's gone. False, or an error, when it couldn't be asked. */
    suspend fun show(): Boolean
}

class StoreReviewCard(private val review: StoreReview) : ReviewCard {
    override val onPlay get() = review.onPlay

    override suspend fun show() = review.show()
}
