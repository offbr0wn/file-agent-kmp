package dev.fileagent.app.ui

import dev.fileagent.app.PlaceType
import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.VideoFile
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.fileagent.app.PlaceConfig
import dev.fileagent.app.R
import dev.fileagent.app.files.FilesIntent
import dev.fileagent.app.files.FilesState
import dev.fileagent.app.files.FindFilter
import dev.fileagent.fs.FileEntry

/**
 * The top of Files: search over every place, quick filters, the places with how much is in
 * each, and the newest files. Search results open in the viewer.
 */
@Composable
internal fun FilesHome(
    s: FilesState,
    places: List<PlaceConfig>,
    nasOffline: Set<String>,
    onIntent: (FilesIntent) -> Unit,
    onView: (String) -> Unit,
    localFile: (String) -> java.io.File?,
    onChooseFolders: () -> Unit = {},
    /** Room at the top for a top bar floating over the page (Glass). */
    top: androidx.compose.ui.unit.Dp = 0.dp,
) {
    val c = LocalSui.current
    Column(Modifier.fillMaxSize().padding(top = top)) {
        SearchBox(s.query, onIntent)
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = SuiSpace.page, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FindFilter.entries.forEach { f -> FindChip(f, s.find == f) { onIntent(FilesIntent.Find(f)) } }
        }
        val found = s.found
        if (found != null && s.placeNames.isNotEmpty()) ScopeRow(s, places, onChooseFolders)
        LazyColumn(
            Modifier.weight(1f),
            contentPadding = PaddingValues(start = SuiSpace.page, end = SuiSpace.page, top = 8.dp, bottom = MainTabsClearance),
        ) {
            if (s.indexing && s.searching && found.isNullOrEmpty()) {
                // A search taking a moment: the glass drifts over placeholder rows.
                item { SearchingPlaceholder() }
            } else if (s.indexing && (found != null || s.recent.isEmpty())) {
                item {
                    Row(Modifier.padding(4.dp, 0.dp, 4.dp, 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(14.dp), color = c.textSoft, strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.files_looking), style = SuiType.bodySm, color = c.textSoft)
                    }
                }
            }
            if (found != null) {
                item {
                    SectionLabel(
                        when (val f = s.find) {
                            null -> stringResource(R.string.files_matches_for, s.query.trim())
                            else -> findLabel(f)
                        },
                    )
                }
                if (found.isEmpty() && !s.indexing) {
                    item {
                        if (s.narrowed) {
                            NothingInScope(s, onIntent)
                        } else {
                            Column {
                                NoMatchGlass(Modifier.padding(4.dp, 8.dp))
                                Text(
                                    stringResource(R.string.files_no_results),
                                    style = SuiType.body,
                                    color = c.textSoft,
                                    modifier = Modifier.padding(4.dp),
                                )
                            }
                        }
                    }
                }
                // Row by row, so only the results on screen are drawn, however many there are.
                if (found.isNotEmpty()) fileCardRows(found, onView, localFile)
            } else {
                val entries = s.entries
                if (entries != null && entries.isEmpty()) {
                    item { Text(stringResource(R.string.files_no_folders_yet_add_one), style = SuiType.body, color = c.textSoft) }
                } else if (entries != null) {
                    val unticked = s.untickedPlaces
                    val listed = if (s.showUnticked) entries else entries.filter { it.name !in unticked }
                    item { SectionLabel(stringResource(R.string.files_your_places)) }
                    item {
                        ListCard {
                            listed.forEachIndexed { i, e ->
                                if (i > 0) ListDivider(SuiSpace.pad + 44.dp + SuiSpace.inner)
                                val nas = places.firstOrNull { it.name == e.name }?.type == PlaceType.Smb
                                val count = s.counts[e.name]
                                val where = placeMeta(e, places, nasOffline)
                                ListRow(
                                    e.name,
                                    if (count !=
                                        null
                                    ) {
                                        "$where · ${pluralStringResource(
                                            R.plurals.files_items,
                                            count,
                                            java.text.NumberFormat.getIntegerInstance().format(count),
                                        )}"
                                    } else {
                                        where
                                    },
                                    leading = {
                                        if (nas) {
                                            IconTile(Icons.Outlined.Dns, c.successDark, c.successLighter, size = 44.dp)
                                        } else {
                                            IconTile(Icons.Outlined.PhoneAndroid, size = 44.dp)
                                        }
                                    },
                                    onClick = { onIntent(FilesIntent.Browse(e.path)) },
                                    trailing = {
                                        Icon(Icons.Outlined.ChevronRight, null, tint = c.textSoft, modifier = Modifier.size(20.dp))
                                    },
                                )
                            }
                        }
                    }
                    val hidden = unticked.filter { name -> entries.any { it.name == name } }
                    if (hidden.isNotEmpty()) item { HiddenPlacesRow(hidden, s.showUnticked, onIntent) }
                }
                if (s.recent.isNotEmpty()) {
                    item { Spacer(Modifier.height(SuiSpace.section)) }
                    item { SectionLabel(stringResource(R.string.files_recently_added)) }
                    item { FileCard(s.recent, onView, localFile) }
                }
            }
        }
    }
}

/** "DCIM and HDD 1 are hidden in this chat · Show": the places not ticked for the chat, and a way to list them. */
@Composable
private fun HiddenPlacesRow(hidden: List<String>, shown: Boolean, onIntent: (FilesIntent) -> Unit) {
    val c = LocalSui.current
    val names = when (hidden.size) {
        1 -> hidden[0]
        2 -> stringResource(R.string.files_places_two, hidden[0], hidden[1])
        else -> null
    }
    val text = when {
        shown && names != null -> pluralStringResource(R.plurals.files_places_not_in_chat_named, hidden.size, names)
        shown -> pluralStringResource(R.plurals.files_places_not_in_chat, hidden.size, hidden.size)
        names != null -> pluralStringResource(R.plurals.files_places_hidden_named, hidden.size, names)
        else -> pluralStringResource(R.plurals.files_places_hidden, hidden.size, hidden.size)
    }
    val action = stringResource(if (shown) R.string.files_places_hide else R.string.files_places_show)
    Row(
        Modifier.fillMaxWidth().padding(start = 4.dp, top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = SuiType.bodySm, color = c.textSub, modifier = Modifier.weight(1f, fill = false))
        Box(
            Modifier.height(SuiSpace.tap).clip(SuiShape.pill)
                .clickable(role = Role.Button) { onIntent(FilesIntent.ShowUnticked(!shown)) }
                .padding(horizontal = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(action, style = SuiType.labelSm, color = c.brandDark)
        }
    }
}

/** Where search is looking, e.g. "Download" or "Download + 1". */
@Composable
private fun scopeLabel(s: FilesState): String {
    val looking = s.lookingIn
    return when {
        !s.narrowed && looking.size > 1 -> stringResource(R.string.files_scope_all)
        looking.size <= 1 -> looking.firstOrNull().orEmpty()
        else -> stringResource(R.string.files_scope_more, looking.first(), looking.size - 1)
    }
}

/** "Looking in [Download ▾]": shows where search looks, and opens the folder ticks. */
@Composable
private fun ScopeRow(s: FilesState, places: List<PlaceConfig>, onChooseFolders: () -> Unit) {
    val c = LocalSui.current
    val label = scopeLabel(s)
    val nas = !s.narrowed && s.lookingIn.size > 1 || places.firstOrNull { it.name == s.lookingIn.firstOrNull() }?.type == PlaceType.Smb
    val action = stringResource(R.string.files_change_scope, label)
    Row(
        Modifier.padding(start = SuiSpace.page, end = SuiSpace.page, top = 2.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.files_looking_in), style = SuiType.bodySm, color = c.textSub)
        Spacer(Modifier.width(10.dp))
        Row(
            Modifier.height(SuiSpace.tapSm).clip(SuiShape.pill).background(c.card)
                .border(1.dp, c.stroke, SuiShape.pill)
                .clickable(onClickLabel = action, role = Role.Button, onClick = onChooseFolders)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(if (nas) Icons.Outlined.Dns else Icons.Outlined.PhoneAndroid, null, tint = c.brand, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(label, style = SuiType.labelSm, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.width(4.dp))
            Icon(Icons.Outlined.KeyboardArrowDown, null, tint = c.textSub, modifier = Modifier.size(18.dp))
        }
    }
}

/** Nothing in the ticked folders: say where we looked and offer one look everywhere. */
@Composable
private fun NothingInScope(s: FilesState, onIntent: (FilesIntent) -> Unit) {
    val c = LocalSui.current
    Column(
        Modifier.fillMaxWidth().clip(SuiShape.card).background(c.card).border(1.dp, c.cardEdge, SuiShape.card).padding(SuiSpace.pad),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(stringResource(R.string.files_nothing_in, scopeLabel(s)), style = SuiType.label, color = c.text)
        if (s.find == FindFilter.BigFiles) {
            Text(stringResource(R.string.files_nothing_big), style = SuiType.bodySm, color = c.textSub)
        }
        Spacer(Modifier.height(8.dp))
        val all = s.placeNames.size
        PillButton(pluralStringResource(R.plurals.files_look_everywhere, all, all), { onIntent(FilesIntent.LookEverywhere) }, small = true)
    }
}

@Composable
private fun SearchBox(query: String, onIntent: (FilesIntent) -> Unit) {
    val c = LocalSui.current
    Row(
        Modifier.padding(horizontal = SuiSpace.page, vertical = 4.dp).fillMaxWidth().height(48.dp)
            .clip(SuiShape.pill).background(c.tile).padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Search, null, tint = c.textSoft, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) Text(stringResource(R.string.files_search_hint), style = SuiType.body, color = c.textSoft)
            BasicTextField(
                query,
                { onIntent(FilesIntent.Search(it)) },
                singleLine = true,
                textStyle = SuiType.body.copy(color = c.text),
                cursorBrush = SolidColor(c.primary),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (query.isNotEmpty()) {
            val label = stringResource(R.string.files_clear_search)
            Box(
                Modifier.size(SuiSpace.tap).clip(CircleShape).clickable(onClickLabel = label) { onIntent(FilesIntent.Search("")) },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Outlined.Close, label, tint = c.textSub, modifier = Modifier.size(20.dp)) }
        }
    }
}

@Composable
private fun FindChip(f: FindFilter, on: Boolean, onClick: () -> Unit) {
    val c = LocalSui.current
    val label = findLabel(f)
    val icon = when (f) {
        FindFilter.Photos -> Icons.Outlined.Image
        FindFilter.Videos -> Icons.Outlined.VideoFile
        FindFilter.Documents -> Icons.Outlined.Description
        FindFilter.Installers -> Icons.Outlined.Android
        FindFilter.BigFiles -> Icons.Outlined.BarChart
    }
    val (fg, bg) = when {
        on -> c.onStrong to c.strong
        else -> chipColors(f)
    }
    Row(
        Modifier.height(SuiSpace.tapSm).clip(SuiShape.pill).background(bg)
            .selectable(selected = on, role = Role.Tab, onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = fg, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, style = SuiType.labelSm, color = fg, modifier = Modifier.wrapContentHeight())
    }
}

@Composable
private fun findLabel(f: FindFilter): String = stringResource(
    when (f) {
        FindFilter.Photos -> R.string.files_kind_photos
        FindFilter.Videos -> R.string.files_kind_videos
        FindFilter.Documents -> R.string.files_kind_documents
        FindFilter.Installers -> R.string.files_kind_installers
        FindFilter.BigFiles -> R.string.files_find_big
    },
)

@Composable
private fun chipColors(f: FindFilter): Pair<androidx.compose.ui.graphics.Color, androidx.compose.ui.graphics.Color> {
    val c = LocalSui.current
    return when (f) {
        FindFilter.Photos -> c.brandDark to c.brandLighter
        FindFilter.Videos -> c.infoDark to c.infoLighter
        FindFilter.Installers -> c.successDark to c.successLighter
        else -> c.text to c.tile
    }
}

/** Files from anywhere: name, then which folder and how big. Tap opens the viewer. */
@Composable
private fun FileCard(files: List<FileEntry>, onView: (String) -> Unit, localFile: (String) -> java.io.File?) {
    ListCard {
        files.forEachIndexed { i, f ->
            if (i > 0) ListDivider()
            ListRow(
                f.name,
                stringResource(R.string.files_in_place, f.path.substringBeforeLast('/').replace("/", " › "), sizeAndAge(f)),
                leading = { FileTile(f.name, localFile(f.path), f.path) },
                onClick = { onView(f.path) },
            )
        }
    }
}

/**
 * The same card as [FileCard], one lazy row per file, so a long list of results only draws the
 * rows on screen. Each row paints its own slice of the card: rounded top on the first, rounded
 * bottom on the last, the edge line down both sides.
 */
private fun LazyListScope.fileCardRows(files: List<FileEntry>, onView: (String) -> Unit, localFile: (String) -> java.io.File?) {
    itemsIndexed(files, contentType = { _, _ -> "file" }) { i, f ->
        Column(Modifier.cardSlice(first = i == 0, last = i == files.lastIndex)) {
            if (i > 0) ListDivider()
            ListRow(
                f.name,
                stringResource(R.string.files_in_place, f.path.substringBeforeLast('/').replace("/", " › "), sizeAndAge(f)),
                leading = { FileTile(f.name, localFile(f.path), f.path) },
                onClick = { onView(f.path) },
            )
        }
    }
}

/** One row's slice of a [ListCard]: its fill, its corners and its share of the edge line. */
@Composable
private fun Modifier.cardSlice(first: Boolean, last: Boolean): Modifier {
    val c = LocalSui.current
    val r = 24.dp // SuiShape.card
    val shape = RoundedCornerShape(
        topStart = if (first) r else 0.dp,
        topEnd = if (first) r else 0.dp,
        bottomStart = if (last) r else 0.dp,
        bottomEnd = if (last) r else 0.dp,
    )
    val edge = c.cardEdge
    return fillMaxWidth().clip(shape).background(c.card).drawWithContent {
        drawContent()
        val w = 1.dp.toPx()
        val rad = r.toPx()
        // The whole card's outline, stretched past the ends that join other rows and cut to this row.
        val top = if (first) w / 2 else -rad * 2
        val bottom = if (last) size.height - w / 2 else size.height + rad * 2
        clipRect {
            drawRoundRect(
                edge,
                topLeft = Offset(w / 2, top),
                size = Size(size.width - w, bottom - top),
                cornerRadius = CornerRadius(rad - w / 2),
                style = Stroke(w),
            )
        }
    }
}

private fun sizeAndAge(f: FileEntry): String {
    val size = when {
        f.sizeBytes >= 1L shl 30 -> "%.1f GB".format(f.sizeBytes / (1L shl 30).toDouble())
        f.sizeBytes >= 1L shl 20 -> "%.0f MB".format(f.sizeBytes / (1L shl 20).toDouble())
        f.sizeBytes >= 1L shl 10 -> "%.0f KB".format(f.sizeBytes / 1024.0)
        else -> "${f.sizeBytes} B"
    }
    if (f.modifiedMillis <= 0) return size
    val age = DateUtils.getRelativeTimeSpanString(
        f.modifiedMillis,
        System.currentTimeMillis(),
        DateUtils.MINUTE_IN_MILLIS,
        DateUtils.FORMAT_ABBREV_RELATIVE,
    )
    return "$size · $age"
}
