package dev.fileagent.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import dev.fileagent.app.review.ReviewEffect
import dev.fileagent.app.review.ReviewIntent
import dev.fileagent.app.review.ReviewState
import kotlinx.coroutines.flow.Flow

/** Rating on Google Play and its intents, for Settings > App and the quiet moment in the chat. */
class ReviewUi(val state: ReviewState, val onIntent: (ReviewIntent) -> Unit)

/** Tells when the rating card may show: [quiet], the app on screen and nobody typing. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReviewMoment(quiet: Boolean, review: ReviewUi) {
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val calm = quiet && lifecycle.isAtLeast(Lifecycle.State.RESUMED) && !WindowInsets.isImeVisible
    LaunchedEffect(calm) { review.onIntent(ReviewIntent.SetCalm(calm)) }
}

@Composable
internal fun ReviewEffects(effects: Flow<ReviewEffect>) {
    val context = LocalContext.current
    LaunchedEffect(effects) {
        effects.collect { effect ->
            when (effect) {
                ReviewEffect.OpenStorePage -> openStorePage(context)
            }
        }
    }
}

/** The app's page in Google Play, or in the browser when the Play app can't open it. */
private fun openStorePage(context: Context) {
    val page = Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=${context.packageName}"))
    runCatching { context.startActivity(Intent(page).setPackage("com.android.vending")) }
        .recoverCatching { context.startActivity(page) }
}
