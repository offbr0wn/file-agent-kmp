package dev.fileagent.app.ui

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.fileagent.app.R
import kotlinx.coroutines.async
import kotlinx.coroutines.delay

/** Where the top bar's logo sits on screen, so the splash logo can fly into it. */
class SplashTarget {
    var rect by mutableStateOf<Rect?>(null)
}

val LocalSplashTarget = staticCompositionLocalOf<SplashTarget?> { null }

/** Marks the logo the splash lands on. Only while it is on screen. */
fun Modifier.splashTarget(): Modifier = composed {
    val target = LocalSplashTarget.current ?: return@composed this
    DisposableEffect(target) { onDispose { target.rect = null } }
    onGloballyPositioned { target.rect = it.boundsInRoot() }
}

/** Size Android draws the splash icon at when it has no icon background. */
private val ICON = 288.dp

private const val WORD_MS = 320
private const val HOLD_MS = 180
private const val FLY_MS = 520
private const val FADE_MS = 200

/**
 * The app's part of the splash. Android shows the logo animation (files drop into the folder, the
 * spark pops); then this carries on from the same picture: "File Agent" rises under the logo, and
 * the logo flies up into the top bar while the screen fades into Home.
 *
 * [show] is true on a fresh start, so this already covers the app under Android's splash.
 * [go] turns true when Android's splash has gone. [land] is false when the app opens on something
 * else (a file from another app), so the logo fades instead of flying. [onDone] removes this layer.
 */
@Composable
fun SplashHost(show: Boolean, go: Boolean, land: Boolean, onDone: () -> Unit, content: @Composable () -> Unit) {
    val target = remember { SplashTarget() }
    Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalSplashTarget provides target) { content() }
        if (show) SplashLayer(go, land, target, onDone)
    }
}

/** If Android showed no splash (it skips it sometimes), start anyway after this long. */
private const val FALLBACK_MS = 1500L

@Composable
private fun SplashLayer(go: Boolean, land: Boolean, target: SplashTarget, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val motionOn = remember {
        Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
    }
    val word = remember { Animatable(0f) }
    val fly = remember { Animatable(0f) }
    val ground = remember { Animatable(1f) }
    // Where the logo lands, fixed when the flight starts.
    var landing by remember { mutableStateOf<Rect?>(null) }

    var started by remember { mutableStateOf(go) }
    LaunchedEffect(go) { if (go) started = true }
    LaunchedEffect(Unit) {
        delay(FALLBACK_MS)
        started = true
    }
    LaunchedEffect(started) {
        if (!started) return@LaunchedEffect
        if (!motionOn) {
            ground.animateTo(0f, tween(FADE_MS, easing = LinearEasing))
            onDone()
            return@LaunchedEffect
        }
        word.animateTo(1f, tween(WORD_MS, easing = SuiMotion.Ease))
        delay(HOLD_MS.toLong())
        landing = target.rect.takeIf { land }
        val flight = async { fly.animateTo(1f, tween(FLY_MS, easing = SuiMotion.Ease)) }
        delay(FLY_MS / 5L)
        ground.animateTo(0f, tween(FLY_MS * 4 / 5, easing = SuiMotion.Ease))
        flight.await()
        onDone()
    }

    val bg = colorResource(R.color.splash_bg)
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxSize().graphicsLayer { alpha = if (landing == null) ground.value else 1f }) {
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = ground.value }.background(bg))
        // The name, under the logo.
        Text(
            stringResource(R.string.app_name),
            color = colorResource(R.color.splash_text),
            style = SuiType.title.copy(fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold),
            textAlign = TextAlign.Center,
            modifier = Modifier.align(Alignment.Center).offset(y = 86.dp).graphicsLayer {
                val t = word.value
                alpha = t * (1f - (fly.value * 3f).coerceAtMost(1f))
                translationY = (1f - t) * 8.dp.toPx()
            },
        )
        Image(
            painterResource(R.drawable.ic_logo),
            contentDescription = null,
            modifier = Modifier.align(Alignment.Center).size(ICON).graphicsLayer {
                val t = fly.value
                val to = landing
                val iconPx = with(density) { ICON.toPx() }
                if (to != null) {
                    translationX = (to.center.x - w / 2f) * t
                    translationY = (to.center.y - h / 2f) * t
                    val s = 1f + (to.width / iconPx - 1f) * t
                    scaleX = s
                    scaleY = s
                } else {
                    // Nowhere to land (first-run guide, a file opened from another app): shrink and fade.
                    val s = 1f - 0.1f * t
                    scaleX = s
                    scaleY = s
                    alpha = 1f - t
                }
            },
        )
    }
}
