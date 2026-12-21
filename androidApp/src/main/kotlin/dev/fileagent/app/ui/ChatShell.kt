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
            // Shrinks a little on small phones or with big text before it cuts the name off.
            FitText(shown, style = SuiType.label, color = c.text, minFontSize = 13.sp)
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
