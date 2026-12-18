package dev.fileagent.app.ui

import dev.fileagent.app.account.HostedPlan
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.unit.IntOffset
import android.net.Uri
import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.fileagent.app.Provider
import dev.fileagent.app.R
import dev.fileagent.app.account.AccountIntent
import dev.fileagent.app.ai.AiIntent
import dev.fileagent.app.chat.ChatIntent
import dev.fileagent.app.chat.ChatState
import dev.fileagent.app.chat.HomeStats
import dev.fileagent.app.chat.SpaceKind
import kotlinx.coroutines.launch

// ---- chat shell --------------------------------------------------------------------

@Composable
internal fun ChatShell(
    chat: ChatUi,
    s: ChatState,
    nas: NasUi,
    ai: AiUi,
    account: AccountUi,
    settings: SettingsUi,
    tidy: AutoTidyUi,
    onTabsShown: (Boolean) -> Unit = {},
) {
    val c = LocalSui.current
    val glass = LocalGlass.current
    // Glass: frosted cards on a slightly greyer page, like Settings.
    val chatPage = if (glass.on) frostedPage(c) else c.page
    val drawer = rememberDrawerState(DrawerValue.Closed)
    // Counts chats opened from the side menu, so the chat pane knows to play the switch.
    var opened by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    var showFolders by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    val speak = rememberSpeaker()
    fun close() = scope.launch { drawer.close() }
    // Back from Stripe checkout (or anywhere): reload messages left.
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        if (s.provider == dev.fileagent.app.Provider.Hosted) account.onIntent(AccountIntent.Refresh())
        onPauseOrDispose { }
    }

    BackHandler(drawer.isOpen) { close() }
    // Home is the empty chat screen. Back, the logo in the top bar and the logo in the side menu all
    // go there. While the AI is still working the chat can't be left, so Back works as usual.
    val canGoHome = s.items.isNotEmpty() && !s.busy
    fun goHome() = chat.onIntent(ChatIntent.NewChat)
    BackHandler(!drawer.isOpen && canGoHome) { goHome() }
    // Files another app shared: Back takes them out of the box first.
    BackHandler(!drawer.isOpen && s.shared.isNotEmpty() && s.sharedWorking == null) { chat.onIntent(ChatIntent.ClearShared) }

    // No folders yet: ask first. No AI key yet: open Settings (the key is optional for Quick sort).
    fun send(text: String, images: List<Uri>) {
        when {
            s.chatPlaces.isEmpty() && s.shared.isEmpty() -> showFolders = true
            !s.hasApiKey -> chat.onIntent(ChatIntent.ShowSettings(true))
            else -> chat.onIntent(ChatIntent.Send(text, images))
        }
    }

    // The picked model can't see pictures: move to one that can, or open Settings.
    fun switchToVision() {
        val m = ai.state.modelsFor(s.provider).firstOrNull { it.vision == true }
        if (m != null) ai.onIntent(AiIntent.SetModel(s.provider, m.id)) else chat.onIntent(ChatIntent.ShowSettings(true))
    }

    fun quick() {
        if (s.chatPlaces.isEmpty()) showFolders = true else chat.onIntent(ChatIntent.QuickSort)
    }

    fun space(kinds: Set<SpaceKind>) {
        if (s.chatPlaces.isEmpty()) showFolders = true else chat.onIntent(ChatIntent.FreeUpSpace(kinds))
    }

    // Glass: the side menu is a glass card floating over the chat, with a gap all around.
    val menuBackdrop = rememberGlassBackdrop()
    val menuShape = RoundedCornerShape(30.dp)
    ModalNavigationDrawer(
        drawerState = drawer,
        drawerContent = {
            CompositionLocalProvider(LocalGlassBackdrop provides menuBackdrop) {
            ModalDrawerSheet(
                drawerContainerColor = if (glass.on) Color.Transparent else c.sidebar,
                drawerShape = if (glass.on) menuShape else RoundedCornerShape(topEnd = 24.dp, bottomEnd = 24.dp),
                modifier = if (glass.on) {
                    Modifier.width(300.dp).padding(10.dp).glassSurface(menuShape, 8.dp, fillAlpha = 0.6f)
                } else {
                    Modifier.width(300.dp)
                },
            ) {
                Sidebar(
                    s,
                    onHome = {
                        if (canGoHome) goHome()
                        close()
                    },
                    onNew = {
                        chat.onIntent(ChatIntent.NewChat)
                        close()
                    },
                    onOpen = {
                        if (it != s.chatId) opened++
                        chat.onIntent(ChatIntent.OpenChat(it))
                        close()
                    },
                    onDelete = { chat.onIntent(ChatIntent.DeleteChat(it)) },
                    onSettings = {
                        chat.onIntent(ChatIntent.ShowSettings(true))
                        close()
                    },
                )
            }
            }
        },
    ) {
        // The chat runs to the very bottom edge (under the gesture bar); only the top bar and the
        // message box keep clear of the system bars and the keyboard.
        CompositionLocalProvider(LocalFrostedCards provides glass.on) {
        Column(
            Modifier.fillMaxSize().then(if (menuBackdrop != null) Modifier.glassSource(menuBackdrop, chatPage) else Modifier.background(chatPage))
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
        ) {
            val topBar: @Composable () -> Unit = {
                TopBar(
                title = if (s.items.isEmpty()) "" else s.title,
                onMenu = { scope.launch { drawer.open() } },
                onHome = ::goHome.takeIf { canGoHome },
                // Nothing to rename on the empty home screen.
                onRename = { renaming = true }.takeIf { s.chatId != null && s.items.isNotEmpty() },
                usage = if (s.provider == dev.fileagent.app.Provider.Hosted && account.state.hosted.signedUp) {
                    { UsagePill(account.state.hosted) { account.onIntent(AccountIntent.OpenUsage) } }
                } else {
                    null
                },
                )
            }
            // Glass: the top bar floats over the chat too, so it scrolls on under both bars.
            if (!glass.on) topBar()
            val backdrop = rememberGlassBackdrop()
            var topHeight by remember { mutableStateOf(0.dp) }
            val top = if (glass.on) topHeight else 0.dp
            // The message box floats over the chat, which scrolls on behind it, under a soft fade.
            val density = LocalDensity.current
            var composerHeight by remember { mutableStateOf(0.dp) }
            Box(Modifier.weight(1f)) {
                val pane = when {
                    s.sharedAsk != null -> ChatPane.SharedAsk
                    s.items.isEmpty() && !s.busy && s.shared.isNotEmpty() -> ChatPane.SharedIntro
                    s.items.isEmpty() && !s.busy && s.spaceCheck == null -> ChatPane.Home
                    else -> ChatPane.Thread(opened)
                }
                val rise = with(density) { 8.dp.roundToPx() }
                // Starting a chat: Home settles away and the chat rises in. Opening another chat: the old
                // one lifts away and the new one rises in.
                AnimatedContent(
                    targetState = pane,
                    transitionSpec = { chatPaneTransition(initialState, targetState, rise) },
                    label = "chatPane",
                    modifier = Modifier.fillMaxSize().glassSource(backdrop, chatPage),
                ) { shown ->
                    // The pane on its way out keeps the state it last showed, so the chat lifting away
                    // still shows its own messages, not the one replacing it.
                    val latest = s
                    val kept = remember(shown) { arrayOf(latest) }
                    if (transition.targetState == EnterExitState.Visible) kept[0] = latest
                    val ps = kept[0]
                    when (shown) {
                        ChatPane.SharedAsk -> SharedAsk(chat, ps, bottom = composerHeight, top = top)
                        ChatPane.SharedIntro -> SharedIntro(ps, bottom = composerHeight, top = top)
                        ChatPane.Home -> Home(
                            chat,
                            ps,
                            settings,
                            tidy,
                            onQuick = ::quick,
                            onFolders = { showFolders = true },
                            onSpace = ::space,
                            bottom = composerHeight,
                            top = top,
                        )
                        is ChatPane.Thread -> Thread(chat, ps, account, settings, speak, bottom = composerHeight, top = top)
                    }
                }
                if (glass.on) {
                    Box(
                        Modifier.align(Alignment.TopCenter).fillMaxWidth()
                            .onSizeChanged { topHeight = with(density) { it.height.toDp() } },
                    ) { CompositionLocalProvider(LocalGlassBackdrop provides backdrop) { topBar() } }
                }
                // A light fade under the box: the chat stays visible as it scrolls behind it.
                Box(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                        .onSizeChanged { composerHeight = with(density) { it.height.toDp() } }
                        // Glass shows the chat through the box itself, so it needs no fade.
                        .then(if (glass.on) Modifier else Modifier.background(Brush.verticalGradient(0f to c.page.copy(alpha = 0f), 1f to c.page.copy(alpha = 0.7f))))
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)),
                ) {
                    CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
                    Composer(
                        s = s,
                        placeholder = stringResource(if (s.plan != null) R.string.chat_ask_about_this_plan else R.string.chat_ask_file_agent),
                        onSend = ::send,
                        onFolders = { showFolders = true },
                        onSwitchModel = ::switchToVision,
                        // Home already has the folder picker at the top.
                        showPlaces = (s.items.isNotEmpty() || s.busy) && s.shared.isEmpty(),
                        // The Chat/Files pill shrinks to a round Files button beside the message box.
                        leading = { MainTabsButton { chat.onIntent(ChatIntent.ShowFiles(true)) } },
                        onClearShared = { chat.onIntent(ChatIntent.ClearShared) },
                    )
                    }
                }
            }
            // The floating pill is for Files; the chat has its round button instead.
            SideEffect { onTabsShown(false) }
        }
        }
    }

    if (showFolders) FoldersSheet(chat, s, nas, onClose = { showFolders = false })
    if (renaming) {
        RenameChatBox(
            s.title,
            onClose = { renaming = false },
            onSave = {
                chat.onIntent(ChatIntent.RenameChat(it))
                renaming = false
            },
        )
    }
}

/** Asks for a new name for the open chat, starting from the current one. */
@Composable
private fun RenameChatBox(start: String, onClose: () -> Unit, onSave: (String) -> Unit) {
    val c = LocalSui.current
    var name by remember { mutableStateOf(TextFieldValue(start, TextRange(0, start.length))) }
    val focus = remember { FocusRequester() }
    AppDialog(
        onDismissRequest = onClose,
        containerColor = c.card,
        title = { Text(stringResource(R.string.chat_rename_chat), style = SuiType.title, color = c.text) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                shape = SuiShape.control,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (name.text.isNotBlank()) onSave(name.text) }),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
            LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
        },
        confirmButton = {
            PillButton(stringResource(R.string.chat_save), { onSave(name.text) }, primary = true, small = true, enabled = name.text.isNotBlank())
        },
        dismissButton = { PillButton(stringResource(R.string.model_cancel), onClose, small = true) },
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Sidebar(s: ChatState, onHome: () -> Unit, onNew: () -> Unit, onOpen: (String) -> Unit, onDelete: (String) -> Unit, onSettings: () -> Unit) {
    val c = LocalSui.current
    var confirm by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxHeight().safeDrawingPadding().padding(horizontal = SuiSpace.inner, vertical = 8.dp)) {
        // The logo goes Home, like the one in the top bar.
        val homeLabel = stringResource(R.string.chat_go_home)
        Row(
            Modifier.fillMaxWidth().clip(SuiShape.row).clickable(onClickLabel = homeLabel, onClick = onHome)
                .semantics { contentDescription = homeLabel }
                .padding(SuiSpace.inner),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(
                painterResource(R.drawable.ic_logo),
                contentDescription = null,
                modifier = Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF161616)),
            )
            Spacer(Modifier.width(SuiSpace.inner))
            Text(stringResource(R.string.app_name), style = SuiType.title, color = c.text)
        }
        SideRow(Icons.Outlined.Add, stringResource(R.string.chat_new_chat), enabled = !s.busy, onClick = onNew)
        Spacer(Modifier.height(SuiSpace.section))
        Text(
            stringResource(R.string.chat_recents),
            style = SuiType.sub,
            color = c.textSoft,
            modifier = Modifier.padding(horizontal = SuiSpace.inner),
        )
        Spacer(Modifier.height(8.dp))
        LazyColumn(Modifier.weight(1f)) {
            if (s.chats.isEmpty()) {
                item {
                    Text(
                        stringResource(R.string.chat_your_chats_will_show_up),
                        style = SuiType.bodySm,
                        color = c.textSoft,
                        modifier = Modifier.padding(SuiSpace.inner),
                    )
                }
            }
            items(s.chats, key = { it.id }) { chat ->
                val active = chat.id == s.chatId
                Column(
                    Modifier.fillMaxWidth().clip(SuiShape.row)
                        .background(if (active) c.sidebarItem else Color.Transparent)
                        .combinedClickable(enabled = !s.busy, onClick = { onOpen(chat.id) }, onLongClick = { confirm = chat.id })
                        .padding(horizontal = SuiSpace.inner, vertical = 10.dp),
                ) {
                    Text(chat.title, style = SuiType.label, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(DateUtils.getRelativeTimeSpanString(chat.updated).toString(), style = SuiType.bodySm, color = c.textSoft)
                }
            }
        }
        Text(
            stringResource(R.string.chat_long_press_a_chat_to),
            style = SuiType.bodySm,
            color = c.textSoft,
            modifier = Modifier.padding(SuiSpace.inner),
        )
        SideRow(Icons.Outlined.Settings, stringResource(R.string.chat_settings), onClick = onSettings)
    }

    confirm?.let { id ->
        AppDialog(
            onDismissRequest = { confirm = null },
            containerColor = c.card,
            title = { Text(stringResource(R.string.chat_delete_this_chat), style = SuiType.title, color = c.text) },
            text = { Text(stringResource(R.string.chat_its_messages_are_removed_files), style = SuiType.body, color = c.textSub) },
            confirmButton = {
                PillButton(stringResource(R.string.model_delete), {
                    onDelete(id)
                    confirm = null
                }, primary = true, small = true)
            },
            dismissButton = { PillButton(stringResource(R.string.model_cancel), { confirm = null }, small = true) },
        )
    }
}

@Composable
private fun SideRow(icon: ImageVector, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    val c = LocalSui.current
    val tint = if (enabled) c.text else c.textSoft
    Row(
        Modifier.fillMaxWidth().clip(SuiShape.row).clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = SuiSpace.inner, vertical = SuiSpace.inner),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(SuiSpace.inner))
        Text(label, style = SuiType.label, color = tint)
    }
}

@Composable
internal fun IconButton(icon: ImageVector, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    val c = LocalSui.current
    Box(
        Modifier.size(SuiSpace.tap).clip(CircleShape).clickable(enabled = enabled, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = label, tint = if (enabled) c.textSub else c.textSoft, modifier = Modifier.size(22.dp)) }
}

/**
 * Menu, the app logo (tap: back to Home; [onHome] is null on Home itself), the chat's name,
 * messages left and the Rename pen.
 */
@Composable
internal fun TopBar(
    title: String,
    onMenu: () -> Unit,
    onHome: (() -> Unit)?,
    onRename: (() -> Unit)?,
    usage: (@Composable () -> Unit)? = null,
) {
    val c = LocalSui.current
    // Glass: the bar floats as a capsule.
    val bar = if (LocalGlass.current.on) {
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).glassSurface(SuiShape.pill, 6.dp).padding(horizontal = 2.dp, vertical = 2.dp)
    } else {
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp)
    }
    Row(bar, verticalAlignment = Alignment.CenterVertically) {
        IconButton(Icons.Outlined.Menu, stringResource(R.string.chat_open_chats), onClick = onMenu)
        val homeLabel = stringResource(R.string.chat_go_home)
        Box(
            Modifier.size(SuiSpace.tap).clip(CircleShape)
                .clickable(enabled = onHome != null, onClickLabel = homeLabel) { onHome?.invoke() },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(R.drawable.ic_logo),
                contentDescription = homeLabel.takeIf { onHome != null },
                tint = Color.Unspecified,
                // The splash logo flies into this one when the app opens.
                modifier = Modifier.size(30.dp).splashTarget(),
            )
        }
        // A new name rolls up into place, the old one rolls out the top.
        AnimatedContent(
            targetState = title,
            transitionSpec = {
                val move = tween<IntOffset>(240, easing = SuiMotion.Ease)
                (slideInVertically(move) { it } + fadeIn(tween(SuiMotion.FADE))) togetherWith
                    (slideOutVertically(move) { -it } + fadeOut(tween(SuiMotion.FADE)))
            },
            label = "chatTitle",
            modifier = Modifier.weight(1f).padding(horizontal = 4.dp).clipToBounds(),
        ) { shown ->
            Text(
                shown,
                style = SuiType.label,
                color = c.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        usage?.invoke()
        // The pen renames the open chat. New chat lives in the side menu.
        if (onRename != null) {
            IconButton(Icons.Outlined.Edit, stringResource(R.string.chat_rename_chat), onClick = onRename)
        } else {
            Spacer(Modifier.size(SuiSpace.tap))
        }
    }
}

/**
 * File Agent AI: messages left, always in view. Turns orange when running low and red at zero,
 * where it reads "Get more". Tap to see the plan and buy more.
 */
@Composable
private fun UsagePill(hosted: dev.fileagent.app.account.HostedState, onClick: () -> Unit) {
    val c = LocalSui.current
    val h = hosted
    val left = h.left
    val (fg, bg) = when {
        left <= 0 -> c.errorDark to c.errorLighter
        left <= 25 -> c.brandDark to c.brandLighter
        else -> c.textSub to c.tile
    }
    val label = when {
        left <= 0 -> stringResource(R.string.chat_get_more)
        h.plan == HostedPlan.Plus -> stringResource(R.string.chat_plus_left, left)
        else -> stringResource(R.string.chat_left, left)
    }
    val spoken = if (left <= 0) {
        stringResource(R.string.chat_no_file_agent_ai_messages)
    } else {
        stringResource(R.string.chat_file_agent_ai_messages_left, left)
    }
    Row(
        Modifier.clip(SuiShape.pill).background(bg).clickable(onClick = onClick)
            .semantics { contentDescription = spoken }
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.AutoAwesome, null, tint = fg, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, style = SuiType.sub, color = fg, maxLines = 1)
    }
}

// ---- home (empty chat) ----------------------------------------------------------------

@Composable
private fun Home(
    chat: ChatUi,
    s: ChatState,
    settings: SettingsUi,
    tidy: AutoTidyUi,
    onQuick: () -> Unit,
    onFolders: () -> Unit,
    /** Free up space, looking for these kinds. */
    onSpace: (Set<SpaceKind>) -> Unit,
    /** Room at the end for the message box floating over the screen. */
    bottom: Dp = 0.dp,
    /** Room at the top for a top bar floating over the screen (Glass). */
    top: Dp = 0.dp,
) {
    val c = LocalSui.current
    val place = s.chatPlaces.firstOrNull()

    // Counts for the orange panel and Quick tidy. Again after an undo, since files moved back.
    LaunchedEffect(place, s.undo.size) {
        if (s.homeStats != null) kotlinx.coroutines.delay(PAGE_MS.toLong())
        chat.onIntent(ChatIntent.LoadHomeStats)
    }
    val stats = s.homeStats?.takeIf { place != null }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = SuiSpace.page, end = SuiSpace.page, top = 8.dp + top, bottom = 8.dp + bottom),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        // Hello, and where we are: the folder name is the button that changes it.
        val hour = remember { java.time.LocalTime.now().hour }
        HomeGreeting(s.chatPlaces, hour, onFolders)

        // What the evening Auto-tidy moved, until it's seen or undone.
        AutoTidyCard(tidy) { chat.onIntent(ChatIntent.ShowFiles(true, it)) }

        // The one big action, kept to one compact row: sort this folder now, free, no AI.
        QuickSortRow(
            title = stringResource(R.string.chat_sort_place, place ?: stringResource(R.string.chat_a_folder)),
            detail = if (stats != null && stats.toSort > 0) {
                stringResource(
                    R.string.chat_files_free_no_ai,
                    pluralStringResource(R.plurals.chat_files_to_sort, stats.toSort, stats.toSort),
                )
            } else {
                stringResource(R.string.chat_free_no_ai_needed)
            },
            onQuick = onQuick,
        )

        // Free up space, free and with no AI: all three at once on top, or one kind from its row.
        QuickTidyList(stats, onSpace)

        if (!s.hasApiKey) {
            PillButton(stringResource(R.string.chat_set_up_ai_to_chat), {
                chat.onIntent(ChatIntent.ShowSettings(true))
            }, icon = Icons.Outlined.ChatBubbleOutline)
        }
    }
}

/** The Quick tidy list: Free up space (all three, with their total) and one row per kind, each count in its row's colours. */
@Composable
internal fun QuickTidyList(stats: HomeStats?, onSpace: (Set<SpaceKind>) -> Unit) {
    val c = LocalSui.current
    Column {
        SectionLabel(stringResource(R.string.chat_quick_tidy))
        ListCard {
            // The top row does all three: orange broom, and the total of what the rows below found.
            val total = stats?.let { it.duplicates + it.bigFiles + it.installers }
            ListRow(
                stringResource(R.string.chat_free_up_space),
                stringResource(R.string.chat_free_up_space_detail),
                leading = { IconTile(Icons.Outlined.CleaningServices, Ink, c.primary) },
                onClick = { onSpace(SpaceKind.entries.toSet()) },
                trailing = { TidyCount(total, c.primary, Ink) },
            )
            ListDivider()
            ListRow(
                stringResource(R.string.space_copies),
                stringResource(R.string.chat_same_file_saved_twice),
                leading = { IconTile(Icons.Outlined.ContentCopy, c.brandDark, c.brandLighter) },
                onClick = { onSpace(setOf(SpaceKind.Copies)) },
                trailing = { TidyCount(stats?.duplicates, c.brandLighter, c.brandDark) },
            )
            ListDivider()
            ListRow(
                stringResource(R.string.space_big_old),
                stringResource(R.string.chat_big_old_detail),
                leading = { IconTile(Icons.Outlined.BarChart, c.infoDark, c.infoLighter) },
                onClick = { onSpace(setOf(SpaceKind.BigOld)) },
                trailing = { TidyCount(stats?.bigFiles, c.infoLighter, c.infoDark) },
            )
            ListDivider()
            ListRow(
                stringResource(R.string.space_installers),
                stringResource(R.string.chat_installers_detail),
                leading = { IconTile(iconForExtension("apk"), c.successDark, c.successLighter) },
                onClick = { onSpace(setOf(SpaceKind.Installers)) },
                trailing = { TidyCount(stats?.installers, c.successLighter, c.successDark) },
            )
        }
    }
}

/** A Quick tidy row's end: how many were found (when known and not zero) in the row's own colours, then an arrow. */
@Composable
private fun TidyCount(count: Int?, bg: Color, fg: Color) {
    val c = LocalSui.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (count != null && count > 0) {
            val found = pluralStringResource(R.plurals.chat_found_count, count, count)
            Text(
                count.toString(),
                style = SuiType.sub.copy(fontWeight = FontWeight.Bold),
                color = fg,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { contentDescription = found }
                    .clip(SuiShape.pill).background(bg).widthIn(min = 28.dp).padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = c.textSoft, modifier = Modifier.size(20.dp))
    }
}

/** Quick sort as one peach (light) or orange (dark) row: what it sorts on the left, a small dark Quick sort button on the right. */
@Composable
internal fun QuickSortRow(title: String, detail: String, onQuick: () -> Unit) {
    val c = LocalSui.current
    val quick = stringResource(R.string.chat_quick_sort)
    val titleStyle = TextStyle(fontFamily = SuiType.family, fontSize = 18.sp, lineHeight = 22.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.2).sp)
    val buttonStyle = SuiType.label.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val density = LocalDensity.current
    androidx.compose.foundation.layout.BoxWithConstraints(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(c.bubble),
    ) {
        // The button sits beside the words while the title fits on one line; on a small phone or
        // with big text it goes under them, so "Sort Downloads" is never cut short.
        val beside = with(density) {
            val titleW = measurer.measure(title, titleStyle).size.width.toDp()
            val buttonW = measurer.measure(quick, buttonStyle).size.width.toDp() + 16.dp + 12.dp + 4.dp + 18.dp
            18.dp + titleW + 12.dp + buttonW + 12.dp <= maxWidth
        }
        val words: @Composable (Modifier) -> Unit = { m ->
            Column(m, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = titleStyle, color = Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    detail,
                    style = SuiType.sub.copy(fontWeight = FontWeight.SemiBold),
                    color = Ink,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        val button: @Composable () -> Unit = {
            Row(
                Modifier.heightIn(min = SuiSpace.tap).clip(SuiShape.pill).background(Ink)
                    .clickable(onClickLabel = quick, onClick = onQuick).padding(start = 16.dp, end = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(quick, style = buttonStyle, color = Color.White)
                Icon(Icons.Rounded.ArrowForward, null, tint = Color.White, modifier = Modifier.size(18.dp))
            }
        }
        if (beside) {
            Row(
                Modifier.fillMaxWidth().padding(start = 18.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                words(Modifier.weight(1f))
                button()
            }
        } else {
            Column(
                Modifier.fillMaxWidth().padding(start = 18.dp, end = 12.dp, top = 14.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                words(Modifier)
                button()
            }
        }
    }
}

/** What the chat area shows. [Thread.opened] changes when another chat is opened from the side menu. */
private sealed interface ChatPane {
    data object SharedAsk : ChatPane
    data object SharedIntro : ChatPane
    data object Home : ChatPane
    data class Thread(val opened: Int) : ChatPane
}

/**
 * Home to a chat: Home fades and settles down a little while the chat rises in just after it.
 * Chat to chat (or back to Home): the old one lifts away and the new one rises in. [rise] is in px.
 */
private fun chatPaneTransition(from: ChatPane, to: ChatPane, rise: Int): ContentTransform {
    val move = { ms: Int, delay: Int -> tween<IntOffset>(ms, delayMillis = delay, easing = SuiMotion.Ease) }
    val enter = slideInVertically(move(260, 120)) { rise } + fadeIn(tween(220, delayMillis = 120, easing = LinearEasing))
    val exit = if (from == ChatPane.Home) {
        slideOutVertically(move(SuiMotion.FADE, 0)) { rise * 3 / 2 } + fadeOut(tween(SuiMotion.FADE, easing = LinearEasing))
    } else {
        slideOutVertically(move(180, 0)) { -rise } + fadeOut(tween(180, easing = LinearEasing))
    }
    return enter togetherWith exit
}
