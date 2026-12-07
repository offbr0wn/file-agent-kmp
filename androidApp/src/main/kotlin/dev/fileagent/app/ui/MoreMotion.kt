package dev.fileagent.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.sin

// Small moments of motion: ticks that pop, bars that grow, a sent message that lifts into place,
// the backup cloud, the empty bin and folder, and the folder on the first-run screen.
// Each plays once and is skipped (snaps to the end) when the phone's "Remove animations" is on.

private fun clamp01(x: Float) = x.coerceIn(0f, 1f)

private fun ease(x: Float) = SuiMotion.Ease.transform(clamp01(x))

private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

private fun span(t: Float, from: Float, to: Float) = clamp01((t - from) / (to - from))

/** A tick that pops with a little bounce when it turns on (not when it is first drawn ticked). */
fun Modifier.tickPop(on: Boolean): Modifier = composed {
    val scale = remember { Animatable(1f) }
    var was by remember { mutableStateOf(on) }
    LaunchedEffect(on) {
        if (on && !was) {
            scale.snapTo(0.6f)
            scale.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMediumLow))
        }
        was = on
    }
    graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    }
}

/**
 * 0 to 1 once, the first time this is shown, after [delayMs]: for bars that grow into place.
 * Stays at 1 when scrolled away and back.
 */
@Composable
fun rememberGrowOnce(delayMs: Int = 0): Float {
    var played by rememberSaveable { mutableStateOf(false) }
    val grow = remember { Animatable(if (played) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!played) {
            delay(delayMs.toLong())
            grow.animateTo(1f, tween(GROW_MS, easing = SuiMotion.Ease))
            played = true
        }
    }
    return grow.value
}

/** Shows only the left [part] (0..1) of what is drawn: a bar that grows from the left. */
fun Modifier.revealFromStart(part: Float): Modifier = drawWithContent {
    clipRect(right = size.width * clamp01(part)) { this@drawWithContent.drawContent() }
}

/** A message just sent rises from the box into its place. Only when [fresh]; never replays. */
fun Modifier.liftIn(fresh: Boolean): Modifier = composed {
    var played by rememberSaveable { mutableStateOf(!fresh) }
    val p = remember { Animatable(if (played) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!played) {
            p.animateTo(1f, tween(LIFT_MS, easing = SuiMotion.Ease))
            played = true
        }
    }
    graphicsLayer {
        val v = p.value
        translationY = (1f - v) * 140.dp.toPx()
        scaleX = 0.9f + 0.1f * v
        scaleY = 0.9f + 0.1f * v
        alpha = clamp01(v * 2.5f)
        transformOrigin = TransformOrigin(1f, 1f)
    }
}

/**
 * A folder seen a little from the front: back panel with its tab, [inside] (papers), then the front
 * flap. [open] 0 is shut; at 1 the flap falls forward and shows what is inside.
 */
internal fun DrawScope.drawFolder(at: Offset, size: Size, back: Color, front: Color, open: Float, inside: DrawScope.() -> Unit = {}) {
    val r = size.minDimension * 0.1f
    drawRoundRect(back, at, Size(size.width * 0.42f, size.height * 0.3f), CornerRadius(r))
    drawRoundRect(back, at + Offset(0f, size.height * 0.12f), Size(size.width, size.height * 0.88f), CornerRadius(r))
    inside()
    val top = at.y + size.height * (0.3f + 0.24f * open)
    val inset = size.width * 0.07f * open
    val bottom = at.y + size.height
    val path = Path().apply {
        moveTo(at.x + inset + r, top)
        lineTo(at.x + size.width - inset - r, top)
        quadraticTo(at.x + size.width - inset, top, at.x + size.width - inset * 0.9f, top + r)
        lineTo(at.x + size.width, bottom - r)
        quadraticTo(at.x + size.width, bottom, at.x + size.width - r, bottom)
        lineTo(at.x + r, bottom)
        quadraticTo(at.x, bottom, at.x, bottom - r)
        lineTo(at.x + inset * 0.9f, top + r)
        quadraticTo(at.x + inset, top, at.x + inset + r, top)
        close()
    }
    drawPath(path, front)
}

private fun DrawScope.drawPage(at: Offset, size: Size, paper: Color, line: Color) {
    drawRoundRect(paper, at, size, CornerRadius(size.width * 0.08f))
    for (i in 0..2) {
        val y = at.y + size.height * (0.22f + i * 0.17f)
        drawLine(line, Offset(at.x + size.width * 0.16f, y), Offset(at.x + size.width * (if (i == 2) 0.6f else 0.84f), y), size.width * 0.06f, StrokeCap.Round)
    }
}

private val Cloud = PathParser().parsePathString("M34 70h52a20 20 0 0 0 3-39.8A28 28 0 0 0 35.5 24 23 23 0 0 0 34 70z").toPath()
private val CloudTick = PathParser().parsePathString("M47 48l9 9 18-18").toPath()

/**
 * The backup cloud: fills up and around while a backup or restore runs ([filling]), then
 * fills green and draws a tick when it worked ([done]).
 */
@Composable
fun BackupCloud(filling: Boolean, done: Boolean, modifier: Modifier = Modifier) {
    val c = LocalSui.current
    val loop = rememberInfiniteTransition(label = "cloud")
    val wave by loop.animateFloat(0f, 1f, infiniteRepeatable(tween(CLOUD_LOOP_MS, easing = LinearEasing)), label = "wave")
    val finish = remember { Animatable(0f) }
    LaunchedEffect(done) {
        if (done) finish.animateTo(1f, tween(CLOUD_DONE_MS, easing = SuiMotion.Ease)) else finish.snapTo(0f)
    }
    val tickPath = remember { Path() }
    val measure = remember { PathMeasure().apply { setPath(CloudTick, false) } }
    Canvas(modifier.size(60.dp, 40.dp)) {
        val k = size.width / 120f
        scale(k, k, pivot = Offset.Zero) {
            val f = finish.value
            val rim = if (done) c.successDark else c.brand
            drawPath(Cloud, c.tile)
            clipPath(Cloud) {
                val level = when {
                    done -> lerp(0.55f, 1.05f, f)
                    filling -> 0.25f + 0.55f * ((sin(wave * 2f * PI.toFloat()) + 1f) / 2f)
                    else -> 0f
                }
                if (level > 0f) {
                    val y = 70f - 50f * level
                    val wob = sin(wave * 4f * PI.toFloat()) * 2.5f
                    val water = Path().apply {
                        moveTo(0f, y)
                        quadraticTo(30f, y - 4f + wob, 60f, y)
                        quadraticTo(90f, y + 4f - wob, 120f, y)
                        lineTo(120f, 80f)
                        lineTo(0f, 80f)
                        close()
                    }
                    drawPath(water, if (done) c.successDark.copy(alpha = 0.25f + 0.75f * f) else c.brand.copy(alpha = 0.35f))
                }
            }
            drawPath(Cloud, rim, style = Stroke(4f, join = StrokeJoin.Round))
            if (done && f > 0.4f) {
                tickPath.reset()
                measure.getSegment(0f, measure.length * span(f, 0.4f, 1f), tickPath, true)
                drawPath(tickPath, Color.White, style = Stroke(6f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }
}

/** The empty bin: the lid hops off and lands with a puff of dust, then it floats gently. */
@Composable
fun EmptyBinArt(modifier: Modifier = Modifier) {
    val c = LocalSui.current
    val t by rememberGrowOnceLinear(EMPTY_MS)
    val float by rememberFloat()
    Canvas(modifier.size(96.dp)) {
        val k = size.width / 96f
        scale(k, k, pivot = Offset.Zero) {
            drawCircle(c.tile, 44f, Offset(48f, 48f))
            val drop = 1f - ease(t / 0.3f)
            val hop = sin(PI.toFloat() * span(t, 0.3f, 0.62f))
            translate(0f, -10f * drop + 2f * float) {
                // bin, drawn from the 24-unit icon at 2.2x, centred
                translate(48f - 12f * 2.2f, 52f - 13f * 2.2f) {
                    scale(2.2f, 2.2f, pivot = Offset.Zero) {
                        val line = Stroke(1.8f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                        drawPath(BinBody, c.textSub, style = line)
                        translate(0f, -3f * hop) {
                            rotate(-14f * hop, pivot = Offset(12f, 6.5f)) { drawPath(BinLid, c.textSub, style = line) }
                        }
                    }
                }
            }
            // dust where the lid lands
            val puff = span(t, 0.6f, 1f)
            if (puff > 0f && puff < 1f) {
                for (i in 0..3) {
                    val side = if (i % 2 == 0) -1f else 1f
                    val x = 48f + side * (16f + 10f * puff + i * 2f)
                    val y = 36f - 6f * puff - (i / 2) * 4f
                    drawCircle(c.textSoft, 2.6f * (1f - puff) + 0.8f, Offset(x, y), alpha = 1f - puff)
                }
            }
        }
    }
}

/** The empty folder: its flap opens and a blank page peeks out, then it floats gently. */
@Composable
fun EmptyFolderArt(modifier: Modifier = Modifier) {
    val c = LocalSui.current
    val t by rememberGrowOnceLinear(EMPTY_MS)
    val float by rememberFloat()
    Canvas(modifier.size(96.dp)) {
        val k = size.width / 96f
        scale(k, k, pivot = Offset.Zero) {
            drawCircle(c.tile, 44f, Offset(48f, 48f))
            val open = ease(span(t, 0.15f, 0.55f))
            val peek = ease(span(t, 0.4f, 0.9f))
            translate(0f, 2f * float) {
                drawFolder(Offset(24f, 30f), Size(48f, 38f), c.brandDark, c.brand, open) {
                    drawPage(Offset(33f, 38f - 12f * peek + 1.5f * float), Size(30f, 26f), c.card, c.stroke)
                }
            }
        }
    }
}

/** First run: loose files fly into a big folder, its flap shuts, then it sways a little. */
@Composable
fun WelcomeFolder(modifier: Modifier = Modifier) {
    val c = LocalSui.current
    val t by rememberGrowOnceLinear(WELCOME_MS)
    val loop = rememberInfiniteTransition(label = "sway")
    val sway by loop.animateFloat(-1f, 1f, infiniteRepeatable(tween(SWAY_MS, easing = SuiMotion.Ease), RepeatMode.Reverse), label = "sway")
    val tiles = listOf(c.infoDark, c.successDark, c.accent, c.errorDark)
    // where each file starts, in the 200x150 box
    val starts = listOf(Offset(14f, 18f), Offset(168f, 10f), Offset(4f, 92f), Offset(176f, 84f))
    Canvas(modifier.size(200.dp, 150.dp)) {
        val k = size.width / 200f
        scale(k, k, pivot = Offset.Zero) {
            val settle = span(t, 0.8f, 1f)
            rotate(2.5f * sway * settle, pivot = Offset(100f, 140f)) {
                val open = when {
                    t < 0.62f -> 1f
                    else -> 1f - ease(span(t, 0.62f, 0.8f))
                }
                // a little bounce as it shuts
                val bump = sin(PI.toFloat() * span(t, 0.78f, 0.92f)) * 4f
                drawRoundRect(Color.Black.copy(alpha = 0.08f), Offset(52f, 136f), Size(96f, 8f), CornerRadius(4f))
                drawFolder(Offset(46f, 36f + bump), Size(108f, 96f), c.brandDark, c.brand, open) {
                    drawPage(Offset(60f, 50f + bump), Size(40f, 50f), c.card, c.stroke)
                    drawPage(Offset(98f, 56f + bump), Size(40f, 50f), c.card, c.stroke)
                    tiles.forEachIndexed { i, col ->
                        val p = ease(span(t, 0.05f + i * 0.1f, 0.4f + i * 0.1f))
                        if (p >= 1f) return@forEachIndexed
                        val end = Offset(88f + (i - 1.5f) * 10f, 70f + bump)
                        val from = starts[i]
                        val arc = -30f * sin(PI.toFloat() * p)
                        val at = Offset(lerp(from.x, end.x, p), lerp(from.y, end.y, p) + arc)
                        val s = lerp(1f, 0.7f, p)
                        rotate(lerp(if (i % 2 == 0) -16f else 14f, 0f, p), pivot = at + Offset(11f, 13f)) {
                            drawRoundRect(c.card, at, Size(22f * s, 26f * s), CornerRadius(4f))
                            drawRoundRect(col, at + Offset(4f * s, 4f * s), Size(14f * s, 8f * s), CornerRadius(2f))
                            drawRoundRect(c.stroke, at, Size(22f * s, 26f * s), CornerRadius(4f), style = Stroke(1f))
                        }
                    }
                }
                // the spark from the logo on the front
                val spark = ease(span(t, 0.8f, 1f))
                if (spark > 0f) drawSpark(Offset(100f, 102f + bump), 11f * spark, Color.White)
            }
        }
    }
}

private fun DrawScope.drawSpark(centre: Offset, r: Float, color: Color) {
    val p = Path().apply {
        moveTo(centre.x, centre.y - r)
        quadraticTo(centre.x, centre.y, centre.x + r, centre.y)
        quadraticTo(centre.x, centre.y, centre.x, centre.y + r)
        quadraticTo(centre.x, centre.y, centre.x - r, centre.y)
        quadraticTo(centre.x, centre.y, centre.x, centre.y - r)
        close()
    }
    drawPath(p, color)
}

/** A linear 0 to 1 over [ms] that plays once per screen. */
@Composable
private fun rememberGrowOnceLinear(ms: Int): State<Float> {
    var played by rememberSaveable { mutableStateOf(false) }
    val a = remember { Animatable(if (played) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!played) {
            a.animateTo(1f, tween(ms, easing = LinearEasing))
            played = true
        }
    }
    // A State, read with `by` inside the drawing, so the art redraws without recomposing.
    return a.asState()
}

/** A slow -1..1 bob for idle art. */
@Composable
private fun rememberFloat(): State<Float> {
    val loop = rememberInfiniteTransition(label = "float")
    // A State, read with `by` inside the drawing: the idle bob then costs a redraw, not a recomposition.
    return loop.animateFloat(-1f, 1f, infiniteRepeatable(tween(FLOAT_MS, easing = SuiMotion.Ease), RepeatMode.Reverse), label = "float")
}

private const val GROW_MS = 640
private const val LIFT_MS = 380
private const val CLOUD_LOOP_MS = 1600
private const val CLOUD_DONE_MS = 700
private const val EMPTY_MS = 1000
private const val WELCOME_MS = 1600
private const val SWAY_MS = 3000
private const val FLOAT_MS = 2600
