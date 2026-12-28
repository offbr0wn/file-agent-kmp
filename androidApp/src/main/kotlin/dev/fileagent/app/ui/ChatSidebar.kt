package dev.fileagent.app.ui

import android.text.format.DateUtils
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.fileagent.app.R
import dev.fileagent.app.chat.ChatState

/** Asks for a new name for the open chat, starting from the current one. */
@Composable
internal fun RenameChatBox(start: String, onClose: () -> Unit, onSave: (String) -> Unit) {
    val c = LocalSui.current
    var name by remember { mutableStateOf(TextFieldValue(start, TextRange(0, start.length))) }
    val focus = remember { FocusRequester() }
    AppDialog(
        onDismissRequest = onClose,
        containerColor = c.card,
        title = { Text(stringResource(R.string.chat_rename_chat), style = SuiType.title, color = c.text) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                shape = SuiShape.control,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (name.text.isNotBlank()) onSave(name.text) }),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
            LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
        },
        confirmButton = {
            PillButton(stringResource(R.string.chat_save), { onSave(name.text) }, primary = true, small = true, enabled = name.text.isNotBlank())
        },
        dismissButton = { PillButton(stringResource(R.string.model_cancel), onClose, small = true) },
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Sidebar(s: ChatState, onHome: () -> Unit, onNew: () -> Unit, onOpen: (String) -> Unit, onDelete: (String) -> Unit, onSettings: () -> Unit) {
    val c = LocalSui.current
    var confirm by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxHeight().safeDrawingPadding().padding(horizontal = SuiSpace.inner, vertical = 8.dp)) {
        // The logo goes Home, like the one in the top bar.
        val homeLabel = stringResource(R.string.chat_go_home)
        Row(
            Modifier.fillMaxWidth().clip(SuiShape.row).clickable(onClickLabel = homeLabel, onClick = onHome)
                .semantics { contentDescription = homeLabel }
                .padding(SuiSpace.inner),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(
                painterResource(R.drawable.ic_logo),
                contentDescription = null,
                modifier = Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF161616)),
            )
            Spacer(Modifier.width(SuiSpace.inner))
            Text(stringResource(R.string.app_name), style = SuiType.title, color = c.text)
        }
        SideRow(Icons.Outlined.Add, stringResource(R.string.chat_new_chat), enabled = !s.working, onClick = onNew)
        Spacer(Modifier.height(SuiSpace.section))
        Text(
            stringResource(R.string.chat_recents),
            style = SuiType.sub,
            color = c.textSoft,
            modifier = Modifier.padding(horizontal = SuiSpace.inner),
        )
        Spacer(Modifier.height(8.dp))
        LazyColumn(Modifier.weight(1f)) {
            if (s.chats.isEmpty()) {
                item {
                    Text(
                        stringResource(R.string.chat_your_chats_will_show_up),
                        style = SuiType.bodySm,
                        color = c.textSoft,
                        modifier = Modifier.padding(SuiSpace.inner),
                    )
                }
            }
            items(s.chats, key = { it.id }) { chat ->
                val active = chat.id == s.chatId
                Column(
                    Modifier.fillMaxWidth().clip(SuiShape.row)
                        .background(if (active) c.sidebarItem else Color.Transparent)
                        .combinedClickable(enabled = !s.working, onClick = { onOpen(chat.id) }, onLongClick = { confirm = chat.id })
                        .padding(horizontal = SuiSpace.inner, vertical = 10.dp),
                ) {
                    Text(chat.title, style = SuiType.label, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(DateUtils.getRelativeTimeSpanString(chat.updated).toString(), style = SuiType.bodySm, color = c.textSoft)
                }
            }
        }
        Text(
            stringResource(R.string.chat_long_press_a_chat_to),
            style = SuiType.bodySm,
            color = c.textSoft,
            modifier = Modifier.padding(SuiSpace.inner),
        )
        SideRow(Icons.Outlined.Settings, stringResource(R.string.chat_settings), onClick = onSettings)
    }

    confirm?.let { id ->
        AppDialog(
            onDismissRequest = { confirm = null },
            containerColor = c.card,
            title = { Text(stringResource(R.string.chat_delete_this_chat), style = SuiType.title, color = c.text) },
            text = { Text(stringResource(R.string.chat_its_messages_are_removed_files), style = SuiType.body, color = c.textSub) },
            confirmButton = {
                PillButton(stringResource(R.string.model_delete), {
                    onDelete(id)
                    confirm = null
                }, primary = true, small = true)
            },
            dismissButton = { PillButton(stringResource(R.string.model_cancel), { confirm = null }, small = true) },
        )
    }
}

@Composable
private fun SideRow(icon: ImageVector, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    val c = LocalSui.current
    val tint = if (enabled) c.text else c.textSoft
    Row(
        Modifier.fillMaxWidth().clip(SuiShape.row).clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = SuiSpace.inner, vertical = SuiSpace.inner),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(SuiSpace.inner))
        Text(label, style = SuiType.label, color = tint)
    }
}
