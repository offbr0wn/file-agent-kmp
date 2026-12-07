package dev.fileagent.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** A magnifying glass: orange rim, tinted lens, dark handle and a small shine. */
@Composable
fun SearchGlass(size: Dp, modifier: Modifier = Modifier, shine: Boolean = true) {
    val c = LocalSui.current
    Canvas(modifier.size(size)) {
        val k = this.size.width / 64f
        drawCircle(c.brand.copy(alpha = 0.12f), 17f * k, Offset(26f * k, 26f * k))
        drawCircle(c.brand, 17f * k, Offset(26f * k, 26f * k), style = Stroke(4.5f * k))
        drawLine(c.text, Offset(38.5f * k, 38.5f * k), Offset(54f * k, 54f * k), 7f * k, StrokeCap.Round)
        if (shine) {
            drawArc(
                Color.White.copy(alpha = 0.85f),
                200f,
                55f,
                false,
                Offset(16f * k, 16f * k),
                Size(20f * k, 20f * k),
                style = Stroke(3f * k, cap = StrokeCap.Round),
            )
        }
    }
}

/**
 * While a search takes a moment: placeholder rows with a glass drifting over them. It waits
 * [SHOW_AFTER] ms first, so quick searches never flash it.
 */
@Composable
fun SearchingPlaceholder(modifier: Modifier = Modifier) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(SHOW_AFTER)
        shown = true
    }
    if (!shown) return
    val t = rememberInfiniteTransition(label = "glass")
    val x by t.animateFloat(
        0.04f,
        0.04f,
        infiniteRepeatable(
            keyframes {
                durationMillis = 2200
                0.04f at 0 using SuiMotion.Ease
                0.66f at 550 using SuiMotion.Ease
                0.33f at 1100 using SuiMotion.Ease
                0.7f at 1650 using SuiMotion.Ease
            },
        ),
        label = "glassX",
    )
    val y by t.animateFloat(
        0.02f,
        0.02f,
        infiniteRepeatable(
            keyframes {
                durationMillis = 2200
                0.02f at 0 using SuiMotion.Ease
                0.2f at 550 using SuiMotion.Ease
                0.55f at 1100 using SuiMotion.Ease
                0.72f at 1650 using SuiMotion.Ease
            },
        ),
        label = "glassY",
    )
    val bob by t.animateFloat(1f, 1.06f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "bob")
    BoxWithConstraints(modifier.fillMaxWidth()) {
        SkeletonRows(4)
        SearchGlass(
            72.dp,
            Modifier.graphicsLayer {
                translationX = x * constraints.maxWidth
                translationY = y * 4 * 64.dp.toPx()
                rotationZ = (x - 0.4f) * 20f
                scaleX = bob
                scaleY = bob
            },
        )
    }
}

/** No matches: the glass shakes its head once. */
@Composable
fun NoMatchGlass(modifier: Modifier = Modifier) {
    val turn = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(80)
        turn.animateTo(
            0f,
            keyframes {
                durationMillis = 700
                -16f at 105
                14f at 245
                -10f at 385
                6f at 525
            },
        )
    }
    SearchGlass(
        72.dp,
        modifier.graphicsLayer {
            rotationZ = turn.value
            transformOrigin = TransformOrigin(0.4f, 0.4f)
        },
    )
}

/** For the AI looking through files: a small glass sweeping over three little files. */
@Composable
fun MiniSearchGlass(modifier: Modifier = Modifier) {
    val c = LocalSui.current
    val t = rememberInfiniteTransition(label = "sweep")
    val p by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1200, easing = LinearEasing)), label = "sweepP")
    Box(modifier.size(56.dp, 20.dp)) {
        Canvas(Modifier.size(56.dp, 20.dp)) {
            val u = this.size.height / 20f
            for (i in 0..2) {
                drawRoundRect(c.tile, Offset((4f + i * 18f) * u, 4f * u), Size(11f * u, 14f * u), CornerRadius(2.5f * u))
            }
        }
        SearchGlass(
            20.dp,
            Modifier.graphicsLayer {
                // there and back, easing at each end (worked out while drawing, not every recomposition)
                val there = if (p < 0.5f) p * 2f else (1f - p) * 2f
                val e = SuiMotion.Ease.transform(there)
                translationX = e * 36.dp.toPx()
                rotationZ = -6f + 12f * e
            },
            shine = false,
        )
    }
}

private const val SHOW_AFTER = 300L
