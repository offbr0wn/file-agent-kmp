package dev.fileagent.desktop.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/** The phone app's colours (SuiLight and SuiDark), under the names the desktop design uses. */
data class DeskColors(
    val page: Color,
    val card: Color,
    val tile: Color,
    val sidebar: Color,
    val sidebarOn: Color,
    val text: Color,
    val textSub: Color,
    val stroke: Color,
    val primary: Color,
    val onPrimary: Color,
    /** Peach chips: pictures, "New folder", the preview banner. */
    val chip: Color,
    val onChip: Color,
    /** The person's bubble and the Quick sort card. */
    val bubble: Color,
    val onBubble: Color,
    /** The round icon patch on [bubble]. */
    val bubblePatch: Color,
    /** The update card in the side list. */
    val notice: Color,
    val green: Color,
    val onGreen: Color,
    val blue: Color,
    val onBlue: Color,
    /** The black button on orange and peach. */
    val ink: Color,
    val onInk: Color,
    /** Small words on a plan's orange foot. White is too pale to read there. */
    val onFoot: Color,
)

val DeskLight = DeskColors(
    page = Color(0xFFF6F6F4), card = Color(0xFFFFFFFF), tile = Color(0xFFECECEA),
    sidebar = Color(0xFFECECEA), sidebarOn = Color(0xFFFFFFFF),
    text = Color(0xFF1A1A1A), textSub = Color(0xFF5C5C5C), stroke = Color(0xFFDEDEDC),
    primary = Color(0xFFD9570A), onPrimary = Color(0xFFFFFFFF),
    chip = Color(0xFFFFF0E6), onChip = Color(0xFF8A3207),
    bubble = Color(0xFFFFE6D5), onBubble = Color(0xFF5C2203), bubblePatch = Color(0xFFFFFFFF), notice = Color(0xFFFFE6D5),
    green = Color(0xFFE3F7EC), onGreen = Color(0xFF0B4627), blue = Color(0xFFEBF1FF), onBlue = Color(0xFF182F8B),
    ink = Color(0xFF1A1A1A), onInk = Color(0xFFFFFFFF), onFoot = Color(0xFF161616),
)

val DeskDark = DeskColors(
    page = Color(0xFF161616), card = Color(0xFF1C1C1C), tile = Color(0xFF262626),
    sidebar = Color(0xFF0F0F0F), sidebarOn = Color(0xFF222222),
    text = Color(0xFFF2F2F2), textSub = Color(0xFFB3B3B3), stroke = Color(0xFF2E2E2E),
    primary = Color(0xFFFF8A4C), onPrimary = Color(0xFF161616),
    chip = Color(0x24FF8A4C), onChip = Color(0xFFFFB184),
    bubble = Color(0xFFFF8A4C), onBubble = Color(0xFF161616), bubblePatch = Color(0x29000000), notice = Color(0xFF33231A),
    green = Color(0x1F1FC16B), onGreen = Color(0xFF3EE089), blue = Color(0x29476CFF), onBlue = Color(0xFF97BAFF),
    ink = Color(0xFF161616), onInk = Color(0xFFF2F2F2), onFoot = Color(0xFF161616),
)

private val LocalDeskColors = staticCompositionLocalOf { DeskLight }

object Desk {
    val colors: DeskColors
        @Composable @ReadOnlyComposable
        get() = LocalDeskColors.current
}

/** Text in the computer's own font: San Francisco on a Mac, Segoe UI on Windows. */
fun deskText(size: Int, weight: FontWeight = FontWeight.Normal, lineHeight: Int = (size * 1.4f).roundToInt()) =
    TextStyle(fontSize = size.sp, lineHeight = lineHeight.sp, fontWeight = weight)

@Composable
fun DeskTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val colors = if (dark) DeskDark else DeskLight
    val scheme = if (dark) {
        darkColorScheme(primary = colors.primary, onPrimary = colors.onPrimary, surface = colors.card, onSurface = colors.text)
    } else {
        lightColorScheme(primary = colors.primary, onPrimary = colors.onPrimary, surface = colors.card, onSurface = colors.text)
    }
    MaterialTheme(colorScheme = scheme) {
        CompositionLocalProvider(
            LocalDeskColors provides colors,
            LocalTextStyle provides deskText(13).copy(color = colors.text),
            LocalTextSelectionColors provides TextSelectionColors(colors.primary, colors.chip),
            content = content,
        )
    }
}
