package dev.fileagent.app.ui

import android.provider.Settings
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
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.fileagent.app.R
import kotlinx.coroutines.delay

// Motion for everyday file work: moved files sliding into their new folder, a renamed file's name
// rolling over, pull to refresh, and the tick when file access is granted. None of it holds up
// the real work, which has already happened by the time anything moves. With the phone's
// "Remove animations" on, everything shows in its final state.

private fun clamp01(x: Float) = x.coerceIn(0f, 1f)

private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

/** False when the phone's "Remove animations" setting is on. */
@Composable
fun rememberMotionOn(): Boolean {
    val ctx = LocalContext.current
    return remember { Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f }
}

/**
 * A row that just arrived (moved here, renamed, or found by a refresh) plays once per [id]: it
 * slides up [from] below into its place, then glows in [glow] and fades back. The first row
 * ([order] 0) gives a light buzz as it lands.
 */
fun Modifier.landIn(id: Long?, play: Boolean, order: Int, from: Dp, glow: Color): Modifier = composed {
    val motion = rememberMotionOn()
    val run = play && motion && id != null
    val slide = remember(id) { Animatable(if (run) 0f else 1f) }
    val shine = remember(id) { Animatable(if (run) 1f else 0f) }
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(id) {
        if (run) {
            delay(order.coerceAtMost(MAX_STAGGER) * STAGGER_MS)
            slide.animateTo(1f, tween(LAND_MS, easing = SuiMotion.Ease))
            if (order == 0) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            shine.animateTo(0f, tween(GLOW_MS, easing = SuiMotion.Ease))
        }
    }
    drawBehind { if (shine.value > 0f) drawRect(glow.copy(alpha = glow.alpha * shine.value)) }
        .graphicsLayer {
            val p = slide.value
            translationY = (1f - p) * from.toPx()
            val s = lerp(if (from > 0.dp) 0.92f else 1f, 1f, p)
            scaleX = s
            scaleY = s
            alpha = clamp01(p * 3f)
        }
}

/**
 * A file name that, once per [id], rolls [old] up and out while [name] rolls in from below.
 * Without [old] it is plain text.
 */
@Composable
fun RollingName(name: String, old: String?, id: Long?, style: TextStyle, color: Color, maxLines: Int = 2, modifier: Modifier = Modifier) {
    val motion = rememberMotionOn()
    val run = old != null && old != name && motion && id != null
    val p = remember(id) { Animatable(if (run) 0f else 1f) }
    LaunchedEffect(id) {
        if (run) {
            delay(ROLL_DELAY_MS)
            p.animateTo(1f, tween(ROLL_MS, easing = SuiMotion.Ease))
        }
    }
    // Only "has it finished" is read here; the roll itself is read while drawing.
    val rolled by remember(id) { derivedStateOf { p.value >= 1f } }
    if (rolled || old == null) {
        Text(name, style = style, color = color, maxLines = maxLines, overflow = TextOverflow.Ellipsis, modifier = modifier)
        return
    }
    Box(modifier.clipToBounds()) {
        Text(
            old,
            style = style,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.graphicsLayer {
                translationY = -p.value * size.height
                alpha = 1f - p.value
            },
        )
        Text(
            name,
            style = style,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.graphicsLayer {
                translationY = (1f - p.value) * size.height
                alpha = p.value
            },
        )
    }
}

/**
 * The files being moved ride along above the "Move here" button as a small stack of cards that
 * bobs gently, so it's clear what you're carrying while you find the folder.
 */
@Composable
fun CarriedStack(names: List<String>, modifier: Modifier = Modifier) {
    val c = LocalSui.current
    val motion = rememberMotionOn()
    val bob = if (motion) {
        val t = rememberInfiniteTransition(label = "carry")
        t.animateFloat(0f, 1f, infiniteRepeatable(tween(BOB_MS, easing = LinearEasing), RepeatMode.Reverse), label = "bob").value
    } else {
        0f
    }
    val shown = names.take(3).reversed()
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.width(200.dp + 10.dp * (shown.size - 1)).height(52.dp)
                .graphicsLayer { translationY = -SuiMotion.Ease.transform(bob) * 3.dp.toPx() },
        ) {
            shown.forEachIndexed { i, n ->
                val depth = shown.size - 1 - i // 0 for the top card
                Row(
                    Modifier.offset(x = (10 * (shown.size - 1 - depth)).dp, y = (4 + 6 * depth).dp)
                        .graphicsLayer { rotationZ = if (depth % 2 == 0) -3f else 3f }
                        .shadow(6.dp, RoundedCornerShape(14.dp))
                        .clip(RoundedCornerShape(14.dp))
                        .background(c.card)
                        .widthIn(max = 200.dp)
                        .height(40.dp)
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FileTile(n, null, size = 26.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(n, style = SuiType.labelSm, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Spacer(Modifier.width(12.dp))
        Text(
            if (names.size > 3) stringResource(R.string.files_moving_more, names.size - 3) else stringResource(R.string.files_moving_with_you),
            style = SuiType.bodySm,
            color = c.textSoft,
            maxLines = 2,
        )
    }
}

/**
 * Pull to refresh in a folder: a round badge drops in as you pull and its ring fills; the folder
 * inside hops (with a buzz) once you've pulled far enough. Let go and the ring spins while the
 * folder is read again. Then it turns into a tick when new files came in, or a small "Up to date"
 * note shows when nothing changed. [doneId] and [found] come from the last finished refresh.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BoxScope.RefreshBadge(state: PullToRefreshState, refreshing: Boolean, doneId: Long?, found: Int) {
    val c = LocalSui.current
    val motion = rememberMotionOn()
    val haptic = LocalHapticFeedback.current
    val pull = state.distanceFraction
    val armed = pull >= 1f
    val hop = remember { Animatable(0f) }
    LaunchedEffect(armed) {
        if (armed && !refreshing) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            if (motion) {
                hop.snapTo(1f)
                hop.animateTo(0f, spring(dampingRatio = 0.4f, stiffness = Spring.StiffnessMedium))
            }
        }
    }
    // The last refresh's ending stays up for a moment after the list comes back.
    val seen = remember { mutableStateOf(doneId) }
    var ending by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(doneId) {
        if (doneId != null && doneId != seen.value) {
            seen.value = doneId
            ending = found
            delay(if (found > 0) TICK_HOLD_MS else UP_TO_DATE_MS)
            ending = null
        }
    }
    // Read only while drawing, so the spinning ring doesn't rebuild the badge every frame.
    val spinning = if (refreshing && motion) {
        rememberInfiniteTransition(label = "refresh").animateFloat(0f, 360f, infiniteRepeatable(tween(SPIN_MS, easing = LinearEasing)), label = "spin")
    } else {
        null
    }
    val tick = remember { Animatable(1f) }
    LaunchedEffect(ending) {
        if (ending != null && ending!! > 0 && motion) {
            tick.snapTo(0f)
            tick.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMediumLow))
        }
    }
    val showBadge = pull > 0f || refreshing || (ending ?: 0) > 0
    if (showBadge) {
        val reach = if (refreshing || (ending ?: 0) > 0) 1f else clamp01(pull)
        Box(
            Modifier.align(Alignment.TopCenter)
                .graphicsLayer {
                    translationY = lerp(-48.dp.toPx(), 16.dp.toPx(), reach)
                    alpha = clamp01(reach * 2f)
                    val s = lerp(0.6f, 1f, reach)
                    scaleX = s
                    scaleY = s
                    rotationZ = (1f - reach) * -90f
                }
                .size(44.dp)
                .shadow(4.dp, CircleShape)
                .clip(CircleShape)
                .background(if ((ending ?: 0) > 0) c.primary else c.card),
            contentAlignment = Alignment.Center,
        ) {
            if ((ending ?: 0) > 0) {
                Icon(
                    Icons.Outlined.Check,
                    contentDescription = null,
                    tint = c.onStrong,
                    modifier = Modifier.size(22.dp).graphicsLayer {
                        scaleX = tick.value
                        scaleY = tick.value
                    },
                )
            } else {
                val ring = c.primary
                Canvas(Modifier.fillMaxSize().padding(5.dp).graphicsLayer { rotationZ = spinning?.value ?: 0f }) {
                    val sweep = if (refreshing) 300f else 300f * clamp01(pull)
                    drawArc(ring, -90f, sweep, useCenter = false, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
                }
                Icon(
                    Icons.Outlined.Folder,
                    contentDescription = null,
                    tint = c.brand,
                    modifier = Modifier.size(20.dp).graphicsLayer {
                        translationY = -hop.value * 3.dp.toPx()
                        scaleY = 1f + hop.value * 0.08f
                    },
                )
            }
        }
    }
    if (ending == 0) {
        Row(
            Modifier.align(Alignment.TopCenter).padding(top = 12.dp)
                .shadow(4.dp, RoundedCornerShape(16.dp))
                .clip(RoundedCornerShape(16.dp))
                .background(c.card)
                .height(32.dp)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(Icons.Outlined.Check, contentDescription = null, tint = c.successDark, modifier = Modifier.size(16.dp))
            Text(stringResource(R.string.files_up_to_date), style = SuiType.labelSm, color = c.text)
        }
    }
}

/**
 * Step 1 of the first-run guide. When [granted] turns on while it's on screen, the ink circle
 * gives a small pulse, the number shrinks away and a tick draws itself in, with a light buzz.
 * Already granted when first shown: the tick is simply there.
 */
@Composable
fun AccessStepMark(granted: Boolean, ink: Color, mark: Color, number: String) {
    val motion = rememberMotionOn()
    val haptic = LocalHapticFeedback.current
    val p = remember { Animatable(if (granted) 1f else 0f) }
    LaunchedEffect(granted) {
        if (!granted) {
            p.snapTo(0f)
        } else if (p.value < 1f) {
            if (motion) {
                p.animateTo(1f, tween(ACCESS_MS, easing = LinearEasing))
            } else {
                p.snapTo(1f)
            }
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }
    val t = p.value
    // 0-0.3: number shrinks, circle pulses up; 0.2-0.75: tick draws; halo spreads 0.15-1.
    val numberGone = SuiMotion.Ease.transform(clamp01(t / 0.3f))
    val pulse = if (t <= 0f || t >= 1f) 1f else 1f + 0.18f * kotlin.math.sin(clamp01(t / 0.55f) * Math.PI.toFloat())
    val draw = SuiMotion.Ease.transform(clamp01((t - 0.2f) / 0.55f))
    val halo = clamp01((t - 0.15f) / 0.85f)
    Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
        if (halo > 0f && halo < 1f) {
            Box(
                Modifier.fillMaxSize().graphicsLayer {
                    val s = 1f + 1.1f * SuiMotion.Ease.transform(halo)
                    scaleX = s
                    scaleY = s
                    alpha = 0.55f * (1f - halo)
                }.clip(CircleShape).background(ink),
            )
        }
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                scaleX = pulse
                scaleY = pulse
            }.clip(CircleShape).background(ink),
            contentAlignment = Alignment.Center,
        ) {
            if (numberGone < 1f) {
                Text(
                    number,
                    style = SuiType.sub.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold),
                    color = mark,
                    modifier = Modifier.graphicsLayer {
                        alpha = 1f - numberGone
                        val s = 1f - 0.6f * numberGone
                        scaleX = s
                        scaleY = s
                    },
                )
            }
            if (draw > 0f) {
                Canvas(Modifier.size(16.dp)) {
                    val w = size.width
                    val path = Path().apply {
                        moveTo(w * 5f / 24f, w * 12f / 24f)
                        lineTo(w * 10f / 24f, w * 17f / 24f)
                        lineTo(w * 19f / 24f, w * 7f / 24f)
                    }
                    val measure = PathMeasure().apply { setPath(path, false) }
                    val part = Path()
                    measure.getSegment(0f, measure.length * draw, part, true)
                    drawPath(part, mark, style = Stroke(3f / 24f * w, cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
            }
        }
    }
}

private const val LAND_MS = 420
private const val GLOW_MS = 900
private const val STAGGER_MS = 80L
private const val MAX_STAGGER = 4
private const val ROLL_DELAY_MS = 60L
private const val ROLL_MS = 260
private const val BOB_MS = 1200
private const val SPIN_MS = 800
private const val TICK_HOLD_MS = 700L
private const val UP_TO_DATE_MS = 1400L
private const val ACCESS_MS = 620

/** How far a moved file slides up into its row, from the stack above the button. */
val MoveSlide: Dp = 160.dp

/** How far a file found by a refresh drops into its row. */
val RefreshSlide: Dp = (-24).dp
