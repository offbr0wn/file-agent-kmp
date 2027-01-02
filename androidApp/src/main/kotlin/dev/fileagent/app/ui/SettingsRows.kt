package dev.fileagent.app.ui

import androidx.compose.ui.platform.LocalDensity
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.KeyboardArrowRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.fileagent.app.R
import dev.fileagent.app.chat.ChatIntent
import dev.fileagent.app.chat.ChatState

@Composable
internal fun SettingRow(
    label: String,
    value: String,
    chevron: Boolean = true,
    color: Color? = null,
    enabled: Boolean = true,
    /** Never wrap the value (an email): it shrinks a little to fit instead. */
    oneLine: Boolean = false,
    /** A tile with this icon on the left. Rows with an icon use [IconSettingRow]'s layout. */
    icon: ImageVector? = null,
    /** Orange icon tile (the AI row). */
    accent: Boolean = false,
    /** Red icon tile (Delete my data). */
    danger: Boolean = false,
    /** A small line under the label. */
    sub: String? = null,
    /** Shown before the chevron, for a badge or an On dot. */
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    val c = LocalSui.current
    var m = Modifier.fillMaxWidth().heightIn(min = SuiSpace.row)
    if (onClick != null) m = m.clickable(enabled = enabled, onClick = onClick)
    if (icon != null) {
        IconSettingRow(m, label, value, icon, accent, danger, sub, color, enabled, chevron, trailing)
        return
    }
    val labelStyle = SuiType.body
    val valueStyle = SuiType.bodySm.copy(fontSize = 15.sp)
    val labelColor = if (!enabled) c.textSoft else color ?: c.text
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val density = androidx.compose.ui.platform.LocalDensity.current
    androidx.compose.foundation.layout.BoxWithConstraints(m.padding(horizontal = SuiSpace.pad), contentAlignment = Alignment.CenterStart) {
        // Label and value side by side when both fit on one line. A long value (an email,
        // a price with details) goes under the label instead of wrapping on the right.
        val fits = value.isEmpty() ||
            with(density) {
                val labelW = measurer.measure(label, labelStyle).size.width.toDp()
                val valueW = measurer.measure(value, valueStyle).size.width.toDp()
                labelW + SuiSpace.inner + valueW + (if (chevron) 24.dp else 0.dp) <= maxWidth
            }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (fits) {
                Text(label, style = labelStyle, color = labelColor, modifier = Modifier.weight(1f))
                Spacer(Modifier.width(SuiSpace.inner))
                Text(value, style = valueStyle, color = c.textSoft, maxLines = 1)
            } else {
                Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
                    Text(label, style = labelStyle, color = labelColor)
                    if (oneLine) {
                        FitText(value, style = valueStyle, color = c.textSoft)
                    } else {
                        Text(value, style = valueStyle, color = c.textSoft, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            if (chevron) {
                Spacer(Modifier.width(4.dp))
                Icon(Icons.Outlined.KeyboardArrowRight, null, tint = c.textSoft, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
internal fun <T> Segmented(options: List<T>, selected: T, label: @Composable (T) -> String, onPick: (T) -> Unit) {
    val c = LocalSui.current
    Row(Modifier.fillMaxWidth().clip(SuiShape.control).background(c.tile).padding(4.dp).selectableGroup()) {
        options.forEach { o ->
            val on = o == selected
            Box(
                // Selectable, so a screen reader says which choice is on. It was only shown by colour.
                Modifier.weight(1f).clip(SuiShape.control).background(if (on) c.segmentOn else Color.Transparent)
                    .selectable(selected = on, role = Role.RadioButton) { onPick(o) }
                    .heightIn(min = SuiSpace.tap).padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                // Shrinks rather than breaking a word over two lines on narrow screens.
                // With big text, a choice of several words ("Short and simple") may take two lines.
                val text = label(o)
                FitText(
                    text,
                    style = SuiType.labelSm.copy(
                        fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    ),
                    color = if (on) c.text else c.textSub,
                    modifier = Modifier.padding(horizontal = 4.dp),
                    maxLines = if (' ' in text.trim()) 2 else 1,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MemorySheet(chat: ChatUi, s: ChatState, onClose: () -> Unit) {
    val c = LocalSui.current
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var fact by remember { mutableStateOf("") }
    AppSheet(onDismissRequest = onClose, sheetState = sheet, containerColor = c.card) {
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().imePadding().verticalScroll(rememberScrollState())
                .padding(horizontal = SuiSpace.page + 4.dp).padding(bottom = SuiSpace.section),
            verticalArrangement = Arrangement.spacedBy(SuiSpace.section),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.settings_memory), style = SuiType.title, color = c.text)
                Text(
                    stringResource(R.string.settings_facts_file_agent_keeps_across),
                    style = SuiType.bodySm,
                    color = c.textSoft,
                )
            }
            Column {
                if (s.memory.isEmpty()) {
                    Text(
                        stringResource(R.string.settings_nothing_saved_yet),
                        style = SuiType.bodySm,
                        color = c.textSoft,
                    )
                }
                s.memory.forEachIndexed { i, m ->
                    if (i > 0) ListDivider(inset = 0.dp)
                    Row(Modifier.fillMaxWidth().heightIn(min = SuiSpace.row), verticalAlignment = Alignment.CenterVertically) {
                        Text(m, style = SuiType.body, color = c.text, modifier = Modifier.weight(1f).padding(vertical = 8.dp))
                        IconButton(Icons.Outlined.Close, stringResource(R.string.settings_forget)) {
                            chat.onIntent(ChatIntent.RemoveMemory(m))
                        }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Field(fact, { fact = it }, stringResource(R.string.settings_add_a_fact), modifier = Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                PillButton(stringResource(R.string.settings_add), {
                    chat.onIntent(ChatIntent.AddMemory(fact))
                    fact = ""
                }, small = true, enabled = fact.isNotBlank())
            }
        }
    }
}

/** "96 KB". The space doesn't break, so the number and its unit stay on one line. */
internal fun sizeLabel(bytes: Long): String = when {
    bytes >= 1L shl 30 -> "%.1f\u00A0GB".format(bytes / (1L shl 30).toDouble())
    bytes >= 1L shl 20 -> "%.0f\u00A0MB".format(bytes / (1L shl 20).toDouble())
    bytes >= 1L shl 10 -> "%.0f\u00A0KB".format(bytes / 1024.0)
    else -> "$bytes\u00A0B"
}

/** Where crash details and feedback go (the Play support address). */
internal const val SUPPORT_EMAIL = "rbremoveapp@gmail.com"

/** Shown once after a crash, so the reason can be emailed to us (or copied if there's no email app). */
@Composable
internal fun CrashNote(text: String, onClose: () -> Unit) {
    val c = LocalSui.current
    val ctx = LocalContext.current
    val subject = stringResource(R.string.settings_crash_subject)
    val copied = stringResource(R.string.settings_crash_copied, SUPPORT_EMAIL)
    val clipLabel = stringResource(R.string.settings_crash_clip_label)
    AppDialog(
        onDismissRequest = onClose,
        containerColor = c.card,
        title = { Text(stringResource(R.string.settings_the_app_closed_last_time), style = SuiType.title, color = c.text) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.settings_email_us_these_details_so), style = SuiType.bodySm, color = c.textSub)
                Box(
                    Modifier.heightIn(
                        max = 220.dp,
                    ).clip(SuiShape.row).background(c.tile).verticalScroll(rememberScrollState()).padding(SuiSpace.inner),
                ) {
                    Text(text.lines().take(14).joinToString("\n"), style = SuiType.mono, color = c.textSub)
                }
            }
        },
        confirmButton = {
            PillButton(stringResource(R.string.settings_email_us), {
                val email = android.content.Intent(android.content.Intent.ACTION_SENDTO, android.net.Uri.parse("mailto:"))
                email.putExtra(android.content.Intent.EXTRA_EMAIL, arrayOf(SUPPORT_EMAIL))
                email.putExtra(android.content.Intent.EXTRA_SUBJECT, subject)
                email.putExtra(android.content.Intent.EXTRA_TEXT, text)
                try {
                    ctx.startActivity(email)
                } catch (e: android.content.ActivityNotFoundException) {
                    // No email app: copy the details so they can be pasted anywhere.
                    val cm = ctx.getSystemService(android.content.ClipboardManager::class.java)
                    cm.setPrimaryClip(android.content.ClipData.newPlainText(clipLabel, text))
                    android.widget.Toast.makeText(ctx, copied, android.widget.Toast.LENGTH_LONG).show()
                }
                onClose()
            }, primary = true, small = true)
        },
        dismissButton = { PillButton(stringResource(R.string.settings_close), onClose, small = true) },
    )
}
