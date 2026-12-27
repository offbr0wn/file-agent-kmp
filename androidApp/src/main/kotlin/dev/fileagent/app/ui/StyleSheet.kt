package dev.fileagent.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.fileagent.app.AppStyle
import dev.fileagent.app.R

/** Pick Classic or Glass (beta), side by side with a small preview of each. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StyleSheet(
    selected: AppStyle,
    easyRead: Boolean,
    onPick: (AppStyle) -> Unit,
    onEasyRead: (Boolean) -> Unit,
    onClose: () -> Unit,
) {
    val c = LocalSui.current
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    AppSheet(onDismissRequest = onClose, sheetState = sheet, containerColor = c.card) {
        StylePicker(
            selected,
            easyRead,
            onPick,
            onEasyRead,
            Modifier.navigationBarsPadding().verticalScroll(rememberScrollState()).padding(bottom = SuiSpace.section),
        )
    }
}

/** The sheet's content: title, the two styles, Easier to read and the beta note. */
@Composable
internal fun StylePicker(
    selected: AppStyle,
    easyRead: Boolean,
    onPick: (AppStyle) -> Unit,
    onEasyRead: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = LocalSui.current
    Column(
        modifier.fillMaxWidth().padding(horizontal = SuiSpace.page),
        verticalArrangement = Arrangement.spacedBy(SuiSpace.inner),
    ) {
        Column(Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.style), style = SuiType.title, color = c.text)
            Text(stringResource(R.string.style_sheet_note), style = SuiType.bodySm, color = c.textSoft)
        }
        Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            AppStyle.entries.forEach { style ->
                StyleOption(style, style == selected, Modifier.weight(1f)) { onPick(style) }
            }
        }
        if (selected == AppStyle.Glass) {
            // The whole row is the switch, so a tap on the words works too and TalkBack reads it as one control.
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(SuiShape.row)
                    .toggleable(value = easyRead, role = Role.Switch, onValueChange = onEasyRead)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(stringResource(R.string.style_easy_read), style = SuiType.label, color = c.text)
                    Text(stringResource(R.string.style_easy_read_note), style = SuiType.bodySm, color = c.textSoft)
                }
                TidySwitch(easyRead, null)
            }
        }
        Text(
            stringResource(R.string.style_beta_note),
            style = SuiType.bodySm,
            color = c.textSub,
            modifier = Modifier.fillMaxWidth().clip(SuiShape.row).background(c.tile).padding(horizontal = 14.dp, vertical = 12.dp),
        )
    }
}

/** A BETA tag, for the Settings row and the Glass option. */
@Composable
internal fun BetaTag() {
    val c = LocalSui.current
    Text(
        stringResource(R.string.style_beta_tag),
        style = SuiType.bodySm.copy(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.6.sp),
        color = c.brandDark,
        modifier = Modifier.clip(SuiShape.badge).background(c.brandLighter).padding(horizontal = 7.dp, vertical = 2.dp),
    )
}

@Composable
private fun StyleOption(style: AppStyle, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val c = LocalSui.current
    val frame = RoundedCornerShape(20.dp)
    Column(
        modifier.clip(frame).selectable(selected = on, role = Role.RadioButton, onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier.fillMaxWidth().height(180.dp).clip(frame)
                .border(if (on) 3.dp else 1.dp, if (on) c.primary else c.stroke, frame),
        ) {
            // The preview draws its own little screen in the picked style.
            CompositionLocalProvider(LocalGlass provides GlassLook(on = style == AppStyle.Glass)) { StylePreview(style) }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected = on, onClick = null, colors = RadioButtonDefaults.colors(selectedColor = c.primary, unselectedColor = c.textSoft))
            Spacer(Modifier.width(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(style.label), style = SuiType.label, color = c.text)
                    if (style == AppStyle.Glass) BetaTag()
                }
                Text(stringResource(style.note), style = SuiType.bodySm.copy(fontSize = 13.sp, lineHeight = 17.sp), color = c.textSoft)
            }
        }
    }
}

/** A tiny chat: a message, a reply card and the message box, with something colourful running under the box. */
@Composable
private fun StylePreview(style: AppStyle) {
    val c = LocalSui.current
    val line = c.textSoft.copy(alpha = 0.45f)
    val backdrop = rememberGlassBackdrop()
    Box(Modifier.fillMaxWidth().height(180.dp).background(c.page)) {
        Column(Modifier.fillMaxSize().glassSource(backdrop, c.page).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.align(Alignment.End).width(64.dp).height(18.dp).clip(SuiShape.pill).background(c.bubble))
            Column(
                Modifier.fillMaxWidth().clip(SuiShape.row).background(c.card).padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Box(Modifier.fillMaxWidth(0.8f).height(6.dp).clip(SuiShape.pill).background(line))
                Box(Modifier.fillMaxWidth(0.6f).height(6.dp).clip(SuiShape.pill).background(line))
                Box(Modifier.width(48.dp).height(14.dp).clip(SuiShape.pill).background(c.primary))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PreviewPhoto(Color(0xFF7FB4E8), Color(0xFF3F7A4A))
                PreviewPhoto(Color(0xFFF7A35C), Color(0xFF7A3E1A))
                PreviewPhoto(Color(0xFF6C7FB8), Color(0xFF1B2440))
            }
        }
        CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp)
                    .height(34.dp).glassSurface(SuiShape.pill, if (style == AppStyle.Glass) 4.dp else 0.dp),
            )
        }
    }
}

@Composable
private fun PreviewPhoto(sky: Color, hill: Color) {
    Box(Modifier.size(40.dp).clip(SuiShape.control).background(Brush.verticalGradient(0f to sky, 0.6f to sky, 0.6f to hill, 1f to hill)))
}
