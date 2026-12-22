package dev.fileagent.desktop.ui

import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.fileagent.desktop.files.FilesIntent
import dev.fileagent.desktop.files.FilesProblem
import dev.fileagent.desktop.files.FilesState
import dev.fileagent.desktop.res.Res
import dev.fileagent.desktop.res.back
import dev.fileagent.desktop.res.cannot_open
import dev.fileagent.desktop.res.col_changed
import dev.fileagent.desktop.res.col_name
import dev.fileagent.desktop.res.col_size
import dev.fileagent.desktop.res.empty_folder
import dev.fileagent.desktop.res.folder_status
import dev.fileagent.desktop.res.folders_count
import dev.fileagent.desktop.res.forward
import dev.fileagent.desktop.res.items
import dev.fileagent.desktop.res.loose_files
import dev.fileagent.desktop.res.missing_folder
import dev.fileagent.desktop.res.no_access
import dev.fileagent.desktop.res.no_match
import dev.fileagent.desktop.res.search
import dev.fileagent.desktop.res.search_this_folder
import dev.fileagent.fs.FileEntry
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** Two clicks this close together open the row. */
private const val DOUBLE_CLICK_MILLIS = 400L

/** The middle of the window: what is in the open folder. The files the chat is [about] are lit up. */
@Composable
fun FilesPane(state: FilesState, onIntent: (FilesIntent) -> Unit, modifier: Modifier = Modifier, about: Set<String> = emptySet()) {
    Column(modifier.fillMaxHeight().background(Desk.colors.card)) {
        Toolbar(state, onIntent)
        ColumnNames()
        Box(Modifier.weight(1f).fillMaxWidth()) {
            val message = when {
                state.problem == FilesProblem.NoAccess -> stringResource(Res.string.no_access)
                state.problem == FilesProblem.Missing -> stringResource(Res.string.missing_folder)
                state.entries == null -> null
                state.entries.isEmpty() -> stringResource(Res.string.empty_folder)
                state.shown.isEmpty() -> stringResource(Res.string.no_match, state.query.trim())
                else -> null
            }
            if (message != null) {
                Text(
                    message,
                    Modifier.align(Alignment.Center).width(320.dp),
                    style = deskText(13),
                    color = Desk.colors.textSub,
                    textAlign = TextAlign.Center,
                )
            } else {
                // A new list for each folder, so it opens at its top.
                key(state.path) { FileList(state, about, onIntent) }
            }
        }
        StatusBar(state)
    }
}

@Composable
private fun Toolbar(state: FilesState, onIntent: (FilesIntent) -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(51.dp).padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(Icons.Back, stringResource(Res.string.back), { onIntent(FilesIntent.Back) }, enabled = state.back.isNotEmpty())
        IconButton(Icons.Forward, stringResource(Res.string.forward), {
            onIntent(FilesIntent.Forward)
        }, enabled = state.forward.isNotEmpty())
        Line(state.path.substringAfterLast('/'), deskText(16, FontWeight.Bold), Modifier.weight(1f).padding(horizontal = 6.dp))
        SearchBox(state.query) { onIntent(FilesIntent.Search(it)) }
    }
    Hairline()
}

@Composable
private fun SearchBox(query: String, onChange: (String) -> Unit) {
    val c = Desk.colors
    val label = stringResource(Res.string.search_this_folder)
    Row(
        Modifier.width(190.dp).height(32.dp).background(c.tile, CircleShape).padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Search, null, Modifier.size(15.dp), tint = c.textSub)
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) Line(stringResource(Res.string.search), deskText(13), color = c.textSub)
            BasicTextField(
                query,
                onChange,
                Modifier.fillMaxWidth().semantics { contentDescription = label },
                singleLine = true,
                textStyle = deskText(13).copy(color = c.text),
                cursorBrush = SolidColor(c.primary),
            )
        }
    }
}

@Composable
private fun ColumnNames() {
    Row(
        Modifier.fillMaxWidth().height(31.dp).padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GroupLabel(stringResource(Res.string.col_name), Modifier.weight(1f).padding(start = 38.dp))
        Line(
            stringResource(Res.string.col_size),
            deskText(12, FontWeight.SemiBold),
            Modifier.width(80.dp),
            Desk.colors.textSub,
            TextAlign.End,
        )
        Line(
            stringResource(Res.string.col_changed),
            deskText(12, FontWeight.SemiBold),
            Modifier.width(96.dp),
            Desk.colors.textSub,
            TextAlign.End,
        )
    }
    Hairline()
}

@Composable
private fun FileList(state: FilesState, about: Set<String>, onIntent: (FilesIntent) -> Unit) {
    val list = rememberLazyListState()
    fun open(entry: FileEntry) = onIntent(if (entry.isDir) FilesIntent.Open(entry.path) else FilesIntent.OpenFile(entry.path))
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(8.dp, 6.dp)) {
            items(state.shown, key = { it.path }) { entry ->
                val items = state.itemCounts[entry.path]
                FileRow(
                    name = entry.name,
                    size = if (entry.isDir) {
                        items?.let {
                            pluralStringResource(Res.plurals.items, it, it)
                        }.orEmpty()
                    } else {
                        sizeLabel(entry.sizeBytes)
                    },
                    changed = dayLabel(entry.modifiedMillis),
                    on = entry.path == state.selected,
                    lit = entry.path in about,
                    onSelect = { onIntent(FilesIntent.Select(entry.path)) },
                    onOpen = { open(entry) },
                ) { if (entry.isDir) FolderTile(26.dp) else FileTile(FileKind.of(entry.name), 26.dp) }
            }
        }
        VerticalScrollbar(rememberScrollbarAdapter(list), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
    }
}

/** A click highlights the row. A double click, or Enter, opens it. */
@Composable
private fun FileRow(
    name: String,
    size: String,
    changed: String,
    on: Boolean,
    lit: Boolean,
    onSelect: () -> Unit,
    onOpen: () -> Unit,
    icon: @Composable () -> Unit,
) {
    val c = Desk.colors
    var lastClick by remember { mutableLongStateOf(0L) }
    Row(
        Modifier.fillMaxWidth().height(40.dp).clip(RoundedCornerShape(8.dp))
            .background(
                if (lit) {
                    c.chip
                } else if (on) {
                    c.tile
                } else {
                    c.card
                },
            )
            .onPreviewKeyEvent { e ->
                val enter = e.key == Key.Enter || e.key == Key.NumPadEnter
                if (enter && e.type == KeyEventType.KeyDown) onOpen()
                enter
            }
            .clickable {
                val now = System.currentTimeMillis()
                if (now - lastClick < DOUBLE_CLICK_MILLIS) onOpen() else onSelect()
                lastClick = now
            }
            .semantics { selected = on }
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon()
        FileFacts(name, size, changed)
    }
}

@Composable
private fun StatusBar(state: FilesState) {
    Hairline()
    Box(Modifier.fillMaxWidth().height(35.dp).padding(horizontal = 20.dp), contentAlignment = Alignment.CenterStart) {
        val entries = state.entries
        val text = when {
            state.problem == FilesProblem.CannotOpen -> stringResource(Res.string.cannot_open)
            entries == null || state.problem != null -> ""
            else -> {
                val folders = entries.count { it.isDir }
                val files = entries.size - folders
                stringResource(
                    Res.string.folder_status,
                    pluralStringResource(Res.plurals.folders_count, folders, folders),
                    pluralStringResource(Res.plurals.loose_files, files, files),
                    sizeLabel(entries.totalSize()),
                )
            }
        }
        Line(text, deskText(12, FontWeight.Medium), color = Desk.colors.textSub)
    }
}
