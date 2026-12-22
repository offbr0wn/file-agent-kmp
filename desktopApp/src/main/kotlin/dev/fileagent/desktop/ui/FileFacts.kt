package dev.fileagent.desktop.ui

import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** Name, size and date, lined up the same way in the file list and the preview. */
@Composable
fun RowScope.FileFacts(name: String, size: String, changed: String) {
    val numbers = deskText(13).copy(fontFeatureSettings = "tnum")
    Line(name, deskText(13, FontWeight.Medium), Modifier.weight(1f))
    Line(size, numbers, Modifier.width(80.dp), Desk.colors.textSub, TextAlign.End)
    Line(changed, numbers, Modifier.width(96.dp), Desk.colors.textSub, TextAlign.End)
}
