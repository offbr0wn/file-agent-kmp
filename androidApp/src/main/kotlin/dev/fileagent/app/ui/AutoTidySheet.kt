package dev.fileagent.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoMode
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.fileagent.app.R
import dev.fileagent.app.autotidy.AutoTidyIntent
import dev.fileagent.app.autotidy.TidyFolderRow
import dev.fileagent.rules.RuleSorter

/** Settings › Auto-tidy: a switch per folder, and By kind / By month for each one that's on. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AutoTidySheet(tidy: AutoTidyUi, onClose: () -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val c = LocalSui.current
    AppSheet(onDismissRequest = onClose, sheetState = sheet, containerColor = c.page) {
        AutoTidyPanel(tidy, Modifier.navigationBarsPadding().verticalScroll(rememberScrollState()).padding(bottom = SuiSpace.section))
    }
}

/** The sheet's content. [month] is the folder By month sorts into now ("2026-12"). */
@Composable
internal fun AutoTidyPanel(tidy: AutoTidyUi, modifier: Modifier = Modifier, month: String = monthNow()) {
    val c = LocalSui.current
    Column(modifier.fillMaxWidth().padding(horizontal = SuiSpace.page), verticalArrangement = Arrangement.spacedBy(SuiSpace.inner)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(SuiSpace.inner)) {
            IconTile(Icons.Outlined.AutoMode, c.brandDark, c.brandLighter, size = 44.dp)
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.auto_tidy_title), style = SuiType.title, color = c.text)
                Text(stringResource(R.string.auto_tidy_sheet_note), style = SuiType.bodySm, color = c.textSoft)
            }
        }
        // Label and its card in one plain Column, like Settings: the label already carries its own
        // bottom gap, so the outer spacedBy would double it and float the label away from its card.
        Column {
            SectionLabel(stringResource(R.string.auto_tidy_folders))
            val rows = tidy.state.rows
            if (rows.isEmpty()) {
                Text(stringResource(R.string.auto_tidy_no_folders), style = SuiType.bodySm, color = c.textSoft, modifier = Modifier.padding(horizontal = 4.dp))
            } else {
                ListCard {
                    rows.forEachIndexed { i, row ->
                        if (i > 0) ListDivider()
                        TidyFolderLine(row, month, tidy.onIntent)
                    }
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().clip(SuiShape.row).background(c.tile).padding(SuiSpace.pad),
            horizontalArrangement = Arrangement.spacedBy(SuiSpace.inner),
        ) {
            Icon(Icons.Outlined.Schedule, null, tint = c.textSub, modifier = Modifier.size(20.dp))
            Text(stringResource(R.string.auto_tidy_when), style = SuiType.bodySm, color = c.textSub)
        }
        Text(stringResource(R.string.auto_tidy_how), style = SuiType.bodySm, color = c.textSoft, modifier = Modifier.padding(horizontal = 4.dp))
        Text(stringResource(R.string.auto_tidy_more_folders), style = SuiType.bodySm, color = c.textSoft, modifier = Modifier.padding(horizontal = 4.dp))
    }
}

private fun monthNow() = System.currentTimeMillis().let { RuleSorter.monthOf(it + java.util.TimeZone.getDefault().getOffset(it)) }

/** One folder: tap the row to switch By kind / By month (once it's on), the switch turns it on or off. */
@Composable
private fun TidyFolderLine(row: TidyFolderRow, month: String, onIntent: (AutoTidyIntent) -> Unit) {
    val c = LocalSui.current
    val name = row.path.substringAfterLast('/')
    val sub = when {
        !row.on -> stringResource(if (row.byMonth) R.string.auto_tidy_month_short else R.string.auto_tidy_kind_short)
        row.byMonth -> stringResource(R.string.auto_tidy_by_month, name, month)
        else -> stringResource(R.string.auto_tidy_by_kind, name)
    }
    val switchMode = stringResource(if (row.byMonth) R.string.auto_tidy_kind_short else R.string.auto_tidy_month_short)
    var m = Modifier.fillMaxWidth().heightIn(min = SuiSpace.row)
    if (row.on) {
        m = m.clickable(role = Role.Button, onClickLabel = switchMode) { onIntent(AutoTidyIntent.SetByMonth(row.path, !row.byMonth)) }
    }
    Row(
        m.padding(horizontal = SuiSpace.pad, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SuiSpace.inner),
    ) {
        IconTile(Icons.Outlined.Folder, if (row.on) c.brandDark else c.textSub, if (row.on) c.brandLighter else c.tile)
        Column(Modifier.weight(1f)) {
            Text(row.path.replace("/", " › "), style = SuiType.body, color = c.text)
            Text(sub, style = SuiType.bodySm, color = c.textSoft)
        }
        TidySwitch(row.on) { onIntent(AutoTidyIntent.SetOn(row.path, it)) }
    }
}

@Composable
internal fun TidySwitch(on: Boolean, onChange: ((Boolean) -> Unit)?) {
    val c = LocalSui.current
    Switch(
        checked = on,
        onCheckedChange = onChange,
        colors = SwitchDefaults.colors(
            checkedTrackColor = c.brand,
            checkedThumbColor = Color.White,
            checkedBorderColor = c.brand,
            uncheckedTrackColor = c.tile,
            uncheckedThumbColor = c.textSoft,
            uncheckedBorderColor = c.stroke,
        ),
    )
}
