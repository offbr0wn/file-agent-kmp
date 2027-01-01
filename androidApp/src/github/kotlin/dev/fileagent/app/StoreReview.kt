package dev.fileagent.app

import android.content.Context

/** GitHub version: not installed from Google Play, so there is nothing to rate there. */
class StoreReview(@Suppress("UNUSED_PARAMETER") context: Context) {
    val onPlay = false

    suspend fun show(): Boolean = false
}
