package dev.fileagent.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.fileagent.app.R
import dev.fileagent.app.chat.ChatIntent

/**
 * Files the AI showed, as a picture grid. Tap a picture to open or play it,
 * tick the round mark to pick it, then move the picked ones to the bin.
 */
@Composable
internal fun FilesGrid(
    chat: ChatUi,
    title: String,
    paths: List<String>,
    picks: Set<String>,
    enabled: Boolean,
    onPicked: (Set<String>) -> Unit,
) {
    val c = LocalSui.current
    val viewFile = LocalFileViewer.current
    val ctx = LocalContext.current
    // Ticks live in the chat (saved, and sent to the AI), not just on screen.
    val picked = picks
    fun pick(v: Set<String>) = onPicked(paths.filter { it in v }.toSet())
    var all by remember(paths) { mutableStateOf(false) }
    val shown = if (all) paths else paths.take(12)

    Column(
        Modifier.fillMaxWidth().cardSurface(c, classicEdge = false).padding(SuiSpace.inner),
        verticalArrangement = Arrangement.spacedBy(SuiSpace.inner),
    ) {
        Row(Modifier.padding(start = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    title.ifBlank {
                        pluralStringResource(R.plurals.chat_n_files, paths.size, paths.size)
                    },
                    style = SuiType.label,
                    color = c.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    if (picked.isEmpty()) {
                        stringResource(
                            R.string.chat_tap_to_open_tick_to,
                        )
                    } else {
                        pluralStringResource(R.plurals.chat_picked_ask_me_to_move, picked.size, picked.size)
                    },
                    style = SuiType.bodySm,
                    color = c.textSoft,
                )
            }
            Text(
                if (picked.size == paths.size) stringResource(R.string.chat_none) else stringResource(R.string.chat_all),
                style = SuiType.labelSm,
                color = c.textSub,
                modifier = Modifier.heightIn(min = SuiSpace.tap).clip(SuiShape.pill).clickable(enabled = enabled, role = Role.Button) {
                    pick(if (picked.size == paths.size) emptySet() else paths.toSet())
                }.wrapContentHeight().padding(horizontal = 12.dp),
            )
        }
        shown.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { path ->
                    FileCell(
                        chat,
                        path,
                        on = path in picked,
                        modifier = Modifier.weight(1f),
                        onOpen = { viewFile(path) },
                        onTick = { if (enabled) pick(if (path in picked) picked - path else picked + path) },
                    )
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        if (paths.size > 12) {
            Text(
                if (all) stringResource(R.string.chat_show_fewer) else stringResource(R.string.chat_show_all, paths.size),
                style = SuiType.labelSm,
                color = c.textSub,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().clip(SuiShape.pill).clickable(role = Role.Button) { all = !all }
                    .heightIn(min = SuiSpace.tap).wrapContentHeight(),
            )
        }
        if (picked.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().clip(
                    RoundedCornerShape(24.dp),
                ).background(c.primary).padding(start = 18.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.chat_picked, picked.size),
                    style = SuiType.label.copy(fontWeight = FontWeight.ExtraBold),
                    color = Ink,
                    modifier = Modifier.weight(1f),
                )
                InkButton(stringResource(R.string.chat_move_to_bin), {
                    chat.onIntent(ChatIntent.BinPicked(paths.filter { it in picked }))
                }, Modifier.width(170.dp), enabled = enabled, arrow = false)
            }
        }
    }
}

@Composable
internal fun FileCell(chat: ChatUi, path: String, on: Boolean, modifier: Modifier, onOpen: () -> Unit, onTick: () -> Unit) {
    val c = LocalSui.current
    val ctx = LocalContext.current
    val name = path.substringAfterLast('/')
    val ext = name.substringAfterLast('.', "").lowercase()
    val file = remember(path) { chat.localFileFor(path) }
    val px = with(LocalDensity.current) { 160.dp.roundToPx() }
    val bmp by produceState(peekFileThumb(file, px), path) {
        value = file?.let { loadFileThumb(ctx, it, px) }
    }
    val video = ext in setOf("mp4", "mkv", "mov", "webm", "3gp", "avi", "m4v")
    val pickLabel = stringResource(R.string.a11y_pick_name, name)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(1f).clip(SuiShape.row).background(c.tile)
                .border(if (on) 3.dp else 0.dp, if (on) c.brand else Color.Transparent, SuiShape.row)
                .clickable(onClickLabel = stringResource(R.string.chat_open, name), onClick = onOpen),
            contentAlignment = Alignment.Center,
        ) {
            val img = bmp
            if (img != null) {
                Image(img, contentDescription = name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                Icon(iconForExtension(ext), null, tint = c.textSoft, modifier = Modifier.size(32.dp))
            }
            if (video) {
                Box(
                    Modifier.size(36.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Outlined.PlayArrow, stringResource(R.string.chat_play), tint = Color.White, modifier = Modifier.size(22.dp))
                }
            }
            Box(
                Modifier.align(
                    Alignment.TopEnd,
                ).size(
                    SuiSpace.tapSm,
                ).toggleable(value = on, role = Role.Checkbox, onValueChange = { onTick() })
                    .semantics { contentDescription = pickLabel },
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.clearAndSetSemantics {}.clip(CircleShape).background(if (on) Color.Transparent else Color.Black.copy(alpha = 0.35f))) { RoundTick(on) }
            }
        }
        Text(name, style = SuiType.bodySm, color = c.textSub, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
