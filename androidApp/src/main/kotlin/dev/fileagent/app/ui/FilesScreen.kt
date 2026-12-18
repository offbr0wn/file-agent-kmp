package dev.fileagent.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import dev.fileagent.app.PlaceType
import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.Dp
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.AutoMode
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material.icons.outlined.Undo
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.fileagent.app.PlaceConfig
import dev.fileagent.app.R
import dev.fileagent.app.autotidy.AutoTidyIntent
import dev.fileagent.app.files.LandingWhy
import androidx.compose.material3.pulltorefresh.pullToRefresh
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import dev.fileagent.app.chat.ChatIntent
import dev.fileagent.app.chat.ChatState
import dev.fileagent.app.files.FileKind
import dev.fileagent.app.files.FileSort
import dev.fileagent.app.files.FilesEffect
import dev.fileagent.app.files.ClipMode
import dev.fileagent.app.files.FilesIntent
import dev.fileagent.app.files.FilesState
import dev.fileagent.app.files.FilesViewModel
import dev.fileagent.app.files.NameDialog
import dev.fileagent.app.files.FilesNote
import dev.fileagent.app.files.ResourceFilesText
import androidx.compose.ui.platform.LocalContext
import dev.fileagent.app.nas.NasIntent
import dev.fileagent.fs.FileEntry
import androidx.compose.foundation.lazy.grid.items as gridItems

/** Hooks the file manager up to its [FilesViewModel] and to the app (viewer, places, closing). */
@Composable
fun FilesRoute(
    chat: ChatUi,
    s: ChatState,
    nas: NasUi,
    tidy: AutoTidyUi,
    onTabsShown: (Boolean) -> Unit = {},
    vm: FilesViewModel = viewModel(factory = FilesViewModel.Factory),
) {
    val files by vm.state.collectAsStateWithLifecycle()
    // Once per opening (not again after a rotation): start fresh in the last folder.
    var opened by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!opened) {
            opened = true
            // Coming back to a folder that's already loaded: let the page finish sliding in before
            // reading storage again, so the refresh doesn't fight the animation for frames.
            if (files.entries != null) kotlinx.coroutines.delay(PAGE_MS.toLong())
            vm.onIntent(s.filesStart?.let { FilesIntent.OpenAt(it) } ?: FilesIntent.Opened)
            nas.onIntent(NasIntent.CheckOnline)
        }
    }
    // Files is already open and the AI asks for another folder: go there.
    var lastStart by rememberSaveable { mutableStateOf(s.filesStart) }
    LaunchedEffect(s.filesStart) {
        val start = s.filesStart
        if (start != null && start != lastStart) vm.onIntent(FilesIntent.OpenAt(start))
        lastStart = start
    }
    // Search and quick filters only look in the folders ticked for the chat.
    LaunchedEffect(s.chatPlaces) { vm.onIntent(FilesIntent.SetScope(s.chatPlaces)) }
    var showFolders by rememberSaveable { mutableStateOf(false) }
    if (showFolders) FoldersSheet(chat, s, nas, forFiles = true) { showFolders = false }
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(vm) {
        vm.effects.collect { effect ->
            when (effect) {
                FilesEffect.Close -> chat.onIntent(ChatIntent.ShowFiles(false))
                is FilesEffect.TidyFolder -> {
                    // The plan shows in the chat, so go there to review it.
                    chat.onIntent(ChatIntent.QuickSortFolder(effect.path))
                    chat.onIntent(ChatIntent.ShowFiles(false))
                }
                is FilesEffect.Share -> shareFiles(context, effect.paths.mapNotNull(chat.localFileFor))
            }
        }
    }
    // Opening a folder pushes it in from the right; going up slides it back out.
    AnimatedContent(
        files,
        contentKey = { it.path },
        transitionSpec = {
            val deeper = targetState.path.length > initialState.path.length
            pushTransition(forward = deeper)
        },
        label = "folder",
    ) { shown ->
    FilesScreen(
        shown,
        s.places,
        nas.state.offline,
        vm::onIntent,
        onView = LocalFileViewer.current,
        localFile = chat.localFileFor,
        onTabsShown = onTabsShown,
        onChooseFolders = { showFolders = true },
        autoTidy = { path -> if (tidy.state.isOn(path)) tidy.state.folders.first { it.path == path }.byMonth else null },
        onAutoTidy = { path, on -> tidy.onIntent(AutoTidyIntent.SetOn(path, on)) },
    )
    }
}

/**
 * A plain file manager over the saved places (phone folders and NAS shares).
 * Tap to open, tick to pick, then move, rename or bin. Every change can be undone.
 */
@OptIn(ExperimentalFoundationApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun FilesScreen(
    s: FilesState,
    places: List<PlaceConfig>,
    nasOffline: Set<String>,
    onIntent: (FilesIntent) -> Unit,
    onView: (String) -> Unit,
    localFile: (String) -> java.io.File?,
    onTabsShown: (Boolean) -> Unit = {},
    onChooseFolders: () -> Unit = {},
    /** Auto-tidy for a folder: null when off, else whether it sorts by month. */
    autoTidy: (String) -> Boolean? = { null },
    onAutoTidy: (path: String, on: Boolean) -> Unit = { _, _ -> },
) {
    val c = LocalSui.current
    val atRoot = s.atRoot
    val picking = s.picking
    val busy = s.busy != null
    val words = rememberFilesText()
    val showTabs = !picking && s.clip.isEmpty()
    val fly = LocalFlyAway.current
    // The note that came after the last move to the bin, so Undo on it can bring the files back.
    var binning by remember { mutableStateOf(false) }
    var binnedNote by remember { mutableStateOf<FilesNote?>(null) }
    LaunchedEffect(s.note) {
        if (binning && s.note != null) {
            binnedNote = s.note
            binning = false
        }
    }

    fun back() = onIntent(FilesIntent.Back)
    BackHandler { back() }

    val glass = LocalGlass.current.on
    val backdrop = rememberGlassBackdrop()
    val density = LocalDensity.current
    var topHeight by remember { mutableStateOf(0.dp) }
    var bottomHeight by remember { mutableStateOf(0.dp) }
    // Glass: the top bar and the action bar float over the list, which scrolls on under them.
    val top = if (glass) topHeight else 0.dp
    val bottomPad = if (glass) maxOf(MainTabsClearance, bottomHeight + 12.dp) else MainTabsClearance

    Column(Modifier.fillMaxSize().background(c.page).safeDrawingPadding()) {
        // ---- top bar
        val bar: @Composable () -> Unit = {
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
                if (picking) {
                    // The count rolls up or down as files are ticked.
                    AnimatedContent(
                        s.picked.size,
                        transitionSpec = {
                            val up = targetState > initialState
                            (slideInVertically(tween(SuiMotion.MOVE, easing = SuiMotion.Ease)) { if (up) it else -it } + fadeIn(tween(SuiMotion.FADE))) togetherWith
                                (slideOutVertically(tween(SuiMotion.MOVE, easing = SuiMotion.Ease)) { if (up) -it else it } + fadeOut(tween(SuiMotion.FADE)))
                        },
                        label = "pickedCount",
                    ) { n ->
                        Text(stringResource(R.string.chat_picked, n), style = SuiType.title, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                } else {
                    Text(
                        if (atRoot) stringResource(R.string.chat_files) else s.path.substringAfterLast('/'),
                        style = SuiType.title,
                        color = c.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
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
                BarIcon(
                    if (s.grid) Icons.AutoMirrored.Outlined.ViewList else Icons.Outlined.GridView,
                    stringResource(if (s.grid) R.string.files_show_list else R.string.files_show_grid),
                ) {
                    onIntent(FilesIntent.ToggleGrid)
                }
                BarIcon(Icons.Outlined.CreateNewFolder, stringResource(R.string.files_new_folder), enabled = !busy) {
                    onIntent(FilesIntent.StartNewFolder)
                }
                // Phone folders only: a NAS may be off the Wi-Fi in the evening.
                val local = places.firstOrNull { it.name == s.path.substringBefore('/') }?.type == PlaceType.Local
                if (local) FolderMenu(autoTidy(s.path)) { onAutoTidy(s.path, it) }
            }
        }

        if (!atRoot && !picking) FilterRow(s.sort, s.kind, onIntent)
        }

        val notices: @Composable () -> Unit = {
        if (busy) {
            Column(Modifier.padding(horizontal = SuiSpace.page, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(s.busy?.let(words::busy).orEmpty(), style = SuiType.labelSm, color = c.textSub)
                LinearProgressIndicator(Modifier.fillMaxWidth().height(4.dp).clip(SuiShape.pill), color = c.brand, trackColor = c.tile)
            }
        }
        s.error?.let {
            Text(
                words.error(it),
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
                Text(words.note(note), style = SuiType.labelSm, color = c.text, modifier = Modifier.weight(1f))
                // Only when the line reports a change ("Already here" changed nothing).
                if (s.undoAt != null) {
                    PillButton(stringResource(R.string.files_undo), {
                        // Undoing a move to the bin: the files pop back out of the bin into their rows.
                        if (note == binnedNote) fly.bringBack()
                        onIntent(FilesIntent.Undo)
                    }, icon = Icons.Outlined.Undo, small = true, enabled = !busy)
                }
            }
        }

        }
        if (!glass) {
            bar()
            notices()
        }

        // ---- bottom bar
        val bottomBar: @Composable () -> Unit = {
        if (s.clip.isNotEmpty()) {
            val copying = s.clipMode == ClipMode.Copy
            CarriedStack(s.clip.map { it.substringAfterLast('/') }, Modifier.padding(start = SuiSpace.pad, end = SuiSpace.pad, top = 8.dp))
            // Move or copy: the switch picks which, and the big button says exactly what will happen.
            Box(Modifier.padding(start = SuiSpace.pad, end = SuiSpace.pad, top = SuiSpace.inner)) {
                Segmented(
                    listOf(ClipMode.Move, ClipMode.Copy),
                    s.clipMode,
                    label = {
                        when (it) {
                            ClipMode.Move -> stringResource(R.string.files_move)
                            ClipMode.Copy -> stringResource(R.string.files_copy)
                        }
                    },
                    onPick = { onIntent(FilesIntent.SetClipMode(it)) },
                )
            }
            Row(Modifier.fillMaxWidth().padding(SuiSpace.pad), horizontalArrangement = Arrangement.spacedBy(SuiSpace.inner)) {
                PillButton(stringResource(R.string.model_cancel), { onIntent(FilesIntent.CancelClip) })
                PillButton(
                    when {
                        atRoot -> stringResource(R.string.files_open_a_folder)
                        copying -> stringResource(R.string.files_copy_here, s.clip.size)
                        else -> stringResource(R.string.files_move_here, s.clip.size)
                    },
                    { onIntent(FilesIntent.Paste) },
                    Modifier.weight(1f),
                    icon = if (copying) Icons.Outlined.ContentCopy else Icons.Outlined.DriveFileMove,
                    primary = true,
                    enabled = !atRoot && !busy,
                )
            }
        } else if (picking) {
            // Only phone files can be shared; NAS files would need copying to the phone first.
            val canShare = s.picked.all { p -> s.entries.orEmpty().any { it.path == p && !it.isDir } && localFile(p) != null }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = SuiSpace.inner, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PickAction(Icons.Outlined.DriveFileMove, stringResource(R.string.files_move_or_copy), enabled = !busy) {
                    onIntent(FilesIntent.Cut)
                }
                if (s.picked.size == 1) {
                    PickAction(Icons.Outlined.Edit, stringResource(R.string.files_rename), enabled = !busy) {
                        onIntent(FilesIntent.StartRename(s.picked.first()))
                    }
                }
                if (canShare) {
                    PickAction(Icons.Outlined.Share, stringResource(R.string.files_share), enabled = !busy) {
                        onIntent(FilesIntent.SharePicked)
                    }
                }
                // One picked zip unzips; anything else zips into one new file.
                val oneZip = s.picked.singleOrNull()?.let { p -> s.entries.orEmpty().any { it.path == p && !it.isDir && it.extension == "zip" } } == true
                PickAction(
                    if (oneZip) Icons.Outlined.Unarchive else Icons.Outlined.FolderZip,
                    if (oneZip) stringResource(R.string.files_unzip) else stringResource(R.string.files_zip),
                    enabled = !busy,
                ) {
                    onIntent(FilesIntent.ZipPicked)
                }
                PickAction(Icons.Outlined.DeleteOutline, stringResource(R.string.settings_bin), danger = true, enabled = !busy) {
                    fly.launch(s.picked, FlyTo.Bin)
                    binning = true
                    onIntent(FilesIntent.BinPicked)
                }
            }
        }
        }

        // ---- list
        val entries = s.shown
        val landing = s.landing
        // A renamed file keeps its old key for now, so its row glides to its new place instead of
        // fading out and back in. Only while the old path isn't in the list again.
        val keyOf: (String) -> String = run {
            // Most of the time nothing was just renamed: skip building a set of every path.
            if (landing?.from.isNullOrEmpty()) return@run { p: String -> p }
            val here = entries.orEmpty().mapTo(HashSet()) { it.path }
            val from = landing?.from.orEmpty().filterValues { it !in here }
            ({ p -> from[p] ?: p })
        }
        val pullState = rememberPullToRefreshState()
        Box(Modifier.weight(1f).fillMaxWidth()) {
        Box(
            Modifier.fillMaxSize().glassSource(backdrop, c.page).pullToRefresh(
                isRefreshing = s.refreshing,
                state = pullState,
                enabled = !atRoot && !picking && s.clip.isEmpty() && !busy && entries != null,
                onRefresh = { onIntent(FilesIntent.Refresh) },
            ),
        ) {
            when {
                atRoot && !picking -> FilesHome(s, places, nasOffline, onIntent, onView, localFile, onChooseFolders, top = top)
                entries == null -> SkeletonRows(6, Modifier.padding(top = 8.dp + top), inset = SuiSpace.page)
                entries.isEmpty() -> Column(
                    Modifier.align(Alignment.Center).padding(horizontal = 40.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val empty = !atRoot && !(s.kind != null && s.entries.orEmpty().isNotEmpty())
                    if (empty) EmptyFolderArt()
                    Text(
                        when {
                            atRoot -> stringResource(R.string.files_no_folders_yet_add_one)
                            !empty -> stringResource(R.string.files_no_matches)
                            else -> stringResource(R.string.files_empty_folder)
                        },
                        style = SuiType.body,
                        color = c.textSoft,
                    )
                }
                s.grid && !atRoot -> FileGrid(entries, s.picked, onIntent, onView, localFile, top = top, bottom = bottomPad)
                else -> LazyColumn(contentPadding = PaddingValues(top = 8.dp + top, bottom = bottomPad)) {
                    items(entries, key = { keyOf(it.path) }) { e ->
                        val on = e.path in s.picked
                        val pickLabel = stringResource(R.string.a11y_pick_name, e.name)
                        val arrived = landing != null && e.path in landing.paths
                        fun open() {
                            when {
                                picking && !atRoot -> onIntent(FilesIntent.TogglePick(e.path))
                                e.isDir -> onIntent(FilesIntent.Browse(e.path))
                                else -> onView(e.path)
                            }
                        }
                        Row(
                            softItemModifier().flyAwaySource(e.path)
                                .landIn(
                                    landing?.id,
                                    arrived,
                                    order = if (arrived) entries.filter { it.path in landing?.paths.orEmpty() }.indexOf(e) else 0,
                                    from = when (landing?.why) {
                                        LandingWhy.Moved -> MoveSlide
                                        LandingWhy.Refreshed -> RefreshSlide
                                        else -> 0.dp
                                    },
                                    glow = c.brandLighter,
                                )
                                .fillMaxWidth().heightIn(min = 64.dp)
                                .combinedClickable(
                                    onClick = ::open,
                                    onLongClickLabel = if (atRoot) null else pickLabel,
                                    onLongClick = {
                                        if (!atRoot) onIntent(FilesIntent.TogglePick(e.path))
                                    },
                                )
                                .padding(horizontal = SuiSpace.page, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            when {
                                atRoot -> IconTile(
                                    if (places.firstOrNull { it.name == e.name }?.type ==
                                        PlaceType.Smb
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
                                RollingName(
                                    e.name,
                                    old = if (arrived) landing?.from?.get(e.path)?.substringAfterLast('/') else null,
                                    id = landing?.id,
                                    style = SuiType.label,
                                    color = c.text,
                                )
                                Text(
                                    metaFor(e, atRoot, places, nasOffline),
                                    style = SuiType.bodySm,
                                    color = c.textSoft,
                                    maxLines = 2,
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
                                    ).toggleable(value = on, role = Role.Checkbox) {
                                        onIntent(FilesIntent.TogglePick(e.path))
                                    }.semantics { contentDescription = pickLabel },
                                    contentAlignment = Alignment.Center,
                                ) { Box(Modifier.clearAndSetSemantics {}) { RoundTick(on) } }
                            }
                        }
                    }
                }
            }
        }
        CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
            if (!atRoot && !picking && s.clip.isEmpty() && !busy && s.entries.orEmpty().isNotEmpty()) {
                TidyButton(
                    Modifier.align(Alignment.BottomEnd).padding(end = SuiSpace.page, bottom = if (showTabs) MainTabsClearance else SuiSpace.page),
                ) { onIntent(FilesIntent.TidyHere) }
            }
            Box(Modifier.fillMaxSize().padding(top = top)) {
                RefreshBadge(pullState, s.refreshing, s.refreshed?.id, s.refreshed?.found ?: 0)
            }
            // The tabs float over the list, which scrolls behind them. While picking or moving,
            // the action bar takes the bottom instead. The bar is drawn over the whole app.
            SideEffect { onTabsShown(showTabs) }
            if (glass) {
                Column(Modifier.align(Alignment.TopCenter).fillMaxWidth().onSizeChanged { topHeight = with(density) { it.height.toDp() } }) {
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)
                            .glassSurface(RoundedCornerShape(28.dp), 6.dp),
                    ) { bar() }
                    notices()
                }
                if (s.clip.isNotEmpty() || picking) {
                    Column(
                        Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                            .onSizeChanged { bottomHeight = with(density) { it.height.toDp() } }
                            .padding(start = 12.dp, end = 12.dp, bottom = 12.dp)
                            .glassSurface(RoundedCornerShape(28.dp), 8.dp),
                    ) { bottomBar() }
                }
            }
        }
        }

        if (!glass) bottomBar()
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
                    d.problem?.let(words::problem),
                    onClose = close,
                    onEdit = edited,
                    onSave = save,
                )
            is NameDialog.Zip -> NameBox(
                stringResource(R.string.files_name_zip),
                d.suggested,
                stringResource(R.string.files_zip),
                d.problem?.let(words::problem),
                onClose = close,
                onEdit = edited,
                onSave = save,
            )
            is NameDialog.NewFolder -> NameBox(
                stringResource(R.string.files_new_folder),
                "",
                stringResource(R.string.files_make),
                d.problem?.let(words::problem),
                onClose = close,
                onEdit = edited,
                onSave = save,
            )
        }
    }
}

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
private fun metaFor(e: FileEntry, atRoot: Boolean, places: List<PlaceConfig>, nasOffline: Set<String>): String = when {
    atRoot -> placeMeta(e, places, nasOffline)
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
private fun FilterRow(sort: FileSort, kind: FileKind?, onIntent: (FilesIntent) -> Unit) {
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
private fun FolderMenu(tidy: Boolean?, onAutoTidy: (Boolean) -> Unit) {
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
private fun sortName(sort: FileSort): String = stringResource(
    when (sort) {
        FileSort.Name -> R.string.files_sort_name
        FileSort.Newest -> R.string.files_sort_newest
        FileSort.Largest -> R.string.files_sort_largest
    },
)

@Composable
private fun kindName(kind: FileKind): String = stringResource(
    when (kind) {
        FileKind.Photos -> R.string.files_kind_photos
        FileKind.Videos -> R.string.files_kind_videos
        FileKind.Documents -> R.string.files_kind_documents
        FileKind.Installers -> R.string.files_kind_installers
    },
)

@Composable
private fun KindChip(label: String, on: Boolean, onClick: () -> Unit) {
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
private fun FileGrid(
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
                        FileTile(e.name, localFile(e.path), size = maxWidth)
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
private fun TidyButton(modifier: Modifier, onClick: () -> Unit) {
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
private fun androidx.compose.foundation.layout.RowScope.PickAction(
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
    Column(
        Modifier.weight(1f).heightIn(min = 60.dp).clip(RoundedCornerShape(16.dp))
            .background((if (danger && enabled) c.errorLighter else c.tile).copy(alpha = if (LocalGlass.current.on) 0.6f else 1f))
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
private fun shareFiles(context: android.content.Context, files: List<java.io.File>) {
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
private fun rememberFilesText(): ResourceFilesText {
    val res = LocalContext.current.resources
    return remember(res) { ResourceFilesText(res) }
}
