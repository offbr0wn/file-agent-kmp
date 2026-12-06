package dev.fileagent.app.ui

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** Where deleted files fly to: the bin (they can come back) or the shredder (gone for good). */
enum class FlyTo { Bin, Shredder }

internal data class Ghost(val key: String, val name: String, val rect: Rect)

internal data class Flight(val id: Long, val ghosts: List<Ghost>, val to: FlyTo, val target: Offset?)

/**
 * The little show when files are deleted: rows marked with [flyAwaySource] lift off as cards and
 * drop into a bin, or feed into a shredder. It only plays on top of the real work, which has
 * already started, and is skipped when the phone's "Remove animations" setting is on.
 */
@Stable
class FlyAway internal constructor(private val motionOn: () -> Boolean) {
    internal val bounds = HashMap<String, Rect>()
    private var flight by mutableStateOf<Flight?>(null)
    private var next = 0L

    internal val current: Flight? get() = flight

    /** True while [key]'s card is flying, so its row hides instead of showing twice. */
    fun isFlying(key: String): Boolean = flight?.ghosts?.any { it.key == key } == true

    /**
     * Sends the rows for [keys] that are on screen to [to]. [target] is where they land, in root
     * coordinates (the bin on a button); null puts the bin or shredder near the bottom middle.
     */
    fun launch(keys: Collection<String>, to: FlyTo, target: Offset? = null, name: (String) -> String = { it.substringAfterLast('/') }) {
        if (!motionOn()) return
        val ghosts = keys.mapNotNull { k -> bounds[k]?.takeIf { it.height > 0f }?.let { Ghost(k, name(k), it) } }.take(MAX_GHOSTS)
        if (ghosts.isEmpty()) return
        flight = Flight(++next, ghosts, to, target)
    }

    internal fun done(id: Long) {
        if (flight?.id == id) flight = null
    }

    companion object {
        const val MAX_GHOSTS = 5
    }
}

/** No host (previews, tests): nothing flies. */
val LocalFlyAway = staticCompositionLocalOf { FlyAway { false } }

/** Marks a row that can fly away under [key], and hides it while its card is flying. */
fun Modifier.flyAwaySource(key: String): Modifier = composed {
    val fa = LocalFlyAway.current
    DisposableEffect(fa, key) { onDispose { fa.bounds.remove(key) } }
    onGloballyPositioned { fa.bounds[key] = it.boundsInRoot() }
        .graphicsLayer { alpha = if (fa.isFlying(key)) 0f else 1f }
}

/** Gives the screens below a [FlyAway] and draws its flights over them. */
@Composable
fun FlyAwayHost(content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val fa = remember {
        FlyAway { Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f }
    }
    var origin by remember { mutableStateOf(Offset.Zero) }
    Box(Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInRoot() }) {
        CompositionLocalProvider(LocalFlyAway provides fa) { content() }
        fa.current?.let { f -> key(f.id) { FlightLayer(f, origin) { fa.done(f.id) } } }
    }
}

private fun clamp01(x: Float) = x.coerceIn(0f, 1f)

private fun ease(x: Float) = SuiMotion.Ease.transform(clamp01(x))

private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

/** How far through [from]..[to] the clock [t] is, 0 before and 1 after. */
private fun span(t: Float, from: Float, to: Float) = clamp01((t - from) / (to - from))

@Composable
private fun FlightLayer(f: Flight, origin: Offset, onDone: () -> Unit) {
    val total = if (f.to == FlyTo.Bin) BIN_MS else SHRED_MS
    val clock = remember { Animatable(0f) }
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(Unit) {
        clock.animateTo(LANDED, tween((total * LANDED).roundToInt(), easing = LinearEasing))
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        clock.animateTo(1f, tween((total * (1f - LANDED)).roundToInt(), easing = LinearEasing))
        onDone()
    }
    val ms = clock.value * total
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        val px = { d: Float -> with(density) { d.dp.toPx() } }
        val target = f.target?.minus(origin) ?: Offset(w / 2f, h - px(if (f.to == FlyTo.Bin) 170f else 250f))
        if (f.to == FlyTo.Bin) {
            BinMark(target, clock.value)
            f.ghosts.forEachIndexed { i, g -> GhostCard(g, origin) { from -> binPose(span(ms, i * 70f, i * 70f + 760f), from, target, px) } }
        } else {
            Strips(target, ms, px)
            f.ghosts.forEachIndexed { i, g ->
                val start = 180f + i * 200f
                GhostCard(g, origin) { from -> shredPose(span(ms, start, start + 640f), from, target, px) }
            }
            Shredder(target, clock.value, px)
        }
    }
}

/** Where a card is and how it looks: offset of its centre, scale, turn and fade. */
private data class Pose(val move: Offset, val scale: Float, val turn: Float, val alpha: Float)

private fun binPose(p: Float, from: Offset, to: Offset, px: (Float) -> Float): Pose {
    val lift = ease(p / 0.28f)
    val go = ease(span(p, 0.28f, 1f))
    val liftY = -px(14f) * lift
    val d = to - from
    return Pose(
        Offset(d.x * go, lerp(liftY, d.y, go)),
        lerp(1f - 0.08f * lift, 0.14f, go),
        lerp(-4f * lift, 14f, go),
        if (p <= 0f) 0f else 1f - span(p, 0.85f, 1f),
    )
}

private fun shredPose(p: Float, from: Offset, slot: Offset, px: (Float) -> Float): Pose {
    val lift = ease(p / 0.22f)
    val go = ease(span(p, 0.22f, 0.55f))
    val feed = span(p, 0.55f, 1f)
    // Sits just above the slot, then is pulled down into the body, which is drawn over it.
    val above = slot.copy(y = slot.y - px(14f))
    val d = above - from
    return Pose(
        Offset(d.x * go, lerp(-px(12f) * lift, d.y, go) + px(64f) * feed),
        lerp(1f - 0.06f * lift, 0.6f, go),
        lerp(-3f * lift, 0f, go),
        if (p <= 0f || p >= 1f) 0f else 1f,
    )
}

@Composable
private fun GhostCard(g: Ghost, origin: Offset, pose: (Offset) -> Pose) {
    val c = LocalSui.current
    val density = LocalDensity.current
    val width = with(density) { min(g.rect.width - 24.dp.toPx(), 240.dp.toPx()).coerceAtLeast(120.dp.toPx()).toDp() }
    val height = 44.dp
    val left = g.rect.left - origin.x + with(density) { 12.dp.toPx() }
    val top = g.rect.center.y - origin.y - with(density) { height.toPx() / 2f }
    val centre = Offset(left + with(density) { width.toPx() / 2f }, g.rect.center.y - origin.y)
    Row(
        Modifier.offset { IntOffset(left.roundToInt(), top.roundToInt()) }
            .graphicsLayer {
                val p = pose(centre)
                translationX = p.move.x
                translationY = p.move.y
                scaleX = p.scale
                scaleY = p.scale
                rotationZ = p.turn
                alpha = p.alpha
            }
            .width(width).shadow(10.dp, RoundedCornerShape(14.dp)).clip(RoundedCornerShape(14.dp))
            .background(c.card).border(1.dp, c.stroke, RoundedCornerShape(14.dp)).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FileTile(g.name, null, size = 28.dp)
        Spacer(Modifier.width(10.dp))
        Text(g.name, style = SuiType.bodySm, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private val BinBody = PathParser().parsePathString("M6 9h12l-1 11a2 2 0 0 1-2 2H9a2 2 0 0 1-2-2zM10 13v5M14 13v5").toPath()
private val BinLid = PathParser().parsePathString("M4 6.5h16M9.5 6.5V4.5h5v2").toPath()

/** A round bin that pops up, opens its lid for the files, shuts and gulps, then goes. */
@Composable
private fun BinMark(centre: Offset, t: Float) {
    val c = LocalSui.current
    val density = LocalDensity.current
    val dim = 64.dp
    val half = with(density) { dim.toPx() / 2f }
    val show = ease(t / 0.16f)
    val gone = span(t, 0.9f, 1f)
    val squash = when {
        t < 0.7f -> 0f
        t < 0.76f -> span(t, 0.7f, 0.76f)
        else -> 1f - span(t, 0.76f, 0.9f)
    }
    val lid = when {
        t < 0.16f -> 0f
        t < 0.26f -> ease(span(t, 0.16f, 0.26f))
        t < 0.66f -> 1f
        else -> 1f - ease(span(t, 0.66f, 0.74f))
    }
    Box(
        Modifier.offset { IntOffset((centre.x - half).roundToInt(), (centre.y - half).roundToInt()) }
            .graphicsLayer {
                val s = lerp(0.6f, 1f, show) * (1f - 0.3f * gone)
                scaleX = s * (1f + 0.1f * squash)
                scaleY = s * (1f - 0.12f * squash)
                translationY = (1f - show) * 18.dp.toPx() + gone * 12.dp.toPx()
                alpha = clamp01(show) * (1f - gone)
                transformOrigin = TransformOrigin(0.5f, 1f)
            }
            .size(dim).shadow(8.dp, CircleShape).clip(CircleShape).background(c.card),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(32.dp)) {
            val k = this.size.width / 24f
            scale(k, k, pivot = Offset.Zero) {
                val line = Stroke(2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                drawPath(BinBody, c.errorDark, style = line)
                rotate(-40f * lid, pivot = Offset(4f, 6.5f)) { drawPath(BinLid, c.errorDark, style = line) }
            }
        }
    }
}

/** A small shredder: rises, buzzes while the files go in, sinks away. Drawn over the cards. */
@Composable
private fun Shredder(slot: Offset, t: Float, px: (Float) -> Float) {
    val c = LocalSui.current
    val dark = c.page.luminance() < 0.5f
    val body = if (dark) Color(0xFF3A3A3A) else Color(0xFF2A2A2A)
    val top = if (dark) Color(0xFF4A4A4A) else Color(0xFF3A3A3A)
    val edge = if (dark) Color(0xFF0A0A0A) else Color(0xFF111111)
    val show = ease(t / 0.14f)
    val gone = span(t, 0.86f, 1f)
    val busy = span(t, 0.4f, 0.73f).let { if (it > 0f && it < 1f) 1f else 0f }
    val glow = if (t in 0.33f..0.75f) 1f else 0.25f
    val w = px(180f)
    val h = px(112f)
    Canvas(
        Modifier.offset { IntOffset((slot.x - w / 2f).roundToInt(), (slot.y - px(12f)).roundToInt()) }
            .size(180.dp, 116.dp)
            .graphicsLayer {
                translationY = (1f - show) * 40.dp.toPx() + gone * 36.dp.toPx()
                translationX = busy * sin(t * 2f * PI.toFloat() * 30f) * 1.5f.dp.toPx()
                alpha = clamp01(show) * (1f - gone)
            },
    ) {
        // top face, leaning back, with the slot in it
        drawRoundRect(top, Offset(px(14f), 0f), Size(w - px(28f), px(26f)), CornerRadius(px(12f)))
        drawRoundRect(edge, Offset(px(30f), px(10f)), Size(w - px(60f), px(8f)), CornerRadius(px(4f)))
        drawRoundRect(c.brand.copy(alpha = glow), Offset(px(34f), px(12.5f)), Size(w - px(68f), px(3f)), CornerRadius(px(2f)))
        // body
        drawRoundRect(body, Offset(0f, px(22f)), Size(w, h - px(22f)), CornerRadius(px(16f)))
        // light and teeth
        drawCircle(if (glow > 0.5f) c.brand else Color(0xFF5A5A5A), px(4f), Offset(w / 2f, px(22f) + (h - px(22f)) / 2f))
        var x = px(22f)
        while (x < w - px(28f)) {
            drawRoundRect(edge, Offset(x, h - px(2f)), Size(px(6f), px(6f)), CornerRadius(px(1f)))
            x += px(12f)
        }
    }
}

/** Paper strips falling out of the bottom of the shredder, in two waves (one per file or so). */
@Composable
private fun Strips(slot: Offset, ms: Float, px: (Float) -> Float) {
    val c = LocalSui.current
    val paper = if (c.page.luminance() < 0.5f) Color(0xFF2E2E2E) else Color.White
    val tint = c.brandLighter
    val edge = c.stroke
    Canvas(Modifier.fillMaxSize()) {
        val bottom = slot.y - px(12f) + px(108f)
        for (i in 0 until 10) {
            for (wave in 0..1) {
                val start = (if (wave == 0) 540f else 700f) + (i * 37 % 120)
                val p = span(ms, start, start + 520f)
                if (p <= 0f || p >= 1f) continue
                val fall = p * p
                val x = slot.x - px(56f) + i * px(12f) + (if (i % 2 == 0) -1 else 1) * px(8f) * fall
                val y = bottom - px(14f) + px(134f) * fall
                val a = if (p < 0.12f) p / 0.12f else 1f - fall
                rotate((if (i % 2 == 0) -14f else 12f) * fall, pivot = Offset(x, y)) {
                    drawRoundRect(if ((i + wave) % 3 == 0) tint else paper, Offset(x, y), Size(px(7f), px(30f)), CornerRadius(px(2f)), alpha = a)
                    drawRoundRect(edge, Offset(x, y), Size(px(7f), px(30f)), CornerRadius(px(2f)), alpha = a, style = Stroke(px(1f)))
                }
            }
        }
    }
}

private const val BIN_MS = 1000
private const val SHRED_MS = 1300

/** When the files have landed: a light buzz. */
private const val LANDED = 0.72f
