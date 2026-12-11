package dev.fileagent.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Undo
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.fileagent.app.R
import dev.fileagent.app.autotidy.AutoTidyIntent
import dev.fileagent.app.autotidy.TidyGroup

/**
 * Home's "here's what I tidied" card after an evening Auto-tidy: per folder, where the files went,
 * with Undo (puts the whole run back) and See them. After an Undo it becomes a one-line note.
 * [onSee] opens a folder in Files.
 */
@Composable
internal fun AutoTidyCard(tidy: AutoTidyUi, onSee: (String) -> Unit) {
    val s = tidy.state
    val undone = s.undone
    when {
        undone != null -> TidyLine(pluralStringResource(R.plurals.auto_tidy_undone, undone, undone)) { tidy.onIntent(AutoTidyIntent.Dismiss) }
        s.undoGone -> TidyLine(stringResource(R.string.auto_tidy_gone)) { tidy.onIntent(AutoTidyIntent.Dismiss) }
        else -> {
            val report = s.report?.takeIf { !it.seen } ?: return
            val c = LocalSui.current
            Column(
                Modifier.fillMaxWidth().clip(SuiShape.card).background(c.card).border(1.dp, c.cardEdge, SuiShape.card).padding(SuiSpace.pad),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.size(36.dp).clip(CircleShape).background(c.successLighter), contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.Check, null, tint = c.successDark, modifier = Modifier.size(20.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.auto_tidy_card_label).uppercase(), style = SuiType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp), color = c.textSoft)
                        Text(pluralStringResource(R.plurals.auto_tidy_card_title, report.total, report.total), style = SuiType.label, color = c.text)
                    }
                    IconButton(Icons.Outlined.Close, stringResource(R.string.auto_tidy_hide)) { tidy.onIntent(AutoTidyIntent.Dismiss) }
                }
                report.groups.take(4).forEach { TidyGroupRow(it) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillButton(
                        stringResource(R.string.files_undo),
                        { tidy.onIntent(AutoTidyIntent.Undo) },
                        Modifier.weight(1f),
                        icon = Icons.Outlined.Undo,
                        small = true,
                        loading = s.undoing,
                    )
                    PillButton(
                        stringResource(R.string.auto_tidy_see),
                        {
                            val g = report.groups.first()
                            val byMonth = s.folders.firstOrNull { it.path == g.folder }?.byMonth == true
                            onSee(if (byMonth) g.folder else "${g.folder}/Sorted")
                            tidy.onIntent(AutoTidyIntent.Dismiss)
                        },
                        Modifier.weight(1f),
                        icon = Icons.Outlined.Folder,
                        small = true,
                        enabled = !s.undoing,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TidyGroupRow(g: TidyGroup) {
    val c = LocalSui.current
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        IconTile(Icons.Outlined.Folder, c.brandDark, c.brandLighter, size = 36.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                g.folder.replace("/", " › ") + " · " + pluralStringResource(R.plurals.auto_tidy_group_files, g.moved, g.moved),
                style = SuiType.labelSm,
                color = c.text,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                g.into.take(5).forEach { (name, n) ->
                    Text(
                        stringResource(R.string.auto_tidy_into, name, n),
                        style = SuiType.bodySm,
                        color = c.textSub,
                        modifier = Modifier.clip(SuiShape.pill).background(c.tile).padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
        }
    }
}

/** What's left after Undo: one line with a close button. */
@Composable
private fun TidyLine(text: String, onClose: () -> Unit) {
    val c = LocalSui.current
    Row(
        Modifier.fillMaxWidth().clip(SuiShape.row).background(c.tile).padding(start = SuiSpace.pad, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Undo, null, tint = c.textSub, modifier = Modifier.size(18.dp))
        Text(text, style = SuiType.labelSm, color = c.text, modifier = Modifier.weight(1f).padding(horizontal = 10.dp, vertical = 14.dp))
        IconButton(Icons.Outlined.Close, stringResource(R.string.auto_tidy_hide), onClick = onClose)
    }
}
