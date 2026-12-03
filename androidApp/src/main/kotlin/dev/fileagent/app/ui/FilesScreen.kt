package dev.fileagent.app.ui

import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Undo
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.fileagent.app.PlaceConfig
import dev.fileagent.app.R
import dev.fileagent.app.chat.ChatIntent
import dev.fileagent.app.chat.ChatState
import dev.fileagent.app.files.FilesEffect
import dev.fileagent.app.files.FilesIntent
import dev.fileagent.app.files.FilesState
import dev.fileagent.app.files.FilesViewModel
import dev.fileagent.app.files.NameDialog
import dev.fileagent.app.nas.NasIntent
import dev.fileagent.fs.FileEntry

/** Hooks the file manager up to its [FilesViewModel] and to the app (viewer, places, closing). */
@Composable
fun FilesRoute(
    chat: ChatUi,
    s: ChatState,
    nas: NasUi,
    tabs: @Composable () -> Unit = {},
    vm: FilesViewModel = viewModel(factory = FilesViewModel.Factory),
) {
    val files by vm.state.collectAsStateWithLifecycle()
    // Once per opening (not again after a rotation): start fresh in the last folder.
    var opened by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!opened) {
            opened = true
            vm.onIntent(FilesIntent.Opened)
            nas.onIntent(NasIntent.CheckOnline)
        }
    }
    LaunchedEffect(vm) {
        vm.effects.collect { effect ->
            when (effect) {
                FilesEffect.Close -> chat.onIntent(ChatIntent.ShowFiles(false))
            }
        }
    }
    FilesScreen(
        files,
        s.places,
        nas.state.offline,
        vm::onIntent,
        onView = LocalFileViewer.current,
        localFile = chat.localFileFor,
        tabs = tabs,
    )
}

/**
 * A plain file manager over the saved places (phone folders and NAS shares).
 * Tap to open, tick to pick, then move, rename or bin. Every change can be undone.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FilesScreen(
    s: FilesState,
    places: List<PlaceConfig>,
    nasOffline: Set<String>,
    onIntent: (FilesIntent) -> Unit,
    onView: (String) -> Unit,
    localFile: (String) -> java.io.File?,
    tabs: @Composable () -> Unit = {},
) {
    val c = LocalSui.current
    val atRoot = s.atRoot
    val picking = s.picking
    val busy = s.busy != null

    fun back() = onIntent(FilesIntent.Back)
    BackHandler { back() }

    Column(Modifier.fillMaxSize().background(c.page).safeDrawingPadding()) {
        // ---- top bar
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            // Files is a tab now, so the list of places has no back arrow.
            if (picking || !atRoot) {
                BarIcon(
                    if (picking) Icons.Outlined.Close else Icons.Outlined.ArrowBack,
                    if (picking) stringResource(R.string.files_clear_picks) else stringResource(R.string.settings_back),
                ) {
                    back()
                }
            }
            Column(Modifier.weight(1f).padding(horizontal = if (picking || !atRoot) 4.dp else 12.dp)) {
                Text(
                    when {
                        picking -> stringResource(R.string.chat_picked, s.picked.size)
                        atRoot -> stringResource(R.string.chat_files)
                        else -> s.path.substringAfterLast('/')
                    },
                    style = SuiType.title,
                    color = c.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!atRoot && !picking && s.path.contains('/')) {
                    Text(
                        s.path.substringBeforeLast('/').replace("/", " › "),
                        style = SuiType.bodySm,
                        color = c.textSoft,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (picking) {
                Text(
                    stringResource(R.string.chat_all),
                    style = SuiType.labelSm,
                    color = c.textSub,
                    modifier = Modifier.clip(SuiShape.pill).clickable {
                        onIntent(FilesIntent.PickAll)
                    }.padding(horizontal = 12.dp, vertical = 8.dp),
                )
            } else if (!atRoot) {
                BarIcon(Icons.Outlined.CreateNewFolder, stringResource(R.string.files_new_folder), enabled = !busy) {
                    onIntent(FilesIntent.StartNewFolder)
                }
            }
        }

        if (busy) {
            Column(Modifier.padding(horizontal = SuiSpace.page, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(s.busy.orEmpty(), style = SuiType.labelSm, color = c.textSub)
                LinearProgressIndicator(Modifier.fillMaxWidth().height(4.dp).clip(SuiShape.pill), color = c.brand, trackColor = c.tile)
            }
        }
        s.error?.let {
            Text(
                it,
                style = SuiType.bodySm,
                color = c.errorDark,
                modifier = Modifier.padding(horizontal = SuiSpace.page, vertical = 8.dp).fillMaxWidth()
                    .clip(SuiShape.row).background(c.errorLighter).padding(SuiSpace.inner),
            )
        }
        s.note?.let { note ->
            Row(
                Modifier.padding(horizontal = SuiSpace.page, vertical = 8.dp).fillMaxWidth().clip(SuiShape.row).background(c.tile)
                    .padding(start = SuiSpace.pad, end = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(note, style = SuiType.labelSm, color = c.text, modifier = Modifier.weight(1f))
                PillButton(stringResource(R.string.files_undo), {
                    onIntent(FilesIntent.Undo)
                }, icon = Icons.Outlined.Undo, small = true, enabled = !busy)
            }
        }

        // ---- list
        val entries = s.entries
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                entries == null -> LinearProgressIndicator(Modifier.fillMaxWidth().height(3.dp), color = c.textSoft, trackColor = c.tile)
                entries.isEmpty() -> Text(
                    if (atRoot) stringResource(R.string.files_no_folders_yet_add_one) else stringResource(R.string.files_empty_folder),
                    style = SuiType.body,
                    color = c.textSoft,
                    modifier = Modifier.align(Alignment.Center),
                )
                else -> LazyColumn(contentPadding = PaddingValues(vertical = 8.dp)) {
                    items(entries, key = { it.path }) { e ->
                        val on = e.path in s.picked
                        fun open() {
                            when {
                                picking && !atRoot -> onIntent(FilesIntent.TogglePick(e.path))
                                e.isDir -> onIntent(FilesIntent.Browse(e.path))
                                else -> onView(e.path)
                            }
                        }
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 64.dp)
                                .combinedClickable(onClick = ::open, onLongClick = {
                                    if (!atRoot) onIntent(FilesIntent.TogglePick(e.path))
                                })
                                .padding(horizontal = SuiSpace.page, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            when {
                                atRoot -> IconTile(
                                    if (places.firstOrNull { it.name == e.name }?.type ==
                                        "smb"
                                    ) {
                                        Icons.Outlined.Dns
                                    } else {
                                        Icons.Outlined.PhoneAndroid
                                    },
                                    size = 44.dp,
                                )
                                e.isDir -> IconTile(Icons.Outlined.Folder, c.brandDark, c.brandLighter, size = 44.dp)
                                else -> FileTile(e.name, localFile(e.path), size = 44.dp)
                            }
                            Spacer(Modifier.width(SuiSpace.inner))
                            Column(Modifier.weight(1f)) {
                                Text(e.name, style = SuiType.label, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    metaFor(e, atRoot, places, nasOffline),
                                    style = SuiType.bodySm,
                                    color = c.textSoft,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (!atRoot) {
                                Spacer(Modifier.width(SuiSpace.inner))
                                Box(
                                    Modifier.size(
                                        SuiSpace.tap,
                                    ).clip(
                                        CircleShape,
                                    ).clickable(
                                        onClickLabel = if (on) stringResource(R.string.chat_unpick) else stringResource(R.string.chat_pick),
                                    ) {
                                        onIntent(FilesIntent.TogglePick(e.path))
                                    },
                                    contentAlignment = Alignment.Center,
                                ) { RoundTick(on) }
                            }
                        }
                    }
                }
            }
        }

        // ---- bottom bar
        if (s.clip.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().padding(SuiSpace.pad), horizontalArrangement = Arrangement.spacedBy(SuiSpace.inner)) {
                PillButton(stringResource(R.string.model_cancel), { onIntent(FilesIntent.CancelClip) })
                PillButton(
                    if (atRoot) stringResource(R.string.files_open_a_folder) else stringResource(R.string.files_move_here, s.clip.size),
                    { onIntent(FilesIntent.Paste) },
                    Modifier.weight(1f),
                    icon = Icons.Outlined.DriveFileMove,
                    primary = true,
                    enabled = !atRoot && !busy,
                )
            }
        } else if (picking) {
            Row(Modifier.fillMaxWidth().padding(SuiSpace.pad), horizontalArrangement = Arrangement.spacedBy(SuiSpace.inner)) {
                PillButton(stringResource(R.string.files_move), {
                    onIntent(FilesIntent.Cut)
                }, Modifier.weight(1f), icon = Icons.Outlined.DriveFileMove, enabled = !busy)
                if (s.picked.size == 1) {
                    PillButton(stringResource(R.string.files_rename), {
                        onIntent(FilesIntent.StartRename(s.picked.first()))
                    }, Modifier.weight(1f), icon = Icons.Outlined.Edit, enabled = !busy)
                }
                PillButton(
                    stringResource(R.string.settings_bin),
                    { onIntent(FilesIntent.BinPicked) },
                    Modifier.weight(1f),
                    icon = Icons.Outlined.DeleteOutline,
                    danger = true,
                    enabled = !busy,
                )
            }
        }
        tabs()
    }

    s.nameDialog?.let { d ->
        val close = { onIntent(FilesIntent.CloseNameDialog) }
        val edited = { onIntent(FilesIntent.NameEdited) }
        val save = { name: String -> onIntent(FilesIntent.SubmitName(name)) }
        when (d) {
            is NameDialog.Rename ->
                NameBox(
                    stringResource(R.string.files_rename),
                    d.path.substringAfterLast('/'),
                    stringResource(R.string.files_rename),
                    d.problem,
                    onClose = close,
                    onEdit = edited,
                    onSave = save,
                )
            is NameDialog.NewFolder -> NameBox(
                stringResource(R.string.files_new_folder),
                "",
                stringResource(R.string.files_make),
                d.problem,
                onClose = close,
                onEdit = edited,
                onSave = save,
            )
        }
    }
}

@Composable
private fun metaFor(e: FileEntry, atRoot: Boolean, places: List<PlaceConfig>, nasOffline: Set<String>): String = when {
    atRoot -> places.firstOrNull { it.name == e.name }.let { p ->
        when {
            p == null || p.type != "smb" -> stringResource(R.string.files_phone)
            p.host in nasOffline -> stringResource(R.string.files_nas_offline)
            else -> stringResource(R.string.files_nas_named, p.server.ifBlank { p.host })
        }
    }
    e.isDir -> stringResource(R.string.files_folder)
    else -> {
        val date = if (e.modifiedMillis > 0) {
            " · " + DateUtils.getRelativeTimeSpanString(
                e.modifiedMillis,
                System.currentTimeMillis(),
                DateUtils.DAY_IN_MILLIS,
                DateUtils.FORMAT_ABBREV_RELATIVE,
            )
        } else {
            ""
        }
        fileSize(e.sizeBytes) + date
    }
}

private fun fileSize(bytes: Long): String = when {
    bytes >= 1L shl 30 -> "%.1f GB".format(bytes / (1L shl 30).toDouble())
    bytes >= 1L shl 20 -> "%.0f MB".format(bytes / (1L shl 20).toDouble())
    bytes >= 1L shl 10 -> "%.0f KB".format(bytes / 1024.0)
    else -> "$bytes B"
}

@Composable
private fun BarIcon(icon: ImageVector, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    val c = LocalSui.current
    Box(
        Modifier.size(SuiSpace.tap).clip(CircleShape).clickable(enabled = enabled, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = label, tint = if (enabled) c.textSub else c.textSoft, modifier = Modifier.size(22.dp)) }
}

/** Asks for a name. [problem] is why the last name was refused; the box closes once one is taken. */
@Composable
private fun NameBox(
    title: String,
    start: String,
    action: String,
    problem: String?,
    onClose: () -> Unit,
    onEdit: () -> Unit,
    onSave: (String) -> Unit,
) {
    val c = LocalSui.current
    var name by remember { mutableStateOf(start) }
    AlertDialog(
        onDismissRequest = onClose,
        containerColor = c.card,
        title = { Text(title, style = SuiType.title, color = c.text) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        onEdit()
                    },
                    singleLine = true,
                    shape = SuiShape.control,
                    modifier = Modifier.fillMaxWidth(),
                )
                problem?.let { Text(it, style = SuiType.bodySm, color = c.errorDark) }
            }
        },
        confirmButton = {
            PillButton(action, { onSave(name) }, primary = true, small = true, enabled = name.isNotBlank())
        },
        dismissButton = { PillButton(stringResource(R.string.model_cancel), onClose, small = true) },
    )
}
