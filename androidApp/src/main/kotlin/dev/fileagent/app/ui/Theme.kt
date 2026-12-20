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

@Composable
fun SuiTheme(
    mode: ThemeMode = ThemeMode.System,
    font: AppFont = AppFont.Original,
    glass: GlassLook = GlassLook(),
    textScale: Float = 1f,
    content: @Composable () -> Unit,
) {
    // The user can follow the phone, or force light or dark.
    val dark = when (mode) {
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
        ThemeMode.System -> isSystemInDarkTheme()
    }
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

enum class SuiButtonKind { Primary, Secondary, Ghost }

/** sui-btn: one Primary per view, the rest Secondary or Ghost. Labels are verbs. */
@Composable
fun SuiButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: SuiButtonKind = SuiButtonKind.Secondary,
    enabled: Boolean = true,
) {
    val c = LocalSui.current
    val (bg, fg) = when (kind) {
        SuiButtonKind.Primary -> c.primary to c.onStrong
        SuiButtonKind.Secondary -> c.card to c.text
        SuiButtonKind.Ghost -> Color.Transparent to c.textSub
    }
    var m = modifier
    if (kind == SuiButtonKind.Primary && enabled) m = m.shadow(2.dp, SuiShape.control)
    m = m.clip(SuiShape.control).background(if (enabled) bg else c.tile)
    if (kind == SuiButtonKind.Secondary) m = m.border(1.dp, c.stroke, SuiShape.control)
    Box(
        m.clickable(enabled = enabled, onClick = onClick).padding(horizontal = 14.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = SuiType.label, color = if (enabled) fg else c.textSoft)
    }
}

enum class BadgeTone { Soft, Success, Error, Info, Highlight }

/** sui-badge: tiny uppercase word. Status is always a word, never colour alone. */
@Composable
fun SuiBadge(text: String, tone: BadgeTone = BadgeTone.Soft) {
    val c = LocalSui.current
    val (bg, fg) = when (tone) {
        BadgeTone.Soft -> c.tile to c.textSub
        BadgeTone.Success -> c.successLighter to c.successDark
        BadgeTone.Error -> c.errorLighter to c.errorDark
        BadgeTone.Info -> c.infoLighter to c.infoDark
        BadgeTone.Highlight -> c.brandLighter to c.brandDark
    }
    Box(Modifier.clip(SuiShape.badge).background(bg).padding(horizontal = 6.dp, vertical = 2.dp)) {
        Text(text.uppercase(), style = SuiType.sub, color = fg)
    }
}

enum class SuiIconKind {
    Menu,
    Plus,
    Send,
    Close,
    Settings,
    Chat,
    Folder,
    Back,
    Trash,
    Chevron,
    Check,
    Phone,
    Server,
    Edit,
    Image,
    Doc,
    Video,
    Box,
    Speaker,
    Bolt,
    Lock,
    Undo,
}

/** Line icons: 20 unit grid, 1.6 stroke, round caps, current colour. */
@Composable
fun SuiIcon(kind: SuiIconKind, tint: Color, iconSize: Dp = 20.dp) {
    Canvas(Modifier.size(iconSize)) {
        val u = size.width / 20f
        val w = 1.6.dp.toPx()
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
            drawLine(tint, Offset(x1 * u, y1 * u), Offset(x2 * u, y2 * u), strokeWidth = w, cap = StrokeCap.Round)
        val stroke = Stroke(width = w, cap = StrokeCap.Round)
        when (kind) {
            SuiIconKind.Menu -> {
                line(3f, 6f, 17f, 6f)
                line(3f, 10f, 17f, 10f)
                line(3f, 14f, 12f, 14f)
            }
            SuiIconKind.Plus -> {
                line(10f, 4f, 10f, 16f)
                line(4f, 10f, 16f, 10f)
            }
            SuiIconKind.Send -> {
                line(10f, 16f, 10f, 4f)
                line(5f, 9f, 10f, 4f)
                line(15f, 9f, 10f, 4f)
            }
            SuiIconKind.Close -> {
                line(5f, 5f, 15f, 15f)
                line(15f, 5f, 5f, 15f)
            }
            SuiIconKind.Back -> {
                line(16f, 10f, 4f, 10f)
                line(9f, 5f, 4f, 10f)
                line(9f, 15f, 4f, 10f)
            }
            SuiIconKind.Chevron -> {
                line(7f, 8f, 10f, 11f)
                line(13f, 8f, 10f, 11f)
            }
            SuiIconKind.Settings -> {
                drawCircle(tint, radius = 2.6f * u, style = stroke)
                drawCircle(tint, radius = 6.6f * u, style = stroke)
            }
            SuiIconKind.Chat -> {
                drawRoundRect(
                    tint,
                    topLeft = Offset(3f * u, 4f * u),
                    size = androidx.compose.ui.geometry.Size(14f * u, 10f * u),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(3f * u),
                    style = stroke,
                )
                line(7f, 14f, 6f, 17f)
            }
            SuiIconKind.Folder -> {
                line(3f, 6f, 8f, 6f)
                line(8f, 6f, 10f, 8f)
                line(10f, 8f, 17f, 8f)
                line(17f, 8f, 17f, 15f)
                line(17f, 15f, 3f, 15f)
                line(3f, 15f, 3f, 6f)
            }
            SuiIconKind.Speaker -> {
                line(3f, 8f, 6f, 8f)
                line(6f, 8f, 10f, 4f)
                line(10f, 4f, 10f, 16f)
                line(10f, 16f, 6f, 12f)
                line(6f, 12f, 3f, 12f)
                line(3f, 12f, 3f, 8f)
                line(13f, 7.5f, 14f, 10f)
                line(14f, 10f, 13f, 12.5f)
                line(15.5f, 5.5f, 17f, 10f)
                line(17f, 10f, 15.5f, 14.5f)
            }
            SuiIconKind.Bolt -> {
                line(11f, 2.5f, 5f, 11f)
                line(5f, 11f, 10f, 11f)
                line(10f, 11f, 9f, 17.5f)
                line(9f, 17.5f, 15f, 9f)
                line(15f, 9f, 10f, 9f)
                line(10f, 9f, 11f, 2.5f)
            }
            SuiIconKind.Lock -> {
                drawRoundRect(
                    tint,
                    topLeft = Offset(4.5f * u, 9f * u),
                    size = androidx.compose.ui.geometry.Size(11f * u, 8f * u),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(2f * u),
                    style = stroke,
                )
                line(7f, 9f, 7f, 6.5f)
                line(13f, 9f, 13f, 6.5f)
                drawArc(
                    tint,
                    180f,
                    180f,
                    false,
                    topLeft = Offset(7f * u, 3.5f * u),
                    size = androidx.compose.ui.geometry.Size(6f * u, 6f * u),
                    style = stroke,
                )
            }
            SuiIconKind.Undo -> {
                line(4f, 8f, 13f, 8f)
                line(4f, 8f, 7f, 5f)
                line(4f, 8f, 7f, 11f)
                drawArc(
                    tint,
                    -90f,
                    180f,
                    false,
                    topLeft = Offset(9f * u, 8f * u),
                    size = androidx.compose.ui.geometry.Size(8f * u, 8f * u),
                    style = stroke,
                )
                line(13f, 16f, 8f, 16f)
            }
            SuiIconKind.Image -> {
                drawRoundRect(
                    tint,
                    topLeft = Offset(3f * u, 4f * u),
                    size = androidx.compose.ui.geometry.Size(14f * u, 12f * u),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(2f * u),
                    style = stroke,
                )
                line(3f, 13f, 7f, 9f)
                line(7f, 9f, 11f, 13f)
                line(11f, 13f, 13f, 11f)
                line(13f, 11f, 17f, 15f)
            }
            SuiIconKind.Doc -> {
                line(5f, 3f, 12f, 3f)
                line(12f, 3f, 15f, 6f)
                line(15f, 6f, 15f, 17f)
                line(15f, 17f, 5f, 17f)
                line(5f, 17f, 5f, 3f)
                line(8f, 10f, 12f, 10f)
                line(8f, 13f, 12f, 13f)
            }
            SuiIconKind.Video -> {
                drawRoundRect(
                    tint,
                    topLeft = Offset(3f * u, 5f * u),
                    size = androidx.compose.ui.geometry.Size(14f * u, 10f * u),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(2f * u),
                    style = stroke,
                )
                line(9f, 8f, 12f, 10f)
                line(12f, 10f, 9f, 12f)
                line(9f, 12f, 9f, 8f)
            }
            SuiIconKind.Box -> {
                drawRoundRect(
                    tint,
                    topLeft = Offset(4f * u, 3f * u),
                    size = androidx.compose.ui.geometry.Size(12f * u, 14f * u),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(2f * u),
                    style = stroke,
                )
                line(10f, 3f, 10f, 11f)
            }
            SuiIconKind.Check -> {
                line(4.5f, 10.5f, 8.5f, 14.5f)
                line(8.5f, 14.5f, 15.5f, 6f)
            }
            SuiIconKind.Phone -> {
                drawRoundRect(
                    tint,
                    topLeft = Offset(6f * u, 3f * u),
                    size = androidx.compose.ui.geometry.Size(8f * u, 14f * u),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(2f * u),
                    style = stroke,
                )
                line(9f, 14.5f, 11f, 14.5f)
            }
            SuiIconKind.Server -> {
                drawRoundRect(
                    tint,
                    topLeft = Offset(3.5f * u, 4f * u),
                    size = androidx.compose.ui.geometry.Size(13f * u, 5f * u),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(1.5f * u),
                    style = stroke,
                )
                drawRoundRect(
                    tint,
                    topLeft = Offset(3.5f * u, 11f * u),
                    size = androidx.compose.ui.geometry.Size(13f * u, 5f * u),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(1.5f * u),
                    style = stroke,
                )
                line(6.5f, 6.5f, 7f, 6.5f)
                line(6.5f, 13.5f, 7f, 13.5f)
            }
            SuiIconKind.Edit -> {
                line(4f, 16f, 7f, 15.5f)
                line(7f, 15.5f, 15.5f, 7f)
                line(15.5f, 7f, 13f, 4.5f)
                line(13f, 4.5f, 4.5f, 13f)
                line(4.5f, 13f, 4f, 16f)
            }
            SuiIconKind.Trash -> {
                line(4f, 6f, 16f, 6f)
                line(8f, 6f, 8f, 4f)
                line(8f, 4f, 12f, 4f)
                line(12f, 4f, 12f, 6f)
                line(6f, 6f, 7f, 16f)
                line(7f, 16f, 13f, 16f)
                line(13f, 16f, 14f, 6f)
            }
        }
    }
}

/** 36dp icon button. Primary = the send button. */
@Composable
fun SuiIconButton(kind: SuiIconKind, onClick: () -> Unit, label: String, primary: Boolean = false, enabled: Boolean = true) {
    val c = LocalSui.current
    val bg = when {
        !enabled && primary -> c.tile
        primary -> c.primary
        else -> Color.Transparent
    }
    val tint = when {
        !enabled -> c.textSoft
        primary -> c.onStrong
        else -> c.textSub
    }
    Box(
        Modifier.size(36.dp).clip(SuiShape.control).background(bg)
            .clickable(enabled = enabled, onClickLabel = label, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { SuiIcon(kind, tint) }
}

/**
 * Rounded pill button used across the redesign. Primary = light on dark (the one main action),
 * Danger = soft red for destructive actions, otherwise outlined.
 */
@Composable
fun PillButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    primary: Boolean = false,
    danger: Boolean = false,
    small: Boolean = false,
    enabled: Boolean = true,
    /**
     * This button's action is running: it keeps its colours, shows a spinner and can't be tapped
     * again. Pass the "doing" label (Backing up…) as [label] meanwhile.
     */
    loading: Boolean = false,
) {
    val c = LocalSui.current
    val tappable = enabled && !loading
    val bg = when {
        !enabled && !loading -> c.tile
        primary -> c.primary
        danger -> c.errorLighter
        else -> Color.Transparent
    }
    val fg = when {
        !enabled && !loading -> c.textSoft
        primary -> c.onStrong
        danger -> c.errorDark
        else -> c.text
    }
    // Colours fade rather than snap when a button turns on, off or starts working.
    val bgShown by animateColorAsState(bg, tween(SuiMotion.FADE), label = "pillBg")
    val fgShown by animateColorAsState(fg, tween(SuiMotion.FADE), label = "pillFg")
    val interaction = remember { MutableInteractionSource() }
    var m = modifier.pressScale(interaction).heightIn(min = if (small) SuiSpace.tapSm else SuiSpace.tap).clip(SuiShape.pill)
        .background(bgShown)
    if (!primary && !danger && (enabled || loading)) m = m.border(1.dp, c.stroke, SuiShape.pill)
    Row(
        m.clickable(interaction, LocalIndication.current, enabled = tappable, onClick = onClick)
            .padding(horizontal = if (small) 16.dp else 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (loading) {
            Spinner(fgShown, 16.dp)
            Spacer(Modifier.width(8.dp))
        } else if (icon != null) {
            Icon(icon, contentDescription = null, tint = fgShown, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        // One line, always: a label that does not fit shrinks a little rather than wrapping.
        FitText(
            label,
            color = fgShown,
            style = if (small) {
                SuiType.labelSm
            } else {
                SuiType.label.copy(
                    fontWeight = if (primary) FontWeight.SemiBold else FontWeight.Medium,
                )
            },
        )
    }
}

/** 40dp soft tile holding a Material icon, for list rows. */
@Composable
fun IconTile(icon: ImageVector, tint: Color? = null, bg: Color? = null, size: Dp = 40.dp) {
    val c = LocalSui.current
    Box(
        Modifier.size(size).clip(SuiShape.row).background(bg ?: c.tile),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = null, tint = tint ?: c.textSub, modifier = Modifier.size(size * 0.5f)) }
}

/** Round tick used in lists: filled when on, outlined when off. */
@Composable
fun RoundTick(on: Boolean, some: Boolean = false) {
    val c = LocalSui.current
    // Screen readers say "ticked" or "not ticked" with the row it sits in.
    val state = stringResource(
        when {
            on -> R.string.a11y_ticked
            some -> R.string.a11y_some_ticked
            else -> R.string.a11y_not_ticked
        },
    )
    Box(
        Modifier.semantics { stateDescription = state }.tickPop(on).size(28.dp).clip(CircleShape)
            .background(if (on) c.primary else Color.Transparent)
            // Unticked ring uses textSoft, not stroke: stroke is under 1.5:1 on cards (WCAG 1.4.11 wants 3:1).
            .border(1.5.dp, if (on || some) c.primary else c.textSoft, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (on) {
            Icon(Icons.Rounded.Check, contentDescription = null, tint = c.onStrong, modifier = Modifier.size(16.dp))
        } else if (some) {
            Box(Modifier.size(width = 12.dp, height = 2.dp).background(c.primary))
        }
    }
}

/** Round choice used when only one item can be picked: a ring, with a dot when picked. */
@Composable
fun RoundRadio(on: Boolean) {
    val c = LocalSui.current
    val state = stringResource(if (on) R.string.a11y_chosen else R.string.a11y_not_chosen)
    Box(
        Modifier.semantics { stateDescription = state }.size(28.dp).clip(CircleShape).border(1.5.dp, if (on) c.primary else c.textSoft, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (on) Box(Modifier.tickPop(true).size(14.dp).clip(CircleShape).background(c.primary))
    }
}

/** A grouped list card: rows separated by hairlines inset past the icon. */
@Composable
fun ListCard(content: @Composable ColumnScope.() -> Unit) {
    val c = LocalSui.current
    Column(Modifier.fillMaxWidth().cardSurface(c), content = content)
}

@Composable
fun ListDivider(inset: Dp = SuiSpace.pad + 40.dp + SuiSpace.inner) {
    val c = LocalSui.current
    Box(Modifier.fillMaxWidth().padding(start = inset).height(1.dp).background(c.stroke))
}

/** One list row: leading tile, title, optional meta, trailing content. 56dp minimum. */
@Composable
fun ListRow(
    title: String,
    meta: String? = null,
    leading: @Composable () -> Unit,
    onClick: (() -> Unit)? = null,
    trailing: @Composable () -> Unit = {},
) {
    val c = LocalSui.current
    var m = Modifier.fillMaxWidth().heightIn(min = SuiSpace.row)
    if (onClick != null) m = m.clickable(onClick = onClick)
    Row(
        m.padding(horizontal = SuiSpace.pad, vertical = SuiSpace.inner),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading()
        Spacer(Modifier.width(SuiSpace.inner))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(SuiSpace.lineGap)) {
            // Two lines before cutting, so small phones and big text keep the whole line.
            Text(title, style = SuiType.label, color = c.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (meta != null) Text(meta, style = SuiType.bodySm, color = c.textSoft, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(SuiSpace.inner))
        trailing()
    }
}

/** Small grey section heading above a card. */
@Composable
fun SectionLabel(text: String) {
    val c = LocalSui.current
    Text(
        text.uppercase(),
        style = TextStyle(fontFamily = SuiType.family, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp),
        color = c.textSoft,
        modifier = Modifier.padding(start = 4.dp, bottom = SuiSpace.inner),
    )
}

// ---- the bold look: big headline, orange panel, dark button ---------------------------------

/** Dark ink used on the orange panels. */
val Ink = Color(0xFF161616)

/** A big two-line headline; the second line is orange. */
@Composable
fun BoldHeadline(first: String, accent: String, size: Int = 40, modifier: Modifier = Modifier) {
    val c = LocalSui.current
    Text(
        androidx.compose.ui.text.buildAnnotatedString {
            append(first)
            if (accent.isNotEmpty()) {
                append("\n")
                pushStyle(androidx.compose.ui.text.SpanStyle(color = c.primary))
                append(accent)
                pop()
            }
        },
        style = TextStyle(
            fontFamily = SuiType.family,
            fontSize = size.sp,
            lineHeight = (size + 4).sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = (-size / 30f).sp,
        ),
        color = c.text,
        modifier = modifier,
    )
}

/** The orange panel that holds a screen's one important action. Text on it is [Ink]. */
@Composable
fun OrangePanel(
    modifier: Modifier = Modifier,
    shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(28.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = LocalSui.current
    Column(
        modifier.fillMaxWidth().clip(shape).background(c.primary).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        content = content,
    )
}

/** The dark pill button that sits on an orange panel. */
@Composable
fun InkButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    arrow: Boolean = true,
    icon: ImageVector? = null,
) {
    Row(
        modifier.fillMaxWidth().height(56.dp).clip(SuiShape.pill).background(if (enabled) Ink else Ink.copy(alpha = 0.35f))
            .clickable(enabled = enabled, onClickLabel = text, onClick = onClick).padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
        }
        FitText(text, style = SuiType.label.copy(fontSize = 17.sp, fontWeight = FontWeight.SemiBold), color = Color.White)
        if (arrow && icon == null) {
            Spacer(Modifier.width(10.dp))
            Icon(Icons.Rounded.ArrowForward, null, tint = Color.White, modifier = Modifier.size(20.dp))
        }
    }
}

/** Quiet text button on an orange panel. */
@Composable
fun InkTextButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier.height(SuiSpace.tap).clip(SuiShape.pill).clickable(onClick = onClick).padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = SuiType.labelSm.copy(fontWeight = FontWeight.SemiBold), color = Ink)
    }
}

/**
 * One line of text that shrinks (down to 11sp) instead of cutting off when it does not fit,
 * e.g. a button label on a small phone with big system text. At normal sizes it is plain text.
 */
@Composable
fun FitText(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    maxLines: Int = 1,
    minFontSize: androidx.compose.ui.unit.TextUnit = 11.sp,
) {
    BasicText(
        text,
        modifier = modifier,
        style = style.copy(color = color),
        maxLines = maxLines,
        softWrap = maxLines > 1,
        overflow = TextOverflow.Ellipsis,
        autoSize = TextAutoSize.StepBased(minFontSize = minFontSize, maxFontSize = style.fontSize, stepSize = 0.5.sp),
    )
}
