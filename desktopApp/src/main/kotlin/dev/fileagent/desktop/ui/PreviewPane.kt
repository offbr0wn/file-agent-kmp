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
import androidx.compose.foundation.selection.triStateToggleable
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
import dev.fileagent.desktop.res.n_of_n
import dev.fileagent.desktop.res.n_of_n_picked
import dev.fileagent.desktop.res.new_folder
import dev.fileagent.desktop.res.nothing_moved_yet
import dev.fileagent.desktop.res.preview
import org.jetbrains.compose.resources.stringResource

/** A file in the preview. [key] tells it apart from the others. */
data class PreviewFile(
    val key: Any,
    val name: String,
    val sizeBytes: Long,
    val modifiedMillis: Long,
    val picked: Boolean,
    val isFolder: Boolean = false,
)

/** The files that would end up in one folder. */
data class PreviewGroup(val folder: String, val isNew: Boolean, val files: List<PreviewFile>) {
    val picked: Int = files.count { it.picked }
}

/** The middle of the window while a plan waits for a yes: the folders as they would look afterwards. [working] is set once it is carried out. */
@Composable
fun PreviewPane(
    title: String,
    groups: List<PreviewGroup>,
    working: String?,
    onTick: (Any) -> Unit,
    onTickFolder: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val list = rememberLazyListState()
    Column(modifier.fillMaxHeight().background(Desk.colors.card)) {
        Box(Modifier.fillMaxWidth().height(51.dp).padding(horizontal = 20.dp), contentAlignment = Alignment.CenterStart) {
            Line(title, deskText(16, FontWeight.Bold))
        }
        Hairline()
        Banner(groups.sumOf { it.picked }, groups.sumOf { it.files.size }, working)
        Box(Modifier.weight(1f)) {
            LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(8.dp, 4.dp)) {
                groups.forEach { group ->
                    item(key = "folder ${group.folder}") { GroupHeader(group, working == null) { onTickFolder(group.folder) } }
                    items(group.files, key = { it.key }) { file -> PreviewRow(file, working == null) { onTick(file.key) } }
                }
            }
            VerticalScrollbar(rememberScrollbarAdapter(list), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
        }
    }
}

@Composable
private fun Banner(picked: Int, files: Int, working: String?) {
    val c = Desk.colors
    Row(
        Modifier.fillMaxWidth().height(40.dp).background(c.chip).padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (working == null) {
            Line(stringResource(Res.string.preview), deskText(13, FontWeight.Bold), color = c.onChip)
            Line(stringResource(Res.string.nothing_moved_yet), deskText(13, FontWeight.Medium), Modifier.weight(1f), c.onChip)
            Line(
                stringResource(Res.string.n_of_n_picked, grouped(picked), grouped(files)),
                deskText(13, FontWeight.SemiBold),
                color = c.onChip,
            )
        } else {
            Line(working, deskText(13, FontWeight.Bold), color = c.onChip)
        }
    }
}

@Composable
private fun GroupHeader(group: PreviewGroup, enabled: Boolean, onTick: () -> Unit) {
    val c = Desk.colors
    val tick = groupTick(group.picked, group.files.size)
    Row(
        Modifier.fillMaxWidth().height(40.dp).clip(RoundedCornerShape(8.dp))
            .triStateToggleable(tick, enabled, Role.Checkbox, onClick = onTick)
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GroupTick(tick, 18.dp)
        if (isBin(group.folder)) BinTile(24.dp) else FolderTile(24.dp)
        Row(Modifier.weight(1f), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Line(pathLabel(group.folder), deskText(13, FontWeight.Bold), Modifier.weight(1f, fill = false))
            if (group.isNew) {
                Box(
                    Modifier.height(20.dp).background(c.chip, CircleShape).padding(horizontal = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Line(stringResource(Res.string.new_folder), deskText(11, FontWeight.Bold), color = c.onChip)
                }
            }
        }
        Line(
            stringResource(Res.string.n_of_n, grouped(group.picked), grouped(group.files.size)),
            deskText(12, FontWeight.SemiBold),
            color = c.textSub,
        )
    }
}

@Composable
private fun PreviewRow(file: PreviewFile, enabled: Boolean, onTick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(32.dp).clip(RoundedCornerShape(8.dp))
            .toggleable(file.picked, enabled, Role.Checkbox) { onTick() }
            .padding(start = 42.dp, end = 12.dp).alpha(if (file.picked) 1f else 0.55f),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Tick(file.picked, 18.dp)
        if (file.isFolder) FolderTile(24.dp) else FileTile(FileKind.of(file.name), 24.dp)
        FileFacts(file.name, if (file.isFolder) "" else sizeLabel(file.sizeBytes), dayLabel(file.modifiedMillis))
    }
}
