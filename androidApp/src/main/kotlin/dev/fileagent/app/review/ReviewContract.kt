package dev.fileagent.app.review

/** Asking for a Google Play rating: the card after a good tidy, and the row in Settings. */
data class ReviewState(
    /** This version of the app comes from Google Play, so it can be rated there. */
    val onPlay: Boolean = false,
    /** Nothing is going on in the chat: no plan waiting, nothing running, nothing open over it. */
    val calm: Boolean = false,
)

sealed interface ReviewIntent {
    /** The chat went quiet, or stopped being quiet. The rating card only shows over a quiet chat. */
    data class SetCalm(val calm: Boolean) : ReviewIntent

    /** "Rate File Agent" in Settings. Google doesn't allow a button to open the rating card, so it opens the store page. */
    data object OpenStorePage : ReviewIntent
}

sealed interface ReviewEffect {
    data object OpenStorePage : ReviewEffect
}
