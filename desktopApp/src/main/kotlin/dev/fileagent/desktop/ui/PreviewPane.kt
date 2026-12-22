package dev.fileagent.desktop.ui

import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.fileagent.desktop.res.Res
import dev.fileagent.desktop.res.after_the_move
import dev.fileagent.desktop.res.moving_n_of_n
import dev.fileagent.desktop.res.n_of_n_picked
import dev.fileagent.desktop.res.new_folder
import dev.fileagent.desktop.res.nothing_moved_yet
import dev.fileagent.desktop.res.preview
import dev.fileagent.desktop.sort.MoveProgress
import dev.fileagent.desktop.sort.SortFile
import dev.fileagent.desktop.sort.SortGroup
import dev.fileagent.desktop.sort.SortIntent
import dev.fileagent.desktop.sort.SortPreview
import org.jetbrains.compose.resources.stringResource

/** The middle of the window while a plan waits for a yes: the folder as it would look afterwards. */
@Composable
fun PreviewPane(preview: SortPreview, moving: MoveProgress?, onIntent: (SortIntent) -> Unit, modifier: Modifier = Modifier) {
    val list = rememberLazyListState()
    Column(modifier.fillMaxHeight().background(Desk.colors.card)) {
        Box(Modifier.fillMaxWidth().height(51.dp).padding(horizontal = 20.dp), contentAlignment = Alignment.CenterStart) {
            Line(stringResource(Res.string.after_the_move, preview.folder.substringAfterLast('/')), deskText(16, FontWeight.Bold))
        }
        Hairline()
        Banner(preview, moving)
        Box(Modifier.weight(1f)) {
            LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(8.dp, 4.dp)) {
                preview.groups.forEach { group ->
                    item(key = group.folder) { GroupHeader(group) }
                    items(group.files, key = { it.from }) { file ->
                        PreviewRow(file, file.from !in preview.unticked, moving == null) { onIntent(SortIntent.Tick(file.from)) }
                    }
                }
            }
            VerticalScrollbar(rememberScrollbarAdapter(list), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
        }
    }
}

@Composable
private fun Banner(preview: SortPreview, moving: MoveProgress?) {
    val c = Desk.colors
    Row(
        Modifier.fillMaxWidth().height(40.dp).background(c.chip).padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (moving == null) {
            Line(stringResource(Res.string.preview), deskText(13, FontWeight.Bold), color = c.onChip)
            Line(stringResource(Res.string.nothing_moved_yet), deskText(13, FontWeight.Medium), Modifier.weight(1f), c.onChip)
            val picked = stringResource(Res.string.n_of_n_picked, preview.picked.size, preview.files.size)
            Line(picked, deskText(13, FontWeight.SemiBold), color = c.onChip)
        } else {
            Line(stringResource(Res.string.moving_n_of_n, moving.done, moving.total), deskText(13, FontWeight.Bold), color = c.onChip)
        }
    }
}

@Composable
private fun GroupHeader(group: SortGroup) {
    val c = Desk.colors
    Row(
        Modifier.fillMaxWidth().height(36.dp).padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FolderTile(24.dp)
        Line(pathLabel(group.folder), deskText(13, FontWeight.Bold), Modifier.weight(1f, fill = false))
        if (group.isNew) {
            Box(Modifier.height(20.dp).background(c.chip, CircleShape).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                Line(stringResource(Res.string.new_folder), deskText(11, FontWeight.Bold), color = c.onChip)
            }
        }
    }
}

@Composable
private fun PreviewRow(file: SortFile, picked: Boolean, enabled: Boolean, onTick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(32.dp).clip(RoundedCornerShape(8.dp))
            .toggleable(picked, enabled, Role.Checkbox) { onTick() }
            .padding(start = 48.dp, end = 12.dp).alpha(if (picked) 1f else 0.55f),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Tick(picked, 18.dp)
        FileTile(FileKind.of(file.name), 24.dp)
        FileFacts(file.name, sizeLabel(file.sizeBytes), dayLabel(file.modifiedMillis))
    }
}
