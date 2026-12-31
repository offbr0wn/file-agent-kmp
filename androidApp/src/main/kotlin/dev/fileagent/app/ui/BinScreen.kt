package dev.fileagent.app.ui

import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Undo
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.fileagent.app.R
import dev.fileagent.app.bin.BinGroup
import dev.fileagent.app.bin.BinIntent
import dev.fileagent.app.bin.BinItem
import dev.fileagent.app.bin.BinNote
import dev.fileagent.app.bin.BinSource
import dev.fileagent.app.bin.BinState
import dev.fileagent.app.bin.BinViewModel
import java.io.File

class BinUi(val state: BinState, val onIntent: (BinIntent) -> Unit)

/** Opens the Bin screen with its own ViewModel. [localFileFor] gives phone files their thumbnails. */
@Composable
internal fun BinRoute(localFileFor: (String) -> File?, onClose: () -> Unit) {
    val vm: BinViewModel = viewModel(factory = BinViewModel.Factory)
    val state by vm.state.collectAsStateWithLifecycle()
    // The ViewModel lives as long as the activity, so read the bins each time the screen shows
    // (and on coming back to the app), and forget them when it closes.
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        vm.onIntent(BinIntent.Load)
        onPauseOrDispose { }
    }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { vm.onIntent(BinIntent.Close) } }
    BinScreen(BinUi(state, vm::onIntent), localFileFor, onClose)
}

/** Everything in the bins, grouped by when it was deleted. Put files back or delete them for good. */
@Composable
internal fun BinScreen(bin: BinUi, localFileFor: (String) -> File?, onClose: () -> Unit) {
    val c = LocalSui.current
    val s = bin.state
    var confirm by remember { mutableStateOf<BinIntent?>(null) }
    val fly = LocalFlyAway.current
    BackHandler { if (s.picked.isNotEmpty()) bin.onIntent(BinIntent.ClearPicked) else onClose() }

    // Glass: a floating glass title bar over frosted cards on a slightly greyer page, like Settings.
    val floating = LocalGlass.current.on
    val page = if (floating) frostedPage(c) else c.page
    val backdrop = rememberGlassBackdrop()
    val density = LocalDensity.current
    var topHeight by remember { mutableStateOf(0.dp) }
    CompositionLocalProvider(LocalFrostedCards provides floating) {
    Column(Modifier.fillMaxSize().background(page).safeDrawingPadding()) {
        val bar: @Composable () -> Unit = {
            Row(
                if (floating) {
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).glassSurface(SuiShape.pill, 6.dp).padding(2.dp)
                } else {
                    Modifier.fillMaxWidth().padding(8.dp)
                },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(Icons.Outlined.ArrowBack, stringResource(R.string.settings_back), onClick = onClose)
                if (floating) Text(stringResource(R.string.bin_title), style = SuiType.title, color = c.text, modifier = Modifier.padding(start = 4.dp))
            }
        }
        if (!floating) bar()
        val groups = s.groups
        val top = if (floating) topHeight else 0.dp
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                groups == null -> Box(Modifier.fillMaxSize().padding(top = top).padding(horizontal = SuiSpace.page, vertical = 8.dp)) {
                    ListCard { SkeletonRows(4) }
                }
                groups.isEmpty() -> BinEmpty(Modifier.fillMaxSize().padding(top = top))
                else -> LazyColumn(
                    Modifier.fillMaxSize().glassSource(backdrop, page),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        start = SuiSpace.page,
                        end = SuiSpace.page,
                        top = 8.dp + top,
                        bottom = 8.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(SuiSpace.inner),
                ) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (!floating) BoldHeadline(stringResource(R.string.bin_title), "", size = 40)
                            Text(stringResource(R.string.bin_intro), style = SuiType.bodySm, color = c.textSub)
                        }
                    }
                    items(groups, key = { it.deletedAtMillis }) { g -> Box(softItemModifier()) { BinGroupCard(g, s, bin, localFileFor) } }
                }
            }
            if (floating) {
                Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().onSizeChanged { topHeight = with(density) { it.height.toDp() } }) {
                    CompositionLocalProvider(LocalGlassBackdrop provides backdrop) { bar() }
                }
            }
        }
        s.note?.let { BinNoteBar(it) { bin.onIntent(BinIntent.HideNote) } }
        if (!groups.isNullOrEmpty()) {
            Column(
                if (floating) {
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp).glassSurface(RoundedCornerShape(28.dp), 6.dp)
                        .padding(horizontal = SuiSpace.pad, vertical = SuiSpace.inner)
                } else {
                    Modifier.fillMaxWidth().background(c.card).padding(horizontal = SuiSpace.page, vertical = SuiSpace.inner)
                },
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (s.picked.isEmpty()) {
                    PillButton(
                        stringResource(if (s.running == BinIntent.DeleteAll) R.string.bin_deleting else R.string.bin_delete_all),
                        { confirm = BinIntent.DeleteAll },
                        Modifier.fillMaxWidth(),
                        icon = Icons.Outlined.DeleteOutline,
                        danger = true,
                        enabled = !s.busy,
                        loading = s.running == BinIntent.DeleteAll,
                    )
                } else {
                    val n = s.picked.size
                    Text(pluralStringResource(R.plurals.bin_picked, n, n), style = SuiType.bodySm, color = c.textSub)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PillButton(
                            stringResource(if (s.running == BinIntent.PutBackPicked) R.string.bin_putting_back else R.string.bin_put_back),
                            {
                                fly.launch(s.picked.map { BIN_KEY + it }, FlyTo.Home) { it.removePrefix(BIN_KEY).substringAfterLast('/') }
                                bin.onIntent(BinIntent.PutBackPicked)
                            },
                            Modifier.weight(1f),
                            icon = Icons.Outlined.Undo,
                            primary = true,
                            enabled = !s.busy,
                            loading = s.running == BinIntent.PutBackPicked,
                        )
                        PillButton(
                            stringResource(if (s.running == BinIntent.DeletePicked) R.string.bin_deleting else R.string.bin_delete_for_good),
                            { confirm = BinIntent.DeletePicked },
                            Modifier.weight(1f),
                            icon = Icons.Outlined.DeleteOutline,
                            danger = true,
                            enabled = !s.busy,
                            loading = s.running == BinIntent.DeletePicked,
                        )
                    }
                }
            }
        }
    }
    }

    confirm?.let { intent ->
        val n = if (intent == BinIntent.DeleteAll) s.groups.orEmpty().sumOf { it.items.size } else s.picked.size
        AppDialog(
            onDismissRequest = { confirm = null },
            containerColor = c.card,
            title = { Text(pluralStringResource(R.plurals.bin_delete_title, n, n), style = SuiType.title, color = c.text) },
            text = { Text(pluralStringResource(R.plurals.bin_delete_warning, n), style = SuiType.body, color = c.textSub) },
            confirmButton = {
                PillButton(stringResource(R.string.bin_delete_for_good), {
                    val keys = if (intent == BinIntent.DeleteAll) s.groups.orEmpty().flatMap { g -> g.items.map { it.placePath } } else s.picked
                    fly.launch(keys.map { BIN_KEY + it }, FlyTo.Shredder) { it.removePrefix(BIN_KEY).substringAfterLast('/') }
                    bin.onIntent(intent)
                    confirm = null
                }, danger = true, small = true)
            },
            dismissButton = { PillButton(stringResource(R.string.model_cancel), { confirm = null }, primary = true, small = true) },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BinGroupCard(g: BinGroup, s: BinState, bin: BinUi, localFileFor: (String) -> File?) {
    val c = LocalSui.current
    val ctx = LocalContext.current
    val fly = LocalFlyAway.current
    val whenText = remember(g.deletedAtMillis) {
        val day = if (DateUtils.isToday(g.deletedAtMillis)) {
            ctx.getString(R.string.bin_today)
        } else {
            DateUtils.formatDateTime(ctx, g.deletedAtMillis, DateUtils.FORMAT_SHOW_WEEKDAY)
        }
        "$day, " + DateUtils.formatDateTime(ctx, g.deletedAtMillis, DateUtils.FORMAT_SHOW_TIME)
    }
    val source = when (g.source) {
        BinSource.Chat -> stringResource(R.string.bin_from_chat)
        BinSource.Files -> stringResource(R.string.bin_from_files)
        BinSource.Unknown -> null
    }
    val clears = if (g.daysLeft <= 1) stringResource(R.string.bin_clears_soon) else stringResource(R.string.bin_clears_in, g.daysLeft)
    ListCard {
        Row(
            Modifier.fillMaxWidth().padding(start = SuiSpace.pad, end = 12.dp, top = 14.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(whenText, style = SuiType.label, color = c.text)
                // Two pieces in a flow row: when the header is narrow, "clears in 7 days" moves down whole
                // instead of leaving "days" alone on a line.
                FlowRow {
                    if (source != null) Text("$source · ", style = SuiType.bodySm, color = c.textSub)
                    Text(clears, style = SuiType.bodySm, color = c.textSub)
                }
            }
            if (s.picked.isEmpty()) {
                val puttingBack = s.running == BinIntent.PutBackGroup(g.deletedAtMillis)
                PillButton(
                    stringResource(if (puttingBack) R.string.bin_putting_back else R.string.bin_put_back_all),
                    {
                        fly.launch(g.items.map { BIN_KEY + it.placePath }, FlyTo.Home) { it.removePrefix(BIN_KEY).substringAfterLast('/') }
                        bin.onIntent(BinIntent.PutBackGroup(g.deletedAtMillis))
                    },
                    icon = Icons.Outlined.Undo,
                    small = true,
                    enabled = !s.busy,
                    loading = puttingBack,
                )
            }
        }
        g.items.forEachIndexed { i, item ->
            BinFileRow(item, item.placePath in s.picked, localFileFor, canLook = !s.busy) { bin.onIntent(BinIntent.Toggle(item)) }
            if (i < g.items.lastIndex) {
                // The line starts after the icon, so the strip before it takes the rows' own colour: no gap between two picked rows.
                val bothPicked = item.placePath in s.picked && g.items[i + 1].placePath in s.picked
                Box(Modifier.background(if (bothPicked) c.brandLighter else c.card)) { ListDivider() }
            }
        }
    }
}

@Composable
private fun BinFileRow(item: BinItem, picked: Boolean, localFileFor: (String) -> File?, canLook: Boolean, onTick: () -> Unit) {
    val c = LocalSui.current
    val view = LocalFileViewer.current
    val file = remember(item.placePath) { localFileFor(item.placePath) }
    val tickLabel = stringResource(R.string.bin_pick, item.name)
    Row(
        Modifier.flyAwaySource(BIN_KEY + item.placePath).fillMaxWidth().background(if (picked) c.brandLighter else c.card)
            .clickable(onClickLabel = tickLabel, onClick = onTick)
            .heightIn(min = SuiSpace.row).padding(horizontal = SuiSpace.pad, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FileTile(item.name, file, item.placePath, size = 44.dp)
        Spacer(Modifier.width(SuiSpace.inner))
        Column(Modifier.weight(1f)) {
            Text(item.name, style = SuiType.label, color = c.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                stringResource(R.string.bin_from_folder, item.fromFolder, sizeLabel(item.sizeBytes)),
                style = SuiType.bodySm,
                color = c.textSub,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(SuiSpace.inner))
        LookButton(item.name, { view(item.placePath) }, enabled = canLook)
        Spacer(Modifier.width(8.dp))
        RoundTick(picked)
    }
}

@Composable
private fun BinEmpty(modifier: Modifier) {
    val c = LocalSui.current
    Column(
        modifier.fillMaxWidth().padding(horizontal = 40.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        EmptyBinArt()
        Text(stringResource(R.string.bin_empty_title), style = SuiType.title, color = c.text, textAlign = TextAlign.Center)
        Text(stringResource(R.string.bin_empty_body), style = SuiType.body, color = c.textSub, textAlign = TextAlign.Center)
    }
}

@Composable
private fun BinNoteBar(note: BinNote, onHide: () -> Unit) {
    val c = LocalSui.current
    val text = when (note) {
        is BinNote.PutBack -> {
            val main = if (note.folder != null) {
                pluralStringResource(R.plurals.bin_put_back_in, note.count, note.count, note.folder)
            } else {
                pluralStringResource(R.plurals.bin_put_back_done, note.count, note.count)
            }
            if (note.failed > 0) main + " · " + stringResource(R.string.bin_failed, note.failed) else main
        }
        is BinNote.Deleted -> {
            val main = pluralStringResource(R.plurals.bin_deleted_done, note.count, note.count)
            if (note.failed > 0) main + " · " + stringResource(R.string.bin_failed, note.failed) else main
        }
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = SuiSpace.page, vertical = 8.dp).clip(SuiShape.row)
            .background(c.strong).clickable(onClickLabel = stringResource(R.string.bin_hide_note), onClick = onHide)
            .heightIn(min = SuiSpace.tap).padding(horizontal = SuiSpace.pad, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Check, null, tint = c.onStrong, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(text, style = SuiType.labelSm, color = c.onStrong)
    }
}

/** Bin rows fly to the shredder under this prefix, so they never clash with Files rows. */
private const val BIN_KEY = "bin:"
