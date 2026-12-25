package dev.fileagent.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.fileagent.agent.BIN_FOLDER

/** A chat is named after its first [TITLE_LENGTH] letters: the dots say that there was more. */
fun chatTitle(title: String) = if (title.length < TITLE_LENGTH) title else title.trimEnd() + "…"

private const val TITLE_LENGTH = 40

/** One line of text that ends in "…" when it doesn't fit. */
@Composable
fun Line(text: String, style: TextStyle, modifier: Modifier = Modifier, color: Color = Desk.colors.text, align: TextAlign? = null) =
    Text(text, modifier, color = color, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = align)

@Composable
fun IconButton(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Box(
        modifier.size(32.dp).clip(RoundedCornerShape(8.dp)).clickable(enabled, role = Role.Button, onClick = onClick)
            .alpha(if (enabled) 1f else 0.35f),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, Modifier.size(18.dp), tint = Desk.colors.textSub) }
}

@Composable
fun PillButton(
    label: String,
    onClick: () -> Unit,
    background: Color,
    foreground: Color,
    modifier: Modifier = Modifier,
    height: Dp = 36.dp,
    style: TextStyle = deskText(14, FontWeight.SemiBold),
    enabled: Boolean = true,
    hint: String? = null,
) {
    Row(
        modifier.height(height).alpha(if (enabled) 1f else 0.45f).clip(CircleShape).background(background)
            .clickable(enabled, role = Role.Button, onClick = onClick).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Line(label, style, color = foreground)
        if (hint != null) Line(hint, style.copy(fontWeight = FontWeight.Medium), color = foreground.copy(alpha = 0.8f))
    }
}

/** A word that is a button, such as "Undo" or "Not now". */
@Composable
fun WordButton(label: String, onClick: () -> Unit, color: Color, icon: ImageVector? = null, modifier: Modifier = Modifier) {
    Row(
        modifier.clip(
            RoundedCornerShape(8.dp),
        ).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(16.dp), tint = color)
        Line(label, deskText(if (icon == null) 13 else 14, FontWeight.Bold), color = color)
    }
}

/** The round orange tick. Empty ring when off. */
@Composable
fun Tick(on: Boolean, size: Dp) {
    val c = Desk.colors
    if (on) {
        Box(Modifier.size(size).background(c.primary, CircleShape), contentAlignment = Alignment.Center) {
            Icon(Icons.Tick, null, Modifier.size(size - 7.dp), tint = c.onPrimary)
        }
    } else {
        Box(Modifier.size(size).border(1.5.dp, c.textSub, CircleShape))
    }
}

/** The tick of a whole group. A dash when only some of it is ticked. */
@Composable
fun GroupTick(state: ToggleableState, size: Dp) {
    if (state != ToggleableState.Indeterminate) return Tick(state == ToggleableState.On, size)
    Box(Modifier.size(size).background(Desk.colors.primary, CircleShape), contentAlignment = Alignment.Center) {
        Box(Modifier.size(8.dp, 2.5.dp).background(Desk.colors.onPrimary, CircleShape))
    }
}

fun groupTick(picked: Int, files: Int): ToggleableState = when (picked) {
    0 -> ToggleableState.Off
    files -> ToggleableState.On
    else -> ToggleableState.Indeterminate
}

fun isBin(folder: String): Boolean = folder.substringAfterLast('/') == BIN_FOLDER

@Composable
fun BinTile(size: Dp) = IconTile(Icons.Bin, Desk.colors.tile, Desk.colors.textSub, size)

/** An icon on a small coloured tile. */
@Composable
fun IconTile(icon: ImageVector, background: Color, foreground: Color, size: Dp) {
    Box(Modifier.size(size).background(background, RoundedCornerShape(7.dp)), contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(size - 10.dp), tint = foreground)
    }
}

@Composable
fun FolderTile(size: Dp) = IconTile(Icons.Folder, Desk.colors.chip, Desk.colors.onChip, size)

@Composable
fun FileTile(kind: FileKind, size: Dp) {
    val c = Desk.colors
    when (kind) {
        FileKind.Images -> IconTile(Icons.Image, c.chip, c.onChip, size)
        FileKind.Documents -> IconTile(Icons.Document, c.green, c.onGreen, size)
        FileKind.Videos -> IconTile(Icons.Video, c.blue, c.onBlue, size)
        FileKind.Archives -> IconTile(Icons.Archive, c.tile, c.textSub, size)
        FileKind.Installers -> IconTile(Icons.Download, c.tile, c.textSub, size)
        FileKind.Other -> IconTile(Icons.Document, c.tile, c.textSub, size)
    }
}

/** The small grey heading above a group. */
@Composable
fun GroupLabel(text: String, modifier: Modifier = Modifier) = Line(text, deskText(12, FontWeight.SemiBold), modifier, Desk.colors.textSub)

/** A hairline along the bottom of a bar. */
@Composable
fun Hairline() = Box(Modifier.fillMaxWidth().height(1.dp).background(Desk.colors.stroke))
