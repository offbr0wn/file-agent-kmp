package dev.fileagent.desktop.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.fileagent.agent.PlannedAction
import dev.fileagent.desktop.chat.ChatIntent
import dev.fileagent.desktop.chat.ChatPlan
import dev.fileagent.desktop.chat.PlanKind
import dev.fileagent.desktop.chat.PlanProgress
import dev.fileagent.desktop.chat.PlanRow
import dev.fileagent.desktop.res.Res
import dev.fileagent.desktop.res.brand_new
import dev.fileagent.desktop.res.copy_to
import dev.fileagent.desktop.res.do_bin
import dev.fileagent.desktop.res.do_copy
import dev.fileagent.desktop.res.do_mixed
import dev.fileagent.desktop.res.do_move
import dev.fileagent.desktop.res.do_new
import dev.fileagent.desktop.res.do_rename
import dev.fileagent.desktop.res.do_unzip
import dev.fileagent.desktop.res.do_zip
import dev.fileagent.desktop.res.doing_n_of_n
import dev.fileagent.desktop.res.doing_percent
import dev.fileagent.desktop.res.files
import dev.fileagent.desktop.res.files_more
import dev.fileagent.desktop.res.folders_count
import dev.fileagent.desktop.res.headline_second
import dev.fileagent.desktop.res.into_zip
import dev.fileagent.desktop.res.items
import dev.fileagent.desktop.res.second_bin
import dev.fileagent.desktop.res.second_mixed
import dev.fileagent.desktop.res.second_new
import dev.fileagent.desktop.res.second_rename
import dev.fileagent.desktop.res.second_unzip
import dev.fileagent.desktop.res.second_zip
import dev.fileagent.desktop.res.the_plan
import dev.fileagent.desktop.res.tick_in_preview
import dev.fileagent.desktop.res.to_folder
import dev.fileagent.desktop.res.to_the_bin
import dev.fileagent.desktop.res.unpack_to
import dev.fileagent.desktop.res.was_named
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** The AI's plan. A short one lists its files here. A long one is ticked in the middle of the window. */
@Composable
fun ChatPlanCard(plan: ChatPlan, applying: PlanProgress?, busy: Boolean, moveKeys: String, onIntent: (ChatIntent) -> Unit) {
    val picked = plan.picked.ifEmpty { plan.rows }
    PlanFrame(
        stringResource(Res.string.the_plan),
        howMany(picked, plan.kind),
        second(plan.kind, picked),
        if (plan.isLong) listOf(stringResource(Res.string.tick_in_preview)) else emptyList(),
        content = {
            if (plan.isLong) {
                val folders = plan.rows.groupBy { it.shownIn }.entries.sortedByDescending { it.value.size }
                folders.take(MOST_FOLDERS).forEach { (folder, rows) ->
                    val ticked = rows.count { it.index !in plan.unticked }
                    TallyRow(folder, rows.first().name, ticked, rows.size, applying == null) { onIntent(ChatIntent.TickFolder(folder)) }
                }
                val more = folders.size - MOST_FOLDERS
                if (more > 0) Small(stringResource(Res.string.files_more, more), Modifier.padding(vertical = 8.dp))
            } else {
                plan.rows.forEach { row ->
                    PlanRowLine(row, row.index !in plan.unticked, applying == null) { onIntent(ChatIntent.Tick(row.index)) }
                }
            }
        },
    ) {
        PlanButtons(
            label = applying?.let { progress(it) } ?: yes(plan.kind, picked.size),
            keys = moveKeys,
            working = applying != null,
            enabled = plan.picked.isNotEmpty() && !busy,
            onYes = { onIntent(ChatIntent.Apply) },
            onNo = { onIntent(ChatIntent.NotNow) },
        )
    }
}

/** The preview of a long plan, in the middle of the window. */
@Composable
fun ChatPreview(plan: ChatPlan, applying: PlanProgress?, onIntent: (ChatIntent) -> Unit, modifier: Modifier = Modifier) {
    val groups = plan.rows.groupBy { it.shownIn }.map { (folder, rows) ->
        PreviewGroup(
            folder,
            folder in plan.newFolders,
            rows.map { row ->
                val old = row.path.substringAfterLast('/')
                val name = if (row.kind == PlanKind.Rename) "$old › ${row.name}" else row.name
                PreviewFile(row.index, name, row.sizeBytes, row.modifiedMillis, row.index !in plan.unticked, row.isFolder)
            },
        )
    }
    PreviewPane(
        stringResource(Res.string.the_plan),
        groups,
        applying?.let {
            progress(it)
        },
        { onIntent(ChatIntent.Tick(it as Int)) },
        { onIntent(ChatIntent.TickFolder(it)) },
        modifier,
    )
}

private const val MOST_FOLDERS = 6

@Composable
private fun PlanRowLine(row: PlanRow, picked: Boolean, enabled: Boolean, onTick: () -> Unit) {
    Hairline()
    Row(
        Modifier.fillMaxWidth().height(56.dp).toggleable(picked, enabled, Role.Checkbox) { onTick() }.alpha(if (picked) 1f else 0.55f),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (row.isFolder) FolderTile(30.dp) else FileTile(FileKind.of(row.name), 30.dp)
        Column(Modifier.weight(1f)) {
            Line(row.name, deskText(14, FontWeight.SemiBold))
            Line(whatHappens(row), deskText(12), color = Desk.colors.textSub)
        }
        Tick(picked, 20.dp)
    }
}

@Composable
private fun whatHappens(row: PlanRow): String {
    val folder = pathLabel(row.folder)
    return when (row.kind) {
        PlanKind.Move, PlanKind.Mixed -> stringResource(Res.string.to_folder, folder)
        PlanKind.Rename -> stringResource(Res.string.was_named, row.path.substringAfterLast('/'))
        PlanKind.Bin -> stringResource(Res.string.to_the_bin)
        PlanKind.Copy -> stringResource(Res.string.copy_to, folder)
        PlanKind.Zip -> {
            val files = (row.action as? PlannedAction.Zip)?.paths?.size ?: 1
            stringResource(Res.string.into_zip, pluralStringResource(Res.plurals.files, files, files))
        }
        PlanKind.Unzip -> stringResource(Res.string.unpack_to, folder)
        PlanKind.NewFolder -> stringResource(Res.string.brand_new, pathLabel(row.path.substringBeforeLast('/', "")))
    }
}

/** "12 files", or folders when that is all it is about. */
@Composable
private fun howMany(rows: List<PlanRow>, kind: PlanKind): String {
    val count = if (kind == PlanKind.Zip) rows.sumOf { (it.action as? PlannedAction.Zip)?.paths?.size ?: 1 } else rows.size
    val words = when {
        kind == PlanKind.Zip || rows.none { it.isFolder } -> Res.plurals.files
        rows.all { it.isFolder } -> Res.plurals.folders_count
        else -> Res.plurals.items
    }
    return pluralStringResource(words, count, grouped(count))
}

@Composable
private fun second(kind: PlanKind, rows: List<PlanRow>): String = when (kind) {
    PlanKind.Move, PlanKind.Copy -> {
        val folders = rows.map { it.folder }.distinct().size
        stringResource(Res.string.headline_second, pluralStringResource(Res.plurals.folders_count, folders, folders))
    }
    PlanKind.Rename -> stringResource(Res.string.second_rename)
    PlanKind.Bin -> stringResource(Res.string.second_bin)
    PlanKind.Zip -> stringResource(Res.string.second_zip)
    PlanKind.Unzip -> stringResource(Res.string.second_unzip)
    PlanKind.NewFolder -> stringResource(Res.string.second_new)
    PlanKind.Mixed -> stringResource(Res.string.second_mixed)
}

@Composable
private fun yes(kind: PlanKind, rows: Int): String = when (kind) {
    PlanKind.Move -> pluralStringResource(Res.plurals.do_move, rows)
    PlanKind.Rename -> pluralStringResource(Res.plurals.do_rename, rows)
    PlanKind.Copy -> pluralStringResource(Res.plurals.do_copy, rows)
    PlanKind.NewFolder -> pluralStringResource(Res.plurals.do_new, rows)
    PlanKind.Bin -> stringResource(Res.string.do_bin)
    PlanKind.Zip -> stringResource(Res.string.do_zip)
    PlanKind.Unzip -> stringResource(Res.string.do_unzip)
    PlanKind.Mixed -> stringResource(Res.string.do_mixed)
}

@Composable
private fun progress(at: PlanProgress): String = at.percent?.takeIf { at.total <= 2 }?.let { stringResource(Res.string.doing_percent, it) }
    ?: stringResource(Res.string.doing_n_of_n, at.done, at.total)
