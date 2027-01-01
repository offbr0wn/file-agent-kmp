package dev.fileagent.app.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.fileagent.agent.Plan
import dev.fileagent.app.R
import dev.fileagent.app.chat.ChatIntent
import dev.fileagent.app.chat.SpaceCheck
import dev.fileagent.app.chat.SpaceItem
import dev.fileagent.app.chat.SpaceKind
import dev.fileagent.app.chat.spaceSize
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Each group's colour on the bar and its icon tile. */
@Composable
private fun SpaceKind.colors(): Pair<Color, Color> {
    val c = LocalSui.current
    return when (this) {
        SpaceKind.Copies -> c.brandDark to c.brandLighter
        SpaceKind.BigOld -> c.infoDark to c.infoLighter
        SpaceKind.Installers -> c.successDark to c.successLighter
    }
}

@Composable
private fun SpaceKind.barColor(): Color {
    val c = LocalSui.current
    return when (this) {
        SpaceKind.Copies -> c.primary
        SpaceKind.BigOld -> c.accent
        SpaceKind.Installers -> c.successDark
    }
}

private fun SpaceKind.icon() = when (this) {
    SpaceKind.Copies -> Icons.Outlined.ContentCopy
    SpaceKind.BigOld -> Icons.Outlined.BarChart
    SpaceKind.Installers -> iconForExtension("apk")
}

/** While Free up space looks through a folder: what it has done so far, with real progress. */
@Composable
internal fun SpaceChecking(check: SpaceCheck) {
    val c = LocalSui.current
    val p = check.progress
    val name = check.place.substringAfterLast('/')
    val copies = SpaceKind.Copies in check.kinds
    Column(
        Modifier.fillMaxWidth().cardSurface(c).padding(SuiSpace.pad),
        verticalArrangement = Arrangement.spacedBy(SuiSpace.inner),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(Icons.Outlined.CleaningServices, c.brandDark, c.brandLighter)
            Spacer(Modifier.width(SuiSpace.inner))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.space_checking, name), style = SuiType.label, color = c.text)
                Text(
                    stringResource(if (copies) R.string.space_reading_files else R.string.space_looking_everywhere),
                    style = SuiType.bodySm,
                    color = c.textSoft,
                )
            }
        }
        val fraction = if (p.listed && p.lookAlikes > 0) p.compared / p.lookAlikes.toFloat() else null
        if (fraction != null) {
            LinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(SuiShape.pill),
                color = c.primary,
                trackColor = c.tile,
                drawStopIndicator = {},
            )
        } else {
            LinearProgressIndicator(Modifier.fillMaxWidth().height(6.dp).clip(SuiShape.pill), color = c.primary, trackColor = c.tile)
        }
        StepLine(p.listed, pluralStringResource(R.plurals.space_looked_at, p.files, p.files, name))
        if (copies && p.listed && p.lookAlikes > 0) {
            StepLine(p.compared >= p.lookAlikes, stringResource(R.string.space_comparing, p.compared, p.lookAlikes))
        }
        if (copies) Text(stringResource(R.string.space_copies_by_content), style = SuiType.bodySm, color = c.textSoft)
    }
}

@Composable
private fun StepLine(done: Boolean, text: String) {
    val c = LocalSui.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(18.dp), contentAlignment = Alignment.Center) {
            if (done) {
                Icon(Icons.Rounded.Check, null, tint = c.successDark, modifier = Modifier.size(18.dp))
            } else {
                CircularProgressIndicator(Modifier.size(15.dp), color = c.primary, trackColor = c.tile, strokeWidth = 2.dp)
            }
        }
        Text(text, style = SuiType.body, color = if (done) c.text else c.textSub)
    }
}

/**
 * What Free up space found: one total, a bar, and a group each for copies, big old files and
 * installers. Everything starts ticked; open a group to untick single files. One button sends
 * the ticked files to the bin.
 */
@Composable
internal fun FreeSpaceCard(chat: ChatUi, plan: Plan, selected: Set<Int>, enabled: Boolean, applying: String?) {
    val c = LocalSui.current
    val items = remember(plan) { plan.actions.mapIndexedNotNull { i, a -> SpaceItem.of(a)?.let { i to it } } }
    val place = items.firstOrNull()?.second?.path?.substringBefore('/').orEmpty()
    val folder = remember(plan) { commonFolder(items.map { it.second.path }) }
    val ticked = items.filter { it.first in selected }
    val total = ticked.sumOf { it.second.size }
    var open by rememberSaveable(plan.actions.size) { mutableStateOf(items.firstOrNull()?.second?.kind?.key) }

    Column(
        Modifier.fillMaxWidth().cardSurface(c)
            .animateContentSize(tween(SuiMotion.MOVE, easing = SuiMotion.Ease)).padding(SuiSpace.pad),
        verticalArrangement = Arrangement.spacedBy(SuiSpace.inner),
    ) {
        Column {
            Text(
                spaceSize(total),
                style = TextStyle(fontFamily = SuiType.family, fontSize = 30.sp, lineHeight = 34.sp, fontWeight = FontWeight.ExtraBold),
                color = c.text,
            )
            Text(
                pluralStringResource(R.plurals.space_you_can_free, ticked.size, (folder ?: place).substringAfterLast('/'), ticked.size),
                style = SuiType.bodySm,
                color = c.textSub,
            )
        }
        // One bar, a colour per group, sized by what's ticked.
        val byKind = SpaceKind.entries.map { k -> k to ticked.filter { it.second.kind == k }.sumOf { it.second.size } }.filter { it.second > 0 }
        if (byKind.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().height(12.dp).clip(SuiShape.pill), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                byKind.forEach { (k, bytes) ->
                    Box(Modifier.weight(bytes.toFloat().coerceAtLeast(1f)).height(12.dp).background(k.barColor()))
                }
            }
        }
        Column {
            SpaceKind.entries.forEach { kind ->
                val rows = items.filter { it.second.kind == kind }
                if (rows.isNotEmpty()) {
                    SpaceGroup(
                        chat,
                        kind,
                        rows,
                        selected,
                        enabled,
                        canLook = applying == null,
                        open = open == kind.key,
                        onOpen = { open = if (open == kind.key) null else kind.key },
                    )
                }
            }
        }
        val label = when {
            applying != null -> applying
            else -> pluralStringResource(R.plurals.space_move_to_bin, ticked.size, ticked.size)
        }
        PillButton(
            label,
            { chat.onIntent(ChatIntent.ApplyPlan) },
            Modifier.fillMaxWidth(),
            icon = Icons.Outlined.DeleteOutline,
            primary = true,
            enabled = enabled && ticked.isNotEmpty(),
            loading = applying != null,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.AutoMirrored.Outlined.Undo, null, tint = c.textSoft, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.space_bin_keeps), style = SuiType.bodySm, color = c.textSoft, modifier = Modifier.weight(1f))
            if (applying == null) {
                Text(
                    stringResource(R.string.plan_not_now),
                    style = SuiType.labelSm,
                    color = c.textSub,
                    modifier = Modifier.clip(SuiShape.pill).clickable(enabled = enabled, role = Role.Button) { chat.onIntent(ChatIntent.DiscardPlan) }
                        .heightIn(min = SuiSpace.tap).wrapContentHeight().padding(horizontal = 10.dp),
                )
            }
        }
    }
}

/** The folder all [paths] share ("Download"), or null. */
private fun commonFolder(paths: List<String>): String? {
    if (paths.isEmpty()) return null
    var prefix = paths.first().substringBeforeLast('/')
    for (p in paths) while (prefix.isNotEmpty() && !p.startsWith("$prefix/")) prefix = prefix.substringBeforeLast('/', "")
    return prefix.ifEmpty { null }
}

@Composable
private fun SpaceGroup(
    chat: ChatUi,
    kind: SpaceKind,
    rows: List<Pair<Int, SpaceItem>>,
    selected: Set<Int>,
    enabled: Boolean,
    canLook: Boolean,
    open: Boolean,
    onOpen: () -> Unit,
) {
    val c = LocalSui.current
    val on = rows.count { it.first in selected }
    val bytes = rows.filter { it.first in selected }.sumOf { it.second.size }
    val (fg, bg) = kind.colors()
    val title = stringResource(
        when (kind) {
            SpaceKind.Copies -> R.string.space_copies
            SpaceKind.BigOld -> R.string.space_big_old
            SpaceKind.Installers -> R.string.space_installers
        },
    )
    val sub = when {
        on in 1 until rows.size -> stringResource(R.string.space_ticked_of, on, rows.size)
        kind == SpaceKind.Copies -> pluralStringResource(R.plurals.space_extra_copies, rows.size, rows.size)
        kind == SpaceKind.BigOld -> pluralStringResource(R.plurals.space_untouched, rows.size, rows.size)
        else -> pluralStringResource(R.plurals.space_n_installers, rows.size, rows.size)
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = SuiSpace.row).clip(SuiShape.row).clickable(onClick = onOpen),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(SuiSpace.tap).clip(SuiShape.pill)
                .clickable(enabled = enabled) { chat.onIntent(ChatIntent.ToggleGroup(rows.map { it.first })) },
            contentAlignment = Alignment.Center,
        ) { RoundTick(on == rows.size, some = on in 1 until rows.size) }
        IconTile(kind.icon(), fg, bg, size = 36.dp)
        Spacer(Modifier.width(SuiSpace.inner))
        Column(Modifier.weight(1f)) {
            Text(title, style = SuiType.label, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sub, style = SuiType.bodySm, color = c.textSoft, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        Text(spaceSize(bytes), style = SuiType.label.copy(fontWeight = FontWeight.SemiBold), color = c.text)
        Icon(
            if (open) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown,
            stringResource(if (open) R.string.space_hide_files else R.string.space_show_files),
            tint = c.textSoft,
            modifier = Modifier.padding(start = 4.dp).size(22.dp),
        )
    }
    if (open) {
        var all by remember(rows.size) { mutableStateOf(false) }
        val shown = if (all) rows else rows.take(SHOWN)
        val look = planLook(chat)
        Column(
            Modifier.fillMaxWidth().padding(start = SuiSpace.tap, bottom = 6.dp).clip(RoundedCornerShape(16.dp)).background(c.tile)
                .padding(horizontal = 10.dp, vertical = 4.dp),
        ) {
            var lastKeep: String? = null
            shown.forEach { (i, item) ->
                // Copies: the file that stays sits above its extra copies.
                val keep = item.keep
                if (keep != null && keep != lastKeep) {
                    lastKeep = keep
                    KeepRow(keep, item.size, canLook) { look(keep) }
                }
                FileLine(
                    name = item.path.substringAfterLast('/'),
                    meta = when (kind) {
                        SpaceKind.Copies -> {
                            val keepName = item.keep.orEmpty().substringAfterLast('/')
                            // Same name in another folder: say where it is, not "Same as" its own name.
                            if (keepName == item.path.substringAfterLast('/')) {
                                stringResource(R.string.space_same_in, item.path.substringBeforeLast('/').substringAfterLast('/'))
                            } else {
                                stringResource(R.string.space_same_as, keepName)
                            }
                        }
                        SpaceKind.BigOld -> item.modified?.let { stringResource(R.string.space_last_changed, monthYear(it)) }.orEmpty()
                        SpaceKind.Installers -> item.path.substringBeforeLast('/').substringAfterLast('/')
                    },
                    size = item.size,
                    on = i in selected,
                    onTick = if (enabled) ({ chat.onIntent(ChatIntent.Toggle(i)) }) else null,
                    canLook = canLook,
                    onLook = { look(item.path) },
                )
            }
            if (rows.size > SHOWN) {
                Text(
                    if (all) stringResource(R.string.chat_show_fewer) else stringResource(R.string.space_see_all, rows.size),
                    style = SuiType.labelSm,
                    color = c.primary,
                    modifier = Modifier.fillMaxWidth().clip(SuiShape.row).clickable(role = Role.Button) { all = !all }
                        .heightIn(min = SuiSpace.tap).wrapContentHeight(),
                )
            }
        }
    }
}

@Composable
private fun KeepRow(path: String, size: Long, canLook: Boolean, onLook: () -> Unit) {
    val c = LocalSui.current
    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(R.string.space_keep),
            style = SuiType.labelSm.copy(fontWeight = FontWeight.SemiBold),
            color = c.successDark,
            modifier = Modifier.widthIn(min = 28.dp).clip(RoundedCornerShape(8.dp)).background(c.successLighter).padding(horizontal = 7.dp, vertical = 2.dp),
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(path.substringAfterLast('/'), style = SuiType.sub, color = c.textSub, maxLines = 1, overflow = TextOverflow.Ellipsis)
            SizeAndMeta(size, stringResource(R.string.space_kept))
        }
        LookButton(path.substringAfterLast('/'), onLook, tile = c.card, enabled = canLook)
    }
}

@Composable
private fun FileLine(
    name: String,
    meta: String,
    size: Long,
    on: Boolean,
    onTick: (() -> Unit)?,
    canLook: Boolean,
    onLook: () -> Unit,
) {
    val c = LocalSui.current
    var m = Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(SuiShape.row)
    if (onTick != null) m = m.clickable(onClick = onTick)
    Row(m, verticalAlignment = Alignment.CenterVertically) {
        RoundTick(on)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(name, style = SuiType.sub, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            SizeAndMeta(size, meta)
        }
        LookButton(name, onLook, tile = c.card, enabled = canLook)
    }
}

/** "4 MB · same as IMG_2031.jpg": under the name, so the eye has room at the end of the row. */
@Composable
private fun SizeAndMeta(size: Long, meta: String) {
    Text(
        if (meta.isEmpty()) spaceSize(size) else stringResource(R.string.space_size_and, spaceSize(size), meta),
        style = SuiType.bodySm,
        color = LocalSui.current.textSoft,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
}

private fun monthYear(millis: Long): String = SimpleDateFormat("MMM yyyy", Locale.getDefault()).format(Date(millis))

/** Files shown in an open group before "See all". */
private const val SHOWN = 6
