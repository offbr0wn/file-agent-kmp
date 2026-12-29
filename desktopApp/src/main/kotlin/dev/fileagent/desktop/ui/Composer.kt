package dev.fileagent.desktop.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.fileagent.app.Provider
import dev.fileagent.desktop.chat.ChatIntent
import dev.fileagent.desktop.chat.ChatState
import dev.fileagent.desktop.res.Res
import dev.fileagent.desktop.res.add_picture
import dev.fileagent.desktop.res.ask_about_these
import dev.fileagent.desktop.res.change_the_plan
import dev.fileagent.desktop.res.computer
import dev.fileagent.desktop.res.folders_for_chat
import dev.fileagent.desktop.res.n_left
import dev.fileagent.desktop.res.picture_problem
import dev.fileagent.desktop.res.remove_picture
import dev.fileagent.desktop.res.send
import dev.fileagent.desktop.res.stop
import dev.fileagent.desktop.res.who_answers_here
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource
import java.io.File
import org.jetbrains.skia.Image as SkiaImage

/**
 * The message box at the bottom of the chat. [planning] is true while a plan waits for a yes.
 * [paused] is true while Quick sort moves files. [menuOpen] is the "Who answers" list above it.
 */
@Composable
fun Composer(
    state: ChatState,
    planning: Boolean,
    paused: Boolean,
    menuOpen: Boolean,
    onMenu: () -> Unit,
    onSend: (String) -> Unit,
    onIntent: (ChatIntent) -> Unit,
) {
    val c = Desk.colors
    var text by remember { mutableStateOf("") }
    val canSend = (text.isNotBlank() || state.pictures.isNotEmpty()) &&
        !state.changingFiles &&
        !paused &&
        state.held == null
    fun send() {
        if (!canSend || state.busy) return
        onSend(text)
        text = ""
    }
    val shape = RoundedCornerShape(22.dp)
    Column(
        Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp).fillMaxWidth()
            .border(1.dp, c.stroke, shape).background(c.card, shape).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (state.pictures.isNotEmpty()) {
            Row(Modifier.padding(horizontal = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                state.pictures.take(MOST_SHOWN).forEach { Waiting(it) { onIntent(ChatIntent.RemovePicture(it)) } }
            }
        }
        if (state.pictureProblem) Small(stringResource(Res.string.picture_problem), Modifier.padding(horizontal = 6.dp))
        val hint = stringResource(if (planning) Res.string.change_the_plan else Res.string.ask_about_these)
        Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp)) {
            if (text.isEmpty()) Line(hint, deskText(14, lineHeight = 24), color = c.textSub)
            BasicTextField(
                text,
                { text = it },
                Modifier.fillMaxWidth().heightIn(max = 144.dp).semantics { contentDescription = hint }.onPreviewKeyEvent { e ->
                    // Enter sends. Shift and Enter starts a new line.
                    val enter = e.key == Key.Enter || e.key == Key.NumPadEnter
                    val sends = enter && e.type == KeyEventType.KeyDown && !e.isShiftPressed
                    if (sends) send()
                    sends
                },
                textStyle = deskText(14, lineHeight = 24).copy(color = c.text),
                cursorBrush = SolidColor(c.primary),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            // When it gets tight the folder's name is cut short, never the round button at the end.
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(Icons.AddPicture, stringResource(Res.string.add_picture), { onIntent(ChatIntent.AddPicture) })
                FoldersChip(state, Modifier.weight(1f, fill = false), onIntent)
                AiChip(state, menuOpen, onMenu)
            }
            if (state.busy) StopButton { onIntent(ChatIntent.Stop) } else SendButton(canSend, ::send)
        }
    }
}

@Composable
private fun SendButton(enabled: Boolean, onClick: () -> Unit) {
    val c = Desk.colors
    Box(
        Modifier.size(34.dp).clip(CircleShape).background(c.primary)
            .clickable(enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(Icons.Up, stringResource(Res.string.send), Modifier.size(17.dp), tint = c.onPrimary) }
}

@Composable
private fun StopButton(onClick: () -> Unit) {
    val c = Desk.colors
    val label = stringResource(Res.string.stop)
    Box(
        Modifier.size(34.dp).clip(CircleShape).background(c.text).clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Box(Modifier.size(11.dp).background(c.card, RoundedCornerShape(2.dp))) }
}

@Composable
private fun Chip(icon: ImageVector, label: String, description: String, on: Boolean, own: Boolean, onClick: () -> Unit) {
    val c = Desk.colors
    Row(
        Modifier.height(30.dp).clip(CircleShape).background(if (on) c.chip else c.tile)
            .clickable(onClickLabel = description, role = Role.DropdownList, onClick = onClick).padding(horizontal = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(15.dp), tint = if (own) c.primary else c.textSub)
        Line(label, deskText(13, FontWeight.Medium), Modifier.weight(1f, fill = false).widthIn(max = 82.dp), if (on) c.onChip else c.text)
        Icon(Icons.Down, null, Modifier.size(12.dp), tint = c.textSub)
    }
}

/** The folders the AI may use in this chat. */
@Composable
private fun FoldersChip(state: ChatState, modifier: Modifier, onIntent: (ChatIntent) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val first = state.chatPlaces.firstOrNull().orEmpty()
    val label = if (state.chatPlaces.size > 1) "$first +${state.chatPlaces.size - 1}" else first
    Box(modifier) {
        Chip(Icons.Folder, label, stringResource(Res.string.folders_for_chat), on = false, own = false) { open = !state.busy }
        DropdownMenu(open, { open = false }, containerColor = Desk.colors.card) {
            GroupLabel(stringResource(Res.string.folders_for_chat), Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
            state.places.forEach { name ->
                DropdownMenuItem(
                    text = { Line(name, deskText(13, FontWeight.Medium)) },
                    leadingIcon = { Tick(name in state.chatPlaces, 18.dp) },
                    onClick = { onIntent(ChatIntent.TogglePlace(name)) },
                )
            }
        }
    }
}

@Composable
private fun AiChip(state: ChatState, open: Boolean, onClick: () -> Unit) {
    val hosted = state.provider == Provider.Hosted
    val (icon, label) = when (state.provider) {
        Provider.Hosted -> Icons.Logo to stringResource(Res.string.n_left, state.messagesLeft)
        Provider.Local -> Icons.Desktop to stringResource(Res.string.computer)
        else -> Icons.Key to state.provider.label
    }
    Chip(icon, label, stringResource(Res.string.who_answers_here), open, own = hosted, onClick)
}

/** A picture waiting to be sent. */
@Composable
private fun Waiting(file: String, onRemove: () -> Unit) {
    val c = Desk.colors
    Box(Modifier.size(56.dp)) {
        PictureFile(file, Modifier.size(56.dp).clip(RoundedCornerShape(12.dp)))
        Box(
            Modifier.align(Alignment.TopEnd).padding(3.dp).size(18.dp).clip(CircleShape).background(c.text)
                .clickable(role = Role.Button, onClick = onRemove),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Close, stringResource(Res.string.remove_picture), Modifier.size(10.dp), tint = c.card) }
    }
}

/** One of the chat's own small copies of a picture, read away from the screen's thread. */
@Composable
fun PictureFile(file: String, modifier: Modifier) {
    val picture by produceState<ImageBitmap?>(null, file) {
        value = withContext(Dispatchers.IO) {
            runCatching { SkiaImage.makeFromEncoded(File(file).readBytes()).toComposeImageBitmap() }.getOrNull()
        }
    }
    val shown = picture
    if (shown == null) {
        Box(modifier.background(Desk.colors.tile))
    } else {
        Image(shown, null, modifier, contentScale = ContentScale.Crop)
    }
}

private const val MOST_SHOWN = 5
