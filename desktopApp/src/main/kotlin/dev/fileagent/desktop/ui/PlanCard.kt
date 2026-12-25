package dev.fileagent.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.fileagent.desktop.res.Res
import dev.fileagent.desktop.res.all_inside
import dev.fileagent.desktop.res.do_move
import dev.fileagent.desktop.res.done
import dev.fileagent.desktop.res.done_label
import dev.fileagent.desktop.res.files
import dev.fileagent.desktop.res.folders_count
import dev.fileagent.desktop.res.headline_first
import dev.fileagent.desktop.res.headline_second
import dev.fileagent.desktop.res.moving_n_of_n
import dev.fileagent.desktop.res.n_of_n
import dev.fileagent.desktop.res.none_of_n
import dev.fileagent.desktop.res.not_now
import dev.fileagent.desktop.res.now_inside
import dev.fileagent.desktop.res.stayed_put
import dev.fileagent.desktop.res.the_plan
import dev.fileagent.desktop.res.undo
import dev.fileagent.desktop.res.undo_any_time
import dev.fileagent.desktop.res.undoing
import dev.fileagent.desktop.sort.MoveProgress
import dev.fileagent.desktop.sort.SortIntent
import dev.fileagent.desktop.sort.SortPreview
import dev.fileagent.desktop.sort.SortResult
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** What Quick sort will do, and the button that makes it happen. */
@Composable
fun PlanCard(preview: SortPreview, moving: MoveProgress?, moveKeys: String, onIntent: (SortIntent) -> Unit) {
    val folders = preview.groups.count { preview.pickedIn(it) > 0 }
    val picked = preview.picked.size
    PlanFrame(
        stringResource(Res.string.the_plan),
        pluralStringResource(Res.plurals.files, picked, grouped(picked)),
        stringResource(Res.string.headline_second, pluralStringResource(Res.plurals.folders_count, folders, folders)),
        listOf(stringResource(Res.string.all_inside, pathLabel(preview.folder + "/Sorted"))),
        content = {
            preview.groups.forEach {
                TallyRow(it.folder, it.files.first().name, preview.pickedIn(it), it.files.size, moving == null) {
                    onIntent(SortIntent.TickFolder(it.folder))
                }
            }
        },
    ) {
        PlanButtons(
            label = moving?.let { stringResource(Res.string.moving_n_of_n, it.done, it.total) }
                ?: pluralStringResource(Res.plurals.do_move, picked),
            keys = moveKeys,
            working = moving != null,
            enabled = picked > 0,
            onYes = { onIntent(SortIntent.Move) },
            onNo = { onIntent(SortIntent.Close) },
        )
    }
}

/** The same card once the files have moved, with Undo where Move files was. */
@Composable
fun ResultCard(result: SortResult, undoing: Boolean, onIntent: (SortIntent) -> Unit) {
    val c = Desk.colors
    val lines = listOfNotNull(
        stringResource(Res.string.now_inside, pathLabel(result.folder + "/Sorted")),
        result.failed.takeIf { it > 0 }?.let { pluralStringResource(Res.plurals.stayed_put, it, it) },
    )
    PlanFrame(
        stringResource(Res.string.done_label),
        pluralStringResource(Res.plurals.files, result.moved, result.moved),
        stringResource(Res.string.headline_second, pluralStringResource(Res.plurals.folders_count, result.folders, result.folders)),
        lines,
    ) {
        BigButton(stringResource(if (undoing) Res.string.undoing else Res.string.undo), !undoing) { onIntent(SortIntent.Undo(result.at)) }
        FooterRow {
            WordButton(stringResource(Res.string.done), { onIntent(SortIntent.Close) }, c.onFoot)
            Line(stringResource(Res.string.undo_any_time), deskText(13, FontWeight.Medium), color = c.onFoot)
        }
    }
}

/** A white card with a two-line heading, on an orange foot that holds the buttons. */
@Composable
fun PlanFrame(
    label: String,
    first: String,
    second: String,
    lines: List<String>,
    content: @Composable ColumnScope.() -> Unit = {},
    footer: @Composable ColumnScope.() -> Unit,
) {
    val c = Desk.colors
    CardBox {
        Column(Modifier.padding(16.dp, 16.dp, 16.dp, 4.dp)) {
            GroupLabel(label)
            TwoLines(stringResource(Res.string.headline_first, first), second, 24)
            Column(Modifier.padding(top = 4.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                lines.forEach { Text(it, style = deskText(13), color = c.textSub) }
            }
            content()
        }
        Column(
            Modifier.fillMaxWidth().background(c.primary, RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = footer,
        )
    }
}

/** The yes and the no of a plan. While it is [working] the yes tells how far it is. */
@Composable
fun PlanButtons(label: String, keys: String, working: Boolean, enabled: Boolean, onYes: () -> Unit, onNo: () -> Unit) {
    val c = Desk.colors
    BigButton(label, enabled && !working, keys.takeIf { !working }, onYes)
    FooterRow {
        if (working) Box(Modifier) else WordButton(stringResource(Res.string.not_now), onNo, c.onFoot)
        Line(stringResource(Res.string.undo_any_time), deskText(13, FontWeight.Medium), color = c.onFoot)
    }
}

@Composable
private fun BigButton(label: String, enabled: Boolean, hint: String? = null, onClick: () -> Unit) = PillButton(
    label,
    onClick,
    Desk.colors.ink,
    Desk.colors.onInk,
    Modifier.fillMaxWidth(),
    height = 42.dp,
    style = deskText(15, FontWeight.SemiBold),
    enabled = enabled,
    hint = hint,
)

/** How many files go to [folder], with one tick for all of them. [example] is one of them, for the icon. */
@Composable
fun TallyRow(folder: String, example: String, picked: Int, files: Int, enabled: Boolean, onTick: () -> Unit) {
    val tick = groupTick(picked, files)
    val count = when (tick) {
        ToggleableState.On -> pluralStringResource(Res.plurals.files, files, grouped(files))
        ToggleableState.Off -> stringResource(Res.string.none_of_n, grouped(files))
        ToggleableState.Indeterminate -> stringResource(Res.string.n_of_n, grouped(picked), grouped(files))
    }
    Hairline()
    Row(
        Modifier.fillMaxWidth().height(44.dp).triStateToggleable(tick, enabled, Role.Checkbox, onClick = onTick)
            .alpha(if (tick == ToggleableState.Off) 0.6f else 1f),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GroupTick(tick, 20.dp)
        if (isBin(folder)) BinTile(28.dp) else FileTile(FileKind.of(example), 28.dp)
        Line(folder.substringAfterLast('/'), deskText(14, FontWeight.Medium), Modifier.weight(1f))
        Line(count, deskText(13), color = Desk.colors.textSub)
    }
}

@Composable
private fun FooterRow(content: @Composable () -> Unit) = Row(
    Modifier.fillMaxWidth().padding(end = 8.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
) { content() }
