package dev.fileagent.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.fileagent.app.AppFont
import dev.fileagent.app.R

/** Pick the app's font. Each name is shown in its own font, and the preview follows the pick at once. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FontSheet(selected: AppFont, onPick: (AppFont) -> Unit, onClose: () -> Unit) {
    val c = LocalSui.current
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onClose, sheetState = sheet, containerColor = c.card, shape = SheetShape) {
        FontPicker(
            selected,
            onPick,
            Modifier.navigationBarsPadding().verticalScroll(rememberScrollState()).padding(bottom = SuiSpace.section),
        )
    }
}

/** The sheet's content: title, preview and the list of fonts. */
@Composable
internal fun FontPicker(selected: AppFont, onPick: (AppFont) -> Unit, modifier: Modifier = Modifier) {
    val c = LocalSui.current
    Column(
        modifier.fillMaxWidth().padding(horizontal = SuiSpace.page),
        verticalArrangement = Arrangement.spacedBy(SuiSpace.inner),
    ) {
            Column(Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.font), style = SuiType.title, color = c.text)
                Text(stringResource(R.string.font_sheet_note), style = SuiType.bodySm, color = c.textSoft)
            }
            FontPreview()
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                AppFont.entries.forEach { font ->
                    FontOption(font, font == selected) { onPick(font) }
                }
            }
    }
}

/** A tiny chat in the picked font: one message and one reply. */
@Composable
internal fun FontPreview() {
    val c = LocalSui.current
    Column(
        Modifier.fillMaxWidth().clip(SuiShape.bubble).background(c.page).padding(SuiSpace.inner),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        UserBubble(stringResource(R.string.font_preview_ask))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(painterResource(R.drawable.ic_logo), null, tint = Color.Unspecified, modifier = Modifier.size(20.dp))
            Text(
                stringResource(R.string.app_name),
                style = SuiType.body.copy(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold),
                color = c.textSub,
            )
        }
        Box(
            Modifier.fillMaxWidth().clip(ReplyBubbleShape).background(c.card)
                .border(1.dp, c.stroke, ReplyBubbleShape).padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            Text(stringResource(R.string.font_preview_reply), style = SuiType.body, color = c.text)
        }
    }
}

@Composable
private fun FontOption(font: AppFont, on: Boolean, onClick: () -> Unit) {
    val c = LocalSui.current
    val family = font.family
    Row(
        Modifier.fillMaxWidth().heightIn(min = SuiSpace.row).clip(SuiShape.row)
            .background(if (on) c.tile else Color.Transparent)
            .selectable(selected = on, role = Role.RadioButton, onClick = onClick)
            .padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(font.label),
                    style = SuiType.label.copy(fontFamily = family, fontSize = 18.sp, fontWeight = FontWeight.SemiBold),
                    color = c.text,
                )
                val tag = when (font) {
                    AppFont.Original -> R.string.font_default_tag
                    AppFont.Atkinson -> R.string.font_easy_tag
                    else -> null
                }
                if (tag != null) {
                    Text(
                        stringResource(tag),
                        style = SuiType.bodySm.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold),
                        color = c.brandDark,
                        modifier = Modifier.clip(SuiShape.pill).background(c.brandLighter).padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
            }
            Text(stringResource(font.note), style = SuiType.bodySm.copy(fontFamily = family), color = c.textSoft)
        }
        // The whole row is the radio button; this one only shows the state.
        RadioButton(selected = on, onClick = null, colors = RadioButtonDefaults.colors(selectedColor = c.primary, unselectedColor = c.textSoft))
    }
}
