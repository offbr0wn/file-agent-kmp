package dev.fileagent.app.ui

import androidx.compose.ui.draw.shadow
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.fileagent.app.R
import dev.fileagent.app.AppFont
import dev.fileagent.app.ThemeMode

/** Semantic colours for the whole app (from the design system's tokens). */
data class SuiColors(
    val page: Color, // bg-weak-25
    val card: Color, // bg-white-0
    val tile: Color, // bg-weak-50
    val canvas: Color, // bg-canvas
    val recess: Color, // bg-recess
    val strong: Color, // bg-strong-950 (user bubble)
    val onStrong: Color, // text on strong / primary
    val primary: Color, // primary-base (main button)
    val brand: Color, // brand-base: small active marks only
    val brandLighter: Color,
    val brandDark: Color,
    val sidebar: Color,
    val sidebarItem: Color,
    val text: Color, // text-strong-950
    val textSub: Color, // text-sub-600
    val textSoft: Color, // text-soft-400
    val stroke: Color, // stroke-soft-200
    val accent: Color, // focus ring, links
    val successLighter: Color,
    val successDark: Color,
    val errorLighter: Color,
    val errorDark: Color,
    val infoLighter: Color,
    val infoDark: Color,
    /** Hairline round cards so they stand off the page (light only; dark separates by tone). */
    val cardEdge: Color,
    /** The chosen option in a segmented control. */
    val segmentOn: Color,
    /** The user's chat bubble and the home Quick sort card: soft peach in light, orange in dark. */
    val bubble: Color,
    /** Text on [bubble]. */
    val onBubble: Color,
)

// Light: white cards on a near-white page (2026-12-08, less grey). The page stays a touch off-white so it does not glare.
val SuiLight = SuiColors(
    page = Color(0xFFF6F6F4), card = Color(0xFFFFFFFF), tile = Color(0xFFECECEA),
    canvas = Color(0xFFF6F6F4), recess = Color(0xFFE6E6E4), strong = Color(0xFF1A1A1A),
    onStrong = Color(0xFFFFFFFF), primary = Color(0xFFD9570A), brand = Color(0xFFE5620F),
    brandLighter = Color(0xFFFFF0E6), brandDark = Color(0xFF8A3207), sidebar = Color(0xFFF6F6F4),
    sidebarItem = Color(0xFFFFFFFF), text = Color(0xFF1A1A1A), textSub = Color(0xFF5C5C5C),
    textSoft = Color(0xFF5E5E5E), stroke = Color(0xFFDEDEDC), accent = Color(0xFF335CFF),
    successLighter = Color(0xFFE3F7EC), successDark = Color(0xFF0B4627),
    errorLighter = Color(0xFFFFEBEC), errorDark = Color(0xFF8B1822),
    infoLighter = Color(0xFFEBF1FF), infoDark = Color(0xFF182F8B),
    cardEdge = Color(0xFFE2E2E0),
    segmentOn = Color(0xFFFFFFFF),
    bubble = Color(0xFFFFE6D5),
    onBubble = Color(0xFF5C2203),
)

// Dark uses plain neutral greys (no blue tint), as chosen for the app.
val SuiDark = SuiColors(
    page = Color(0xFF121212), card = Color(0xFF1C1C1C), tile = Color(0xFF262626),
    canvas = Color(0xFF161616), recess = Color(0xFF0D0D0D), strong = Color(0xFFF2F2F2),
    onStrong = Color(0xFF161616), primary = Color(0xFFFF8A4C), brand = Color(0xFFFF8A4C),
    brandLighter = Color(0x24FF8A4C), brandDark = Color(0xFFFFB184), sidebar = Color(0xFF0F0F0F),
    sidebarItem = Color(0xFF222222), text = Color(0xFFF2F2F2), textSub = Color(0xFFB3B3B3),
    textSoft = Color(0xFF909090), stroke = Color(0xFF2E2E2E), accent = Color(0xFF6B95FF),
    successLighter = Color(0x1A1FC16B), successDark = Color(0xFF3EE089),
    errorLighter = Color(0x29FB3748), errorDark = Color(0xFFFF6875),
    infoLighter = Color(0x29476CFF), infoDark = Color(0xFF97BAFF),
    cardEdge = Color.Transparent,
    segmentOn = Color(0xFF121212),
    bubble = Color(0xFFFF8A4C),
    onBubble = Color(0xFF161616),
)

val LocalSui = staticCompositionLocalOf { SuiLight }

/** Radii from the kit: controls 10, rows 12, cards 16, badges 4. */
object SuiShape {
    val control = RoundedCornerShape(12.dp)
    val row = RoundedCornerShape(12.dp)
    val card = RoundedCornerShape(24.dp)
    val badge = RoundedCornerShape(6.dp)
    val bubble = RoundedCornerShape(20.dp)
    val pill = RoundedCornerShape(50)
}

/** Manrope (bundled in res/font, SIL Open Font License). One of the fonts people can pick in Settings. */
val Manrope = FontFamily(
    Font(R.font.manrope_regular, FontWeight.Normal),
    Font(R.font.manrope_medium, FontWeight.Medium),
    Font(R.font.manrope_semibold, FontWeight.SemiBold),
    Font(R.font.manrope_bold, FontWeight.Bold),
    Font(R.font.manrope_extrabold, FontWeight.ExtraBold),
)

// The other picks, all bundled under the SIL Open Font License.
private val Inter = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
    Font(R.font.inter_extrabold, FontWeight.ExtraBold),
)

private val Nunito = FontFamily(
    Font(R.font.nunito_regular, FontWeight.Normal),
    Font(R.font.nunito_medium, FontWeight.Medium),
    Font(R.font.nunito_semibold, FontWeight.SemiBold),
    Font(R.font.nunito_bold, FontWeight.Bold),
    Font(R.font.nunito_extrabold, FontWeight.ExtraBold),
)

private val SpaceGrotesk = FontFamily(
    Font(R.font.spacegrotesk_regular, FontWeight.Normal),
    Font(R.font.spacegrotesk_medium, FontWeight.Medium),
    Font(R.font.spacegrotesk_semibold, FontWeight.SemiBold),
    Font(R.font.spacegrotesk_bold, FontWeight.Bold),
)

private val Atkinson = FontFamily(
    Font(R.font.atkinson_regular, FontWeight.Normal),
    Font(R.font.atkinson_bold, FontWeight.Bold),
)

/** The typeface for a Settings font choice. Original is the phone's own font. */
val AppFont.family: FontFamily
    get() = when (this) {
        AppFont.Original -> FontFamily.Default
        AppFont.Manrope -> Manrope
        AppFont.Inter -> Inter
        AppFont.Nunito -> Nunito
        AppFont.SpaceGrotesk -> SpaceGrotesk
        AppFont.Atkinson -> Atkinson
    }

/** The font picked in Settings, set by [SuiTheme]. Every [SuiType] style uses it. */
val LocalAppFont = staticCompositionLocalOf<FontFamily> { FontFamily.Default }

/** Material's own text styles (dialogs, text fields, menus) in the picked font too. */
private fun typographyIn(family: FontFamily) = Typography().run {
    fun TextStyle.m() = copy(fontFamily = family)
    copy(
        displayLarge = displayLarge.m(), displayMedium = displayMedium.m(), displaySmall = displaySmall.m(),
        headlineLarge = headlineLarge.m(), headlineMedium = headlineMedium.m(), headlineSmall = headlineSmall.m(),
        titleLarge = titleLarge.m(), titleMedium = titleMedium.m(), titleSmall = titleSmall.m(),
        bodyLarge = bodyLarge.m(), bodyMedium = bodyMedium.m(), bodySmall = bodySmall.m(),
        labelLarge = labelLarge.m(), labelMedium = labelMedium.m(), labelSmall = labelSmall.m(),
    )
}

/**
 * Type scale, kept roomy for easy reading. Nothing the user reads is under 14sp,
 * and body lines get 24sp of height. Each style uses the font picked in Settings.
 */
object SuiType {
    /** The picked font, for one-off TextStyles. */
    val family: FontFamily
        @Composable @ReadOnlyComposable
        get() = LocalAppFont.current

    val display: TextStyle
        @Composable @ReadOnlyComposable
        get() = TextStyle(fontFamily = family, fontSize = 28.sp, lineHeight = 36.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.4).sp)
    val title: TextStyle
        @Composable @ReadOnlyComposable
        get() = TextStyle(fontFamily = family, fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp)
    val label: TextStyle
        @Composable @ReadOnlyComposable
        get() = TextStyle(fontFamily = family, fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium)
    val labelSm: TextStyle
        @Composable @ReadOnlyComposable
        get() = TextStyle(fontFamily = family, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium)
    val body: TextStyle
        @Composable @ReadOnlyComposable
        get() = TextStyle(fontFamily = family, fontSize = 16.sp, lineHeight = 24.sp)
    val bodySm: TextStyle
        @Composable @ReadOnlyComposable
        get() = TextStyle(fontFamily = family, fontSize = 14.sp, lineHeight = 20.sp)
    val sub: TextStyle
        @Composable @ReadOnlyComposable
        get() = TextStyle(fontFamily = family, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium)
    val mono = TextStyle(fontSize = 13.sp, lineHeight = 20.sp, fontFamily = FontFamily.Monospace)
}

/** The Text size picked in Settings (1, 1.15 or 1.3), set by [SuiTheme]. */
val LocalTextScale = staticCompositionLocalOf { 1f }

/**
 * How much bigger text is than normal: the phone's text size times the app's own Text size,
 * kept to what the screens can hold with room to breathe. At most 1.6x on most phones, and
 * 1.35x on small phones (under 360dp wide), where bigger text cut words off and crowded rows. Big headings already grow less than
 * body text (Android's own curve), so these caps mostly hold body text and buttons.
 */
internal fun fitTextScale(phone: Float, app: Float, widthDp: Int): Float {
    val wanted = phone * app
    val cap = if (widthDp in 1 until SMALL_PHONE_DP) SMALL_PHONE_MAX_SCALE else MAX_TEXT_SCALE
    return wanted.coerceAtMost(cap)
}

internal const val SMALL_PHONE_DP = 360
internal const val SMALL_PHONE_MAX_SCALE = 1.35f
internal const val MAX_TEXT_SCALE = 1.6f

/** Above this text size, crowded rows stack their parts instead of squeezing them side by side. */
internal const val BIG_TEXT_SCALE = 1.25f

/**
 * Applies [fitTextScale] to [content]. [SuiTheme] does it for the whole app. Sheets and dialogs
 * open in their own window, which starts again from the phone's text size, so they call it too.
 * Safe to nest: it always starts from the phone's own setting.
 */
@Composable
fun FitTextSize(content: @Composable () -> Unit) {
    val config = LocalConfiguration.current
    val d = LocalDensity.current
    val scale = fitTextScale(config.fontScale, LocalTextScale.current, config.screenWidthDp)
    val density = remember(d.density, scale) { Density(d.density, scale) }
    CompositionLocalProvider(LocalDensity provides density, content = content)
}

/**
 * A gap that grows with big text: at 1.6x text it is about 1.45x, so rows and cards do not
 * look squeezed. Normal text size leaves it as it is. Screen edges and card padding stay put,
 * so the words keep their width.
 */
val Dp.roomy: Dp
    @Composable @ReadOnlyComposable
    get() {
        val text = LocalDensity.current.fontScale
        return if (text <= 1f) this else this * (1f + (text - 1f) * ROOMY_SHARE)
    }

/** How much of the extra text size the gaps take on. */
internal const val ROOMY_SHARE = 0.75f

/** One spacing scale for every screen: 8pt grid. */
object SuiSpace {
    val page = 20.dp // screen edge
    val pad = 16.dp // card padding

    // The gaps between things grow with big text, so rows keep room to breathe (see [roomy]).
    // Buttons keep their size: wider buttons would take room from the words beside them.
    val section: Dp // between sections
        @Composable @ReadOnlyComposable
        get() = 24.dp.roomy
    val inner: Dp // inside a section, between rows and chips
        @Composable @ReadOnlyComposable
        get() = 12.dp.roomy
    val row: Dp // list row height
        @Composable @ReadOnlyComposable
        get() = 56.dp.roomy
    val tap: Dp // button height
        @Composable @ReadOnlyComposable
        get() = 48.dp
    val tapSm: Dp // small button height
        @Composable @ReadOnlyComposable
        get() = 40.dp

    /** Between a row's title and its grey line: none at normal size, about 5dp with big text. */
    val lineGap: Dp
        @Composable @ReadOnlyComposable
        get() = (8f * (LocalDensity.current.fontScale - 1f)).coerceAtLeast(0f).dp

    /** Widest the pages get: on a tablet or a phone turned sideways they sit in the middle. Same as the sheets. */
    val content = 640.dp
}

/** Whether the app is dark right now: people can follow the phone, or force light or dark. */
@Composable
fun ThemeMode.isDark(): Boolean = when (this) {
    ThemeMode.Light -> false
    ThemeMode.Dark -> true
    ThemeMode.System -> isSystemInDarkTheme()
}

@Composable
fun SuiTheme(
    mode: ThemeMode = ThemeMode.System,
    font: AppFont = AppFont.Original,
    glass: GlassLook = GlassLook(),
    textScale: Float = 1f,
    content: @Composable () -> Unit,
) {
    val dark = mode.isDark()
    val c = if (dark) SuiDark else SuiLight
    // Material parts (switches, checkboxes, text fields) follow the kit: black primary, grey surfaces.
    val scheme = if (dark) {
        darkColorScheme(
            primary = c.primary, onPrimary = c.onStrong, background = c.canvas, surface = c.card,
            onSurface = c.text, onSurfaceVariant = c.textSub, outline = c.stroke, outlineVariant = c.stroke,
            surfaceVariant = c.tile, error = c.errorDark, secondaryContainer = c.tile,
        )
    } else {
        lightColorScheme(
            primary = c.primary, onPrimary = c.onStrong, background = c.canvas, surface = c.card,
            onSurface = c.text, onSurfaceVariant = c.textSub, outline = c.stroke, outlineVariant = c.stroke,
            surfaceVariant = c.tile, error = c.errorDark, secondaryContainer = c.tile,
        )
    }
    val family = font.family
    val typography = remember(family) { typographyIn(family) }
    CompositionLocalProvider(LocalSui provides c, LocalAppFont provides family, LocalGlass provides glass, LocalTextScale provides textScale) {
        MaterialTheme(colorScheme = scheme, typography = typography) { FitTextSize(content) }
    }
}
