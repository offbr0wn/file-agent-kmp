package dev.fileagent.app.ui

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import dev.fileagent.app.AppStyle

/** The Style picked in Settings: Classic, or Glass (beta), and whether glass is made easier to read. */
@Immutable
data class GlassLook(val on: Boolean = false, val easyRead: Boolean = false) {
    companion object {
        fun of(style: AppStyle, easyRead: Boolean) = GlassLook(style == AppStyle.Glass, easyRead)
    }
}

val LocalGlass = staticCompositionLocalOf { GlassLook() }

/** What the glass parts show through: the screen under them. Null where nothing is recorded. */
val LocalGlassBackdrop = staticCompositionLocalOf<Backdrop?> { null }

/** Blur needs Android 12; the bending edge needs Android 13. Older phones get frosted glass without blur. */
private val canBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/** A recording of the screen for the glass parts to show through, only while Glass is on. */
@Composable
internal fun rememberGlassBackdrop(): LayerBackdrop? = if (LocalGlass.current.on && canBlur) rememberLayerBackdrop() else null

/** Records this page (on its own background) for the glass that floats over it. */
internal fun Modifier.glassSource(backdrop: LayerBackdrop?, page: Color): Modifier =
    if (backdrop == null) this else layerBackdrop(backdrop).background(page)

/**
 * The floating parts (message box, Files button, Chat/Files pill, top bar): a solid card with a
 * hairline edge in Classic. In Glass, liquid glass over [LocalGlassBackdrop]: the screen under it
 * blurs, bends at the edges and catches the light. Without a backdrop (or on Android 11 and older)
 * it is frosted: see-through colour with a bright top edge, no blur.
 */
@Composable
internal fun Modifier.glassSurface(shape: Shape, elevation: Dp = 0.dp, fillAlpha: Float? = null): Modifier {
    val c = LocalSui.current
    val glass = LocalGlass.current
    if (!glass.on) {
        val lifted = if (elevation > 0.dp) shadow(elevation, shape, clip = false) else this
        return lifted.clip(shape).background(c.card).border(1.dp, c.stroke, shape)
    }
    val dark = c.page.luminance() < 0.5f
    val backdrop = LocalGlassBackdrop.current
    if (backdrop != null && canBlur) {
        val clear = fillAlpha ?: if (dark) 0.35f else 0.4f
        val fill = when {
            dark -> Color(0xFF1E1E1E).copy(alpha = if (glass.easyRead) maxOf(0.8f, clear) else clear)
            else -> Color.White.copy(alpha = if (glass.easyRead) maxOf(0.8f, clear) else clear)
        }
        return drawBackdrop(
            backdrop = backdrop,
            shape = { shape },
            effects = {
                vibrancy()
                blur(if (glass.easyRead) 12.dp.toPx() else 6.dp.toPx())
                lens(16.dp.toPx(), 28.dp.toPx())
            },
            highlight = { Highlight.Default },
            shadow = {
                if (elevation > 0.dp) {
                    com.kyant.backdrop.shadow.Shadow(
                        radius = elevation * 2,
                        offset = DpOffset(0.dp, elevation / 2),
                        color = Color.Black.copy(alpha = if (dark) 0.4f else 0.12f),
                    )
                } else {
                    null
                }
            },
            onDrawSurface = { drawRect(fill) },
        ).clip(shape)
    }
    val lifted = if (elevation > 0.dp) shadow(elevation, shape, clip = false) else this
    val fill = when {
        dark -> Color(0xFF1E1E1E).copy(alpha = if (glass.easyRead) 0.92f else 0.8f)
        else -> Color.White.copy(alpha = if (glass.easyRead) 0.94f else 0.8f)
    }
    // Light catches the top edge of the glass and fades towards the bottom.
    val edge = if (dark) {
        Brush.verticalGradient(0f to Color.White.copy(alpha = 0.32f), 1f to Color.White.copy(alpha = 0.08f))
    } else {
        Brush.verticalGradient(0f to Color.White, 1f to Color.White.copy(alpha = 0.45f))
    }
    return lifted.clip(shape).background(fill).border(1.dp, edge, shape)
}

/** Settings in Glass: its cards turn frosted (milky glass with a bright edge) on a slightly greyer page. */
val LocalFrostedCards = staticCompositionLocalOf { false }

/** The page under frosted cards: a touch greyer than usual, so the milky cards stand out. */
internal fun frostedPage(c: SuiColors): Color = if (c.page.luminance() < 0.5f) Color(0xFF0E0E0E) else Color(0xFFEBEBE9)

/**
 * A round card: solid (with a hairline edge unless [classicEdge] is off), or frosted glass where
 * [LocalFrostedCards] is on.
 */
@Composable
internal fun Modifier.cardSurface(c: SuiColors, shape: Shape = SuiShape.card, classicEdge: Boolean = true): Modifier {
    if (!LocalFrostedCards.current) {
        val solid = clip(shape).background(c.card)
        return if (classicEdge) solid.border(1.dp, c.cardEdge, shape) else solid
    }
    val dark = c.page.luminance() < 0.5f
    val easy = LocalGlass.current.easyRead
    val fill = if (dark) Color.White.copy(alpha = if (easy) 0.1f else 0.07f) else Color.White.copy(alpha = if (easy) 0.85f else 0.62f)
    // Light catches the top edge and fades towards the bottom.
    val edge = Brush.verticalGradient(
        0f to Color.White.copy(alpha = if (dark) 0.22f else 1f),
        1f to Color.White.copy(alpha = if (dark) 0.05f else 0.5f),
    )
    val shade = Color.Black.copy(alpha = 0.2f)
    return shadow(4.dp, shape, ambientColor = shade, spotColor = shade).clip(shape).background(fill).border(1.dp, edge, shape)
}
