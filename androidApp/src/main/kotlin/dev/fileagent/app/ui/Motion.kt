package dev.fileagent.app.ui

import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.runtime.State
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp

/**
 * One curve and set of timings for the whole app, so every animation feels like the same family
 * (matches the Chat ↔ Files switch and the pill). The phone's "Remove animations" setting turns
 * all of them off, as Compose follows the system animator scale.
 */
object SuiMotion {
    val Ease = CubicBezierEasing(0.2f, 0f, 0f, 1f)

    /** Screens sliding in and out. */
    const val PAGE = 300

    /** Things opening, closing and moving inside a screen. */
    const val MOVE = 260

    /** Colour and text cross-fades. */
    const val FADE = 200
}

/** Shrinks very slightly while pressed, so a tap is felt even before anything happens. */
fun Modifier.pressScale(interaction: InteractionSource): Modifier = composed {
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, tween(120, easing = SuiMotion.Ease), label = "press")
    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/** Small round spinner for buttons and status lines. */
@Composable
fun Spinner(color: Color, size: Dp = 16.dp) {
    CircularProgressIndicator(Modifier.size(size), color = color, strokeWidth = 2.dp, trackColor = color.copy(alpha = 0.22f))
}

/** Three dots that pulse one after another while the AI is thinking. */
@Composable
fun ThinkingDots(color: Color) {
    val t = rememberInfiniteTransition(label = "dots")
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(3) { i ->
            val a by t.animateFloat(
                0.3f,
                0.3f,
                infiniteRepeatable(
                    keyframes {
                        durationMillis = 1200
                        0.3f at 0 using LinearEasing
                        1f at 480 using FastOutSlowInEasing
                        0.3f at 960 using LinearEasing
                    },
                    repeatMode = RepeatMode.Restart,
                    initialStartOffset = StartOffset(i * 150),
                ),
                label = "dot$i",
            )
            Box(
                Modifier.size(7.dp)
                    .graphicsLayer {
                        alpha = a
                        translationY = -(a - 0.3f) / 0.7f * 3.dp.toPx()
                    }
                    .clip(CircleShape)
                    .background(color),
            )
        }
    }
}

/**
 * A soft light sweeping across grey placeholder shapes while something loads. The sweep is read
 * only while drawing, so a loading list redraws each frame without being rebuilt.
 */
private fun Modifier.shimmer(x: State<Float>, base: Color, glow: Color): Modifier = drawBehind {
    val at = x.value
    drawRect(Brush.linearGradient(listOf(base, glow, base), start = Offset(at, 0f), end = Offset(at + 400f, 0f)))
}

/** Grey placeholder file rows shown while a folder is read, in place of a blank list. */
@Composable
fun SkeletonRows(count: Int = 6, modifier: Modifier = Modifier, inset: Dp = 14.dp) {
    val c = LocalSui.current
    val x = rememberInfiniteTransition(label = "shimmer")
        .animateFloat(-400f, 1200f, infiniteRepeatable(tween(1200, easing = LinearEasing)), label = "shimmerX")
    val base = c.tile
    val glow = (if (c.page.luminance() > 0.5f) Color.White.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.08f)).compositeOver(base)
    val widths = listOf(0.62f, 0.48f, 0.7f, 0.55f, 0.4f, 0.64f)
    Column(modifier) {
        repeat(count) { i ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = inset, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).shimmer(x, base, glow))
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.fillMaxWidth(widths[i % widths.size]).height(12.dp).clip(RoundedCornerShape(6.dp)).shimmer(x, base, glow))
                    Box(Modifier.fillMaxWidth(0.34f).height(10.dp).clip(RoundedCornerShape(5.dp)).shimmer(x, base, glow))
                }
            }
        }
    }
}

/**
 * Going deeper (Settings, a folder, the Bin): the new screen slides in from the right while the
 * one behind drifts a little left and dims. Going back plays it in reverse, with the leaving
 * screen on top.
 */
fun pushTransition(forward: Boolean): ContentTransform {
    val slide = tween<IntOffset>(SuiMotion.PAGE, easing = SuiMotion.Ease)
    val fade = tween<Float>(SuiMotion.PAGE, easing = SuiMotion.Ease)
    return if (forward) {
        slideInHorizontally(slide) { it } togetherWith
            (slideOutHorizontally(slide) { -it / 4 } + fadeOut(fade, targetAlpha = 0.5f))
    } else {
        (slideInHorizontally(slide) { -it / 4 } + fadeIn(fade, initialAlpha = 0.5f)) togetherWith
            slideOutHorizontally(slide) { it }
    }.apply { targetContentZIndex = if (forward) 1f else -1f }
}

/** A screen laid over another (the Bin over Settings) slides in from the right and back out. */
val PushEnter: EnterTransition = slideInHorizontally(tween(SuiMotion.PAGE, easing = SuiMotion.Ease)) { it }
val PushExit: ExitTransition = slideOutHorizontally(tween(SuiMotion.PAGE, easing = SuiMotion.Ease)) { it }

/** Something opening inside a screen (steps, details): grows open and fades in. */
val OpenEnter: EnterTransition = expandVertically(tween(SuiMotion.MOVE, easing = SuiMotion.Ease)) + fadeIn(tween(SuiMotion.FADE))
val OpenExit: ExitTransition = shrinkVertically(tween(SuiMotion.MOVE, easing = SuiMotion.Ease)) + fadeOut(tween(SuiMotion.FADE))

/** List rows fade in when added, fold away when removed, and the rest slide into place. */
fun LazyItemScope.softItemModifier(fadeOut: Boolean = true): Modifier = Modifier.animateItem(
    fadeInSpec = tween(SuiMotion.MOVE, easing = LinearEasing),
    placementSpec = tween(SuiMotion.MOVE, easing = SuiMotion.Ease),
    fadeOutSpec = if (fadeOut) tween(SuiMotion.FADE, easing = LinearEasing) else null,
)

/**
 * [LazyListScope.item] whose row animates in and out with [softItemModifier].
 * [fadeOut] false for rows that leave while the list scrolls (an applied plan, a finished steps line):
 * a big row fading out over a moving list could stay half drawn over the messages.
 */
fun LazyListScope.softItem(key: Any, contentType: Any?, fadeOut: Boolean = true, content: @Composable LazyItemScope.() -> Unit) =
    item(key = key, contentType = contentType) { Box(softItemModifier(fadeOut)) { content() } }
