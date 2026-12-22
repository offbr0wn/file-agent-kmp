package dev.fileagent.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.fileagent.desktop.res.Res
import dev.fileagent.desktop.res.all_inside
import dev.fileagent.desktop.res.done
import dev.fileagent.desktop.res.done_label
import dev.fileagent.desktop.res.files
import dev.fileagent.desktop.res.folders_count
import dev.fileagent.desktop.res.headline_first
import dev.fileagent.desktop.res.headline_second
import dev.fileagent.desktop.res.move_files
import dev.fileagent.desktop.res.moving_n_of_n
import dev.fileagent.desktop.res.not_now
import dev.fileagent.desktop.res.now_inside
import dev.fileagent.desktop.res.stayed_put
import dev.fileagent.desktop.res.the_plan
import dev.fileagent.desktop.res.undo
import dev.fileagent.desktop.res.undo_any_time
import dev.fileagent.desktop.res.undoing
import dev.fileagent.desktop.sort.MoveProgress
import dev.fileagent.desktop.sort.SortGroup
import dev.fileagent.desktop.sort.SortIntent
import dev.fileagent.desktop.sort.SortPreview
import dev.fileagent.desktop.sort.SortResult
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** What will happen, and the button that makes it happen. */
@Composable
fun PlanCard(preview: SortPreview, moving: MoveProgress?, moveKeys: String, onIntent: (SortIntent) -> Unit) {
    val c = Desk.colors
    val groups = preview.pickedGroups
    val sorted = pathLabel(preview.folder + "/Sorted")
    Card(
        stringResource(Res.string.the_plan),
        preview.picked.size,
        groups.size,
        listOf(stringResource(Res.string.all_inside, sorted)),
        groups,
    ) {
        val label = if (moving ==
            null
        ) {
            stringResource(Res.string.move_files)
        } else {
            stringResource(Res.string.moving_n_of_n, moving.done, moving.total)
        }
        PillButton(
            label,
            { onIntent(SortIntent.Move) },
            c.ink,
            c.onInk,
            Modifier.fillMaxWidth(),
            height = 42.dp,
            style = deskText(15, FontWeight.SemiBold),
            enabled = moving == null && groups.isNotEmpty(),
            hint = moveKeys.takeIf { moving == null },
        )
        FooterRow {
            if (moving ==
                null
            ) {
                WordButton(stringResource(Res.string.not_now), { onIntent(SortIntent.Close) }, c.onPrimary)
            } else {
                Box(Modifier)
            }
            Line(stringResource(Res.string.undo_any_time), deskText(13, FontWeight.Medium), color = c.onPrimary)
        }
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
    Card(stringResource(Res.string.done_label), result.moved, result.folders, lines, emptyList()) {
        PillButton(
            stringResource(if (undoing) Res.string.undoing else Res.string.undo),
            { onIntent(SortIntent.Undo(result.at)) },
            c.ink,
            c.onInk,
            Modifier.fillMaxWidth(),
            height = 42.dp,
            style = deskText(15, FontWeight.SemiBold),
            enabled = !undoing,
        )
        FooterRow {
            WordButton(stringResource(Res.string.done), { onIntent(SortIntent.Close) }, c.onPrimary)
            Line(stringResource(Res.string.undo_any_time), deskText(13, FontWeight.Medium), color = c.onPrimary)
        }
    }
}

@Composable
private fun Card(
    label: String,
    files: Int,
    folders: Int,
    lines: List<String>,
    groups: List<SortGroup>,
    footer: @Composable ColumnScope.() -> Unit,
) {
    val c = Desk.colors
    val shape = RoundedCornerShape(20.dp)
    Column(Modifier.fillMaxWidth().border(1.dp, c.stroke, shape).clip(shape).background(c.card)) {
        Column(Modifier.padding(16.dp, 16.dp, 16.dp, 4.dp)) {
            GroupLabel(label)
            val first = stringResource(Res.string.headline_first, pluralStringResource(Res.plurals.files, files, files))
            val second = stringResource(Res.string.headline_second, pluralStringResource(Res.plurals.folders_count, folders, folders))
            Text(
                buildAnnotatedString {
                    append(first + "\n")
                    withStyle(SpanStyle(color = c.primary)) { append(second) }
                },
                style = deskText(24, FontWeight.ExtraBold, 29).copy(letterSpacing = (-0.4).sp),
                color = c.text,
            )
            Column(Modifier.padding(top = 4.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                lines.forEach { Text(it, style = deskText(13), color = c.textSub) }
            }
            groups.forEach { TallyRow(it) }
        }
        Column(
            Modifier.fillMaxWidth().background(c.primary, RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = footer,
        )
    }
}

@Composable
private fun TallyRow(group: SortGroup) {
    Hairline()
    Row(Modifier.height(41.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        FileTile(FileKind.of(group.files.first().name), 28.dp)
        Line(group.folder.substringAfterLast('/'), deskText(14, FontWeight.Medium), Modifier.weight(1f))
        Line(pluralStringResource(Res.plurals.files, group.files.size, group.files.size), deskText(13), color = Desk.colors.textSub)
    }
}

@Composable
private fun FooterRow(content: @Composable () -> Unit) = Row(
    Modifier.fillMaxWidth().padding(end = 8.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
) { content() }
