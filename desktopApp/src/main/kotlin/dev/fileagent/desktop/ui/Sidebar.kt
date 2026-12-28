package dev.fileagent.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.fileagent.app.chat.ChatMeta
import dev.fileagent.desktop.data.Place
import dev.fileagent.desktop.data.PlaceKind
import dev.fileagent.desktop.files.FilesIntent
import dev.fileagent.desktop.files.FilesState
import dev.fileagent.desktop.res.Res
import dev.fileagent.desktop.res.chats
import dev.fileagent.desktop.res.drives
import dev.fileagent.desktop.res.folders
import dev.fileagent.desktop.res.settings
import org.jetbrains.compose.resources.stringResource

/** [top] is the room the Mac's window buttons sit in, and is empty on Windows. */
@Composable
fun Sidebar(
    state: FilesState,
    chats: List<ChatMeta>,
    openChat: String?,
    inSettings: Boolean,
    onIntent: (FilesIntent) -> Unit,
    onChat: (String) -> Unit,
    onSettings: () -> Unit,
    notice: @Composable () -> Unit = {},
    top: @Composable () -> Unit,
) {
    val open = state.path.substringBefore('/').takeUnless { inSettings }
    val (drives, folders) = state.places.partition { it.kind == PlaceKind.Drive }
    Column(Modifier.width(224.dp).fillMaxHeight().background(Desk.colors.sidebar)) {
        top()
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (folders.isNotEmpty()) GroupLabel(stringResource(Res.string.folders), Modifier.padding(10.dp, 14.dp, 10.dp, 4.dp))
            folders.forEach { PlaceRow(it, state.looseCounts[it.name], it.name == open, onIntent) }
            if (drives.isNotEmpty()) GroupLabel(stringResource(Res.string.drives), Modifier.padding(10.dp, 14.dp, 10.dp, 4.dp))
            drives.forEach { PlaceRow(it, state.looseCounts[it.name], it.name == open, onIntent) }
            if (chats.isNotEmpty()) GroupLabel(stringResource(Res.string.chats), Modifier.padding(10.dp, 14.dp, 10.dp, 4.dp))
            chats.forEach { chat -> ChatRow(chat, chat.id == openChat) { onChat(chat.id) } }
        }
        Column(Modifier.padding(10.dp, 8.dp, 10.dp, 12.dp)) {
            notice()
            NavRow(Icons.Settings, stringResource(Res.string.settings), on = inSettings, onClick = onSettings)
        }
    }
}

@Composable
private fun PlaceRow(place: Place, loose: Int?, on: Boolean, onIntent: (FilesIntent) -> Unit) = NavRow(
    icon = place.kind.icon(),
    label = place.name,
    count = loose?.takeIf { it > 0 }?.toString(),
    on = on,
    onClick = { onIntent(FilesIntent.Open(place.name)) },
)

@Composable
private fun ChatRow(chat: ChatMeta, on: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(if (on) Desk.colors.sidebarOn else Desk.colors.sidebar)
            .clickable(role = Role.Button, onClick = onClick).semantics { selected = on }.padding(horizontal = 10.dp, vertical = 7.dp),
    ) {
        Line(chatTitle(chat.title), deskText(13, FontWeight.Medium))
        Line(dayLabel(chat.updated), deskText(12), color = Desk.colors.textSub)
    }
}

@Composable
private fun NavRow(icon: ImageVector, label: String, count: String? = null, on: Boolean = false, onClick: () -> Unit) {
    val c = Desk.colors
    val shape = RoundedCornerShape(8.dp)
    Row(
        Modifier.fillMaxWidth().height(32.dp)
            .then(if (on) Modifier.border(1.dp, c.stroke, shape).background(c.sidebarOn, shape) else Modifier)
            .clip(shape).clickable(role = Role.Tab, onClick = onClick).semantics { selected = on }.padding(horizontal = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(17.dp), tint = if (on) c.primary else c.textSub)
        Line(label, deskText(13, if (on) FontWeight.SemiBold else FontWeight.Medium), Modifier.weight(1f))
        if (count != null) Line(count, deskText(12, FontWeight.Medium), color = c.textSub)
    }
}

fun PlaceKind.icon(): ImageVector = when (this) {
    PlaceKind.Downloads -> Icons.Download
    PlaceKind.Desktop -> Icons.Desktop
    PlaceKind.Documents -> Icons.Document
    PlaceKind.Pictures -> Icons.Image
    PlaceKind.Folder -> Icons.Folder
    PlaceKind.Drive -> Icons.Drive
}
