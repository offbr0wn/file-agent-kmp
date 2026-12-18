package dev.fileagent.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.Undo
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.fileagent.app.R
import dev.fileagent.app.chat.ChatError
import dev.fileagent.app.chat.ChatErrorKind
import dev.fileagent.app.chat.ChatErrors

@Composable
internal fun ErrorRow(
    text: String,
    onNewChat: () -> Unit,
    onGetMessages: () -> Unit = {},
    /** Who answered: names the AI in the plain line. Null shows the old card. */
    providerName: String? = null,
    ownKey: Boolean = true,
    onRetry: () -> Unit = {},
) {
    val c = LocalSui.current
    // Out of messages: the orange panel, not an error.
    if ("no AI messages left" in text) {
        OrangePanel {
            Text(
                stringResource(R.string.chat_out_of_messages),
                style = TextStyle(fontFamily = SuiType.family, fontSize = 30.sp, lineHeight = 34.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.8).sp),
                color = Ink,
            )
            Text(stringResource(R.string.chat_get_plus_or_a_top), style = SuiType.body, color = Ink)
            InkButton(stringResource(R.string.chat_get_plus_or_top_up), onGetMessages)
        }
        return
    }
    val err = if (providerName == null) ChatError(ChatErrorKind.Other) else ChatErrors.read(text, ownKey)
    val name = providerName.orEmpty()
    val wait = err.retryMinutes?.let { m ->
        if (m >= 90) {
            pluralStringResource(R.plurals.chat_err_hours, (m + 30) / 60, (m + 30) / 60)
        } else {
            pluralStringResource(R.plurals.chat_err_minutes, m, m)
        }
    }
    val (title, body) = when (err.kind) {
        ChatErrorKind.NoFreeQuota -> stringResource(R.string.chat_err_no_free_quota_title, name) to
            stringResource(R.string.chat_err_no_free_quota_body, name)
        ChatErrorKind.LimitReached -> stringResource(R.string.chat_err_limit_title, name) to
            (wait?.let { stringResource(R.string.chat_err_limit_body_wait, it) } ?: stringResource(R.string.chat_err_limit_body))
        ChatErrorKind.KeyRefused -> stringResource(R.string.chat_err_key_title, name) to stringResource(R.string.chat_err_key_body)
        ChatErrorKind.Busy -> stringResource(R.string.chat_err_busy_title, name) to stringResource(R.string.chat_err_busy_body)
        ChatErrorKind.Other -> stringResource(R.string.chat_stopped) to null
    }
    var open by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().clip(SuiShape.card).background(c.errorLighter).padding(SuiSpace.pad),
        verticalArrangement = Arrangement.spacedBy(SuiSpace.inner),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // A warning mark, not an X: an X at the start read like a close button.
            Icon(Icons.Outlined.ErrorOutline, null, tint = c.errorDark, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(SuiSpace.inner))
            Text(title, style = SuiType.label.copy(fontWeight = FontWeight.SemiBold), color = c.errorDark, modifier = Modifier.weight(1f))
            Row(
                Modifier.heightIn(min = SuiSpace.tap).clip(SuiShape.pill).clickable(role = Role.Button) { open = !open }
                    .padding(start = 12.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    if (open) stringResource(R.string.chat_hide) else stringResource(R.string.chat_details),
                    style = SuiType.labelSm,
                    color = c.errorDark,
                )
                Icon(if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null, tint = c.errorDark, modifier = Modifier.size(18.dp))
            }
        }
        if (body != null) Text(body, style = SuiType.body, color = c.text)
        // Full message in its own box, selectable so it can be copied.
        if (open) {
            Box(Modifier.fillMaxWidth().clip(SuiShape.row).background(c.card).padding(horizontal = 12.dp, vertical = 10.dp)) {
                androidx.compose.foundation.text.selection.SelectionContainer {
                    Text(text, style = SuiType.mono.copy(fontSize = 12.sp, lineHeight = 18.sp), color = c.textSub)
                }
            }
        }
        when (err.kind) {
            ChatErrorKind.NoFreeQuota -> Row(horizontalArrangement = Arrangement.spacedBy(SuiSpace.inner)) {
                ErrorButton(stringResource(R.string.chat_err_change_ai), onGetMessages, filled = true, icon = Icons.Outlined.SwapHoriz)
            }
            ChatErrorKind.LimitReached -> Row(horizontalArrangement = Arrangement.spacedBy(SuiSpace.inner)) {
                ErrorButton(stringResource(R.string.chat_err_change_ai), onGetMessages, filled = true, icon = Icons.Outlined.SwapHoriz)
                ErrorButton(stringResource(R.string.chat_err_try_again), onRetry)
            }
            ChatErrorKind.KeyRefused -> Row(horizontalArrangement = Arrangement.spacedBy(SuiSpace.inner)) {
                ErrorButton(stringResource(R.string.chat_err_ai_settings), onGetMessages, filled = true, icon = Icons.Outlined.Key)
            }
            ChatErrorKind.Busy -> Row(horizontalArrangement = Arrangement.spacedBy(SuiSpace.inner)) {
                ErrorButton(stringResource(R.string.chat_err_try_again), onRetry, filled = true)
            }
            ChatErrorKind.Other -> Row(horizontalArrangement = Arrangement.spacedBy(SuiSpace.inner)) {
                Text(
                    stringResource(R.string.chat_send_again_to_retry_or),
                    style = SuiType.bodySm,
                    color = c.errorDark,
                    modifier = Modifier.align(Alignment.CenterVertically),
                )
                PillButton(stringResource(R.string.chat_new_chat), onNewChat, small = true, icon = Icons.Outlined.Edit)
            }
        }
    }
}

/** A button on the red error card: filled red for the fix, outlined red for the other choice. */
@Composable
internal fun ErrorButton(label: String, onClick: () -> Unit, filled: Boolean = false, icon: androidx.compose.ui.graphics.vector.ImageVector? = null) {
    val c = LocalSui.current
    val fg = if (filled) c.page else c.errorDark
    var m = Modifier.height(SuiSpace.tapSm).clip(SuiShape.pill)
    m = if (filled) m.background(c.errorDark) else m.border(1.dp, c.errorDark, SuiShape.pill)
    Row(
        m.clickable(onClick = onClick).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (icon != null) Icon(icon, null, tint = fg, modifier = Modifier.size(18.dp))
        Text(label, style = SuiType.labelSm, color = fg)
    }
}

/** Status after Apply / Discard / Undo, with the "Delete for good" card when files are in the bin. */
@Composable
internal fun NoteRow(text: String, onEmptyBin: (() -> Unit)? = null, onUndo: (() -> Unit)? = null) {
    val c = LocalSui.current
    var confirm by remember { mutableStateOf(false) }
    // Emptying a big bin takes a moment: show it running from the tap until the card goes.
    var emptying by remember { mutableStateOf(false) }
    val (icon, tint) = when {
        "failed" in text -> Icons.Outlined.Close to c.errorDark
        text.startsWith("Applied") || text.startsWith("Moved") || text.startsWith("Renamed") || "in bin" in text -> Icons.Outlined.Check to c.successDark
        text.startsWith("Undid") -> Icons.Outlined.Undo to c.textSub
        text.startsWith("Bin emptied") -> Icons.Outlined.DeleteOutline to c.errorDark
        else -> Icons.Outlined.Close to c.textSoft
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(SuiSpace.inner)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            Row(
                // Glass: a frosted pill with a light edge, like the cards around it.
                (if (LocalFrostedCards.current) Modifier.cardSurface(c, SuiShape.pill) else Modifier.clip(SuiShape.pill).background(c.tile))
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(icon, null, tint = tint, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text(text.removeSuffix("."), style = SuiType.labelSm, color = c.textSub)
                if (onUndo != null) {
                    Spacer(Modifier.width(12.dp))
                    Box(Modifier.width(1.dp).height(16.dp).background(c.stroke))
                    Row(
                        Modifier.clip(SuiShape.pill).clickable(onClick = onUndo).padding(start = 12.dp, end = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Outlined.Undo, null, tint = c.text, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.chat_undo), style = SuiType.labelSm, color = c.text, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                    }
                }
            }
        }
        if (onEmptyBin != null) {
            Column(
                Modifier.fillMaxWidth().cardSurface(c, classicEdge = false).padding(SuiSpace.pad),
                verticalArrangement = Arrangement.spacedBy(SuiSpace.inner),
            ) {
                Text(stringResource(R.string.chat_space_you_can_free), style = SuiType.label, color = c.text)
                Text(stringResource(R.string.chat_the_bin_clears_itself_in), style = SuiType.bodySm, color = c.textSoft)
                PillButton(
                    stringResource(if (emptying) R.string.bin_deleting else R.string.chat_delete_for_good),
                    { confirm = true },
                    Modifier.fillMaxWidth(),
                    icon = Icons.Outlined.DeleteOutline,
                    danger = true,
                    loading = emptying,
                )
            }
        }
    }
    if (confirm && onEmptyBin != null) {
        AppDialog(
            onDismissRequest = { confirm = false },
            containerColor = c.card,
            title = { Text(stringResource(R.string.chat_delete_for_good_title), style = SuiType.title, color = c.text) },
            text = { Text(stringResource(R.string.chat_empties_the_bin_you_can), style = SuiType.body, color = c.textSub) },
            confirmButton = {
                PillButton(stringResource(R.string.model_delete), {
                    emptying = true
                    onEmptyBin()
                    confirm = false
                }, primary = true, small = true)
            },
            dismissButton = { PillButton(stringResource(R.string.model_cancel), { confirm = false }, small = true) },
        )
    }
}
