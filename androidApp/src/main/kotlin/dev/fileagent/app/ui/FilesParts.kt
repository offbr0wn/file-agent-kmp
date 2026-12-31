package dev.fileagent.app.ui

import dev.fileagent.app.PlaceType
import android.text.format.DateUtils
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.AutoMode
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.fileagent.app.PlaceConfig
import dev.fileagent.app.R
import dev.fileagent.app.files.FileKind
import dev.fileagent.app.files.FileSort
import dev.fileagent.app.files.FilesIntent
import dev.fileagent.app.files.ResourceFilesText
import androidx.compose.ui.platform.LocalContext
import dev.fileagent.fs.FileEntry
import androidx.compose.foundation.lazy.grid.items as gridItems

/** "Phone", "NAS · HOME-NAS" or "NAS offline" for a place. */
@Composable
internal fun placeMeta(e: FileEntry, places: List<PlaceConfig>, nasOffline: Set<String>): String =
    places.firstOrNull { it.name == e.name }.let { p ->
        when {
            p == null || p.type != PlaceType.Smb -> stringResource(R.string.files_phone)
            p.host in nasOffline -> stringResource(R.string.files_nas_offline)
            else -> stringResource(R.string.files_nas_named, p.server.ifBlank { p.host })
        }
    }

@Composable
internal fun metaFor(e: FileEntry, atRoot: Boolean, places: List<PlaceConfig>, nasOffline: Set<String>): String = when {
    atRoot -> placeMeta(e, places, nasOffline)
    e.isDir -> stringResource(R.string.files_folder)
    else -> {
        val date = if (e.modifiedMillis > 0) {
            " · " + DateUtils.getRelativeTimeSpanString(
                e.modifiedMillis,
                System.currentTimeMillis(),
                DateUtils.DAY_IN_MILLIS,
                // "Dec 2, 2025", not "December 2, 2025": fits beside the size on small phones.
                DateUtils.FORMAT_ABBREV_RELATIVE or DateUtils.FORMAT_ABBREV_MONTH,
            )
        } else {
            ""
        }
        fileSize(e.sizeBytes) + date
    }
}

internal fun fileSize(bytes: Long): String = when {
    bytes >= 1L shl 30 -> "%.1f GB".format(bytes / (1L shl 30).toDouble())
    bytes >= 1L shl 20 -> "%.0f MB".format(bytes / (1L shl 20).toDouble())
    bytes >= 1L shl 10 -> "%.0f KB".format(bytes / 1024.0)
    else -> "$bytes B"
}

@Composable
internal fun BarIcon(icon: ImageVector, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    val c = LocalSui.current
    Box(
        Modifier.size(SuiSpace.tap).clip(CircleShape).clickable(enabled = enabled, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = label, tint = if (enabled) c.textSub else c.textSoft, modifier = Modifier.size(22.dp)) }
}

/** Asks for a name. [problem] is why the last name was refused; the box closes once one is taken. */
@Composable
internal fun NameBox(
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
    AppDialog(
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

/** Sort menu and the kind chips, under the top bar inside a folder. */
@Composable
internal fun FilterRow(sort: FileSort, kind: FileKind?, onIntent: (FilesIntent) -> Unit) {
    val c = LocalSui.current
    var open by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = SuiSpace.page, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val sortLabel = sortName(sort)
        Box {
            Row(
                Modifier.height(SuiSpace.tapSm).clip(SuiShape.pill).background(c.card).border(1.dp, c.stroke, SuiShape.pill)
                    .clickable(onClickLabel = stringResource(R.string.files_sort_by, sortLabel)) { open = true }
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.AutoMirrored.Outlined.Sort, null, tint = c.textSub, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(sortLabel, style = SuiType.labelSm, color = c.text)
            }
            AppMenu(open, onDismissRequest = { open = false }, containerColor = c.card) {
                FileSort.entries.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(sortName(option), style = SuiType.label, color = c.text) },
                        trailingIcon = if (option == sort) {
                            { Icon(Icons.Outlined.Check, null, tint = c.primary) }
                        } else {
                            null
                        },
                        onClick = {
                            open = false
                            onIntent(FilesIntent.SetSort(option))
                        },
                    )
                }
            }
        }
        KindChip(stringResource(R.string.files_kind_all), kind == null) { onIntent(FilesIntent.SetKind(null)) }
        FileKind.entries.forEach { k ->
            KindChip(kindName(k), kind == k) { onIntent(FilesIntent.SetKind(k)) }
        }
    }
}

/** The folder's ⋮ menu: an Auto-tidy switch ([tidy] is null when off, else whether it sorts by month). */
@Composable
internal fun FolderMenu(tidy: Boolean?, onAutoTidy: (Boolean) -> Unit) {
    val c = LocalSui.current
    var open by remember { mutableStateOf(false) }
    Box {
        BarIcon(Icons.Outlined.MoreVert, stringResource(R.string.files_more)) { open = true }
        AppMenu(open, onDismissRequest = { open = false }, containerColor = c.card) {
            DropdownMenuItem(
                text = {
                    Column {
                        Text(stringResource(R.string.auto_tidy_title), style = SuiType.label, color = c.text)
                        Text(
                            stringResource(
                                when (tidy) {
                                    null -> R.string.auto_tidy_menu_off
                                    true -> R.string.auto_tidy_menu_month
                                    false -> R.string.auto_tidy_menu_kind
                                },
                            ),
                            style = SuiType.bodySm,
                            color = c.textSoft,
                        )
                    }
                },
                leadingIcon = { Icon(Icons.Outlined.AutoMode, null, tint = c.primary) },
                trailingIcon = { TidySwitch(tidy != null, onChange = null) },
                onClick = { onAutoTidy(tidy == null) },
            )
        }
    }
}

@Composable
internal fun sortName(sort: FileSort): String = stringResource(
    when (sort) {
        FileSort.Name -> R.string.files_sort_name
        FileSort.Newest -> R.string.files_sort_newest
        FileSort.Largest -> R.string.files_sort_largest
    },
)

@Composable
internal fun kindName(kind: FileKind): String = stringResource(
    when (kind) {
        FileKind.Photos -> R.string.files_kind_photos
        FileKind.Videos -> R.string.files_kind_videos
        FileKind.Documents -> R.string.files_kind_documents
        FileKind.Installers -> R.string.files_kind_installers
    },
)

@Composable
internal fun KindChip(label: String, on: Boolean, onClick: () -> Unit) {
    val c = LocalSui.current
    Text(
        label,
        style = SuiType.labelSm,
        color = if (on) c.onStrong else c.text,
        modifier = Modifier.height(SuiSpace.tapSm).clip(SuiShape.pill).background(if (on) c.strong else c.tile)
            .selectable(selected = on, role = Role.Tab, onClick = onClick)
            .wrapContentHeight(Alignment.CenterVertically).padding(horizontal = 14.dp),
    )
}

/** Three across, with real previews for photos, videos and apps. Tap opens, long press picks. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun FileGrid(
    entries: List<FileEntry>,
    picked: Set<String>,
    onIntent: (FilesIntent) -> Unit,
    onView: (String) -> Unit,
    localFile: (String) -> java.io.File?,
    top: Dp = 0.dp,
    bottom: Dp = MainTabsClearance,
) {
    val c = LocalSui.current
    LazyVerticalGrid(
        GridCells.Fixed(3),
        contentPadding = PaddingValues(start = SuiSpace.page, end = SuiSpace.page, top = 8.dp + top, bottom = bottom),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        gridItems(entries, key = { it.path }) { e ->
            val on = e.path in picked
            val pickLabel = stringResource(R.string.a11y_pick_name, e.name)
            Column(
                Modifier.flyAwaySource(e.path).combinedClickable(
                    onClick = { if (e.isDir) onIntent(FilesIntent.Browse(e.path)) else onView(e.path) },
                    onLongClickLabel = pickLabel,
                    onLongClick = { onIntent(FilesIntent.TogglePick(e.path)) },
                ),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(1f)) {
                    if (e.isDir) {
                        IconTile(Icons.Outlined.Folder, c.brandDark, c.brandLighter, size = maxWidth)
                    } else {
                        FileTile(e.name, localFile(e.path), e.path, size = maxWidth)
                    }
                    if (on) Box(Modifier.align(Alignment.TopEnd).padding(6.dp)) { RoundTick(true) }
                }
                Text(e.name, style = SuiType.bodySm, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Sorts the open folder by type, without AI. The plan shows in the chat for review. */
@Composable
internal fun TidyButton(modifier: Modifier, onClick: () -> Unit) {
    val c = LocalSui.current
    // Glass: a glass button with an orange mark, like the other floating parts.
    val glass = LocalGlass.current.on
    val fg = if (glass) c.text else Ink
    Row(
        (if (glass) modifier.height(56.dp).glassSurface(SuiShape.pill, 6.dp) else modifier.height(56.dp).shadow(6.dp, SuiShape.pill).clip(SuiShape.pill).background(c.primary))
            .clickable(onClick = onClick).padding(horizontal = 22.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.AutoAwesome, null, tint = if (glass) c.primary else Ink, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(stringResource(R.string.files_tidy_this_folder), style = SuiType.label, color = fg)
    }
}

/** One action in the bar shown while files are picked: icon over a short label. */
@Composable
internal fun androidx.compose.foundation.layout.RowScope.PickAction(
    icon: ImageVector,
    label: String,
    danger: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val c = LocalSui.current
    val fg = when {
        !enabled -> c.textSoft
        danger -> c.errorDark
        else -> c.text
    }
    // The dark theme's soft red is see-through already, so glass may only make a fill clearer, never more solid.
    val fill = if (danger && enabled) c.errorLighter else c.tile
    Column(
        Modifier.weight(1f).heightIn(min = 60.dp).clip(RoundedCornerShape(16.dp))
            .background(if (LocalGlass.current.on) fill.copy(alpha = minOf(fill.alpha, 0.6f)) else fill)
            .clickable(enabled = enabled, onClick = onClick).padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(4.dp))
        // Labels of more than one word may take two lines before they shrink ("Move or copy"
        // on a small phone or with big text). One word stays whole on one line ("Rename").
        FitText(
            label,
            style = SuiType.sub.copy(fontWeight = FontWeight.SemiBold, textAlign = androidx.compose.ui.text.style.TextAlign.Center),
            color = fg,
            modifier = Modifier.padding(horizontal = 4.dp),
            maxLines = if (label.trim().contains(' ')) 2 else 1,
            // With the biggest text on a small phone, four buttons share the row: let the label
            // shrink to 12dp on screen rather than cut it to "Ren…".
            minFontSize = with(androidx.compose.ui.platform.LocalDensity.current) { minOf(11f * fontScale * density, 12.dp.toPx()).toSp() },
        )
    }
}

/** Android's share sheet for phone files, through the app's file provider. */
internal fun shareFiles(context: android.content.Context, files: List<java.io.File>) {
    if (files.isEmpty()) return
    runCatching {
        val uris = ArrayList(files.map { androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.files", it) })
        val types = files.map { android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(it.extension.lowercase()) ?: "*/*" }
        val type =
            types.distinct().singleOrNull() ?: types.map { it.substringBefore('/') }.distinct().singleOrNull()?.let { "$it/*" } ?: "*/*"
        val send = if (uris.size == 1) {
            android.content.Intent(android.content.Intent.ACTION_SEND).putExtra(android.content.Intent.EXTRA_STREAM, uris.first())
        } else {
            android.content.Intent(
                android.content.Intent.ACTION_SEND_MULTIPLE,
            ).putParcelableArrayListExtra(android.content.Intent.EXTRA_STREAM, uris)
        }
        send.setType(type).addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(android.content.Intent.createChooser(send, null))
    }
}

/** Files' words from strings.xml, shared with the "working" notification. */
@Composable
internal fun rememberFilesText(): ResourceFilesText {
    val res = LocalContext.current.resources
    return remember(res) { ResourceFilesText(res) }
}
