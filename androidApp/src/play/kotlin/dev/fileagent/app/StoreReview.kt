package dev.fileagent.app

import android.content.Context
import com.google.android.play.core.ktx.launchReview
import com.google.android.play.core.ktx.requestReview
import com.google.android.play.core.review.ReviewManagerFactory

/** Play version: Google Play's own rating card, shown over the app as it is. */
class StoreReview(private val context: Context) {
    val onPlay = true

    suspend fun show(): Boolean {
        val manager = ReviewManagerFactory.create(context)
        val info = manager.requestReview()
        val activity = CurrentActivity.get() ?: return false
        manager.launchReview(activity, info)
        return true
    }
}
