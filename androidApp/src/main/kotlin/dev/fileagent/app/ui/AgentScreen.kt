package dev.fileagent.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.fileagent.app.account.AccountIntent
import dev.fileagent.app.account.AccountViewModel
import dev.fileagent.app.ai.AiViewModel
import dev.fileagent.app.autotidy.AutoTidyViewModel
import dev.fileagent.app.chat.ChatIntent
import dev.fileagent.app.chat.ChatViewModel
import dev.fileagent.app.nas.NasViewModel
import dev.fileagent.app.settings.SettingsIntent
import dev.fileagent.app.settings.SettingsViewModel
import dev.fileagent.app.review.ReviewViewModel
import dev.fileagent.app.update.UpdateIntent
import dev.fileagent.app.update.UpdateViewModel
import dev.fileagent.app.viewer.ViewerIntent
import dev.fileagent.app.viewer.ViewerViewModel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

internal val SheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)

/** The top-level screens, in the order they are checked. */
private enum class Screen { Welcome, Gate, Settings, Files, Chat }

/** Same curve and length as the tab bar's pill and the round Files button, so the page and the bar move as one. */
internal const val PAGE_MS = SuiMotion.PAGE

/** How long the page you're going to takes to become solid; the one you leave only fades after that. */
private const val COVER_MS = 180
private const val UNCOVER_MS = 120

/**
 * Chat and Files glide a short way ([nudge] px) towards the tab you tapped (Files sits to the right
 * of Chat). The page you're going to is drawn on top and is solid within [COVER_MS]; the one you
 * leave stays put underneath and only fades once it's covered, so the switch never shows a blank
 * page in the middle. Settings pushes in from the right over either tab and slides back out.
 * Finishing setup lifts the welcome away while the app settles in under it. With the phone's
 * "Remove animations" setting on, Compose skips straight to the end.
 */
private fun pageTransition(from: Screen, to: Screen, nudge: Int): ContentTransform {
    val tabs = setOf(Screen.Chat, Screen.Files)
    if (to == Screen.Settings && from in tabs) return pushTransition(forward = true)
    if (from == Screen.Settings && to in tabs) return pushTransition(forward = false)
    if (from !in tabs && to in tabs) return settleIn()
    if (from !in tabs || to !in tabs) return EnterTransition.None togetherWith ExitTransition.None
    val dir = if (to == Screen.Files) 1 else -1
    val slide = tween<IntOffset>(PAGE_MS, easing = SuiMotion.Ease)
    return (
        slideInHorizontally(slide) { dir * nudge } +
            fadeIn(tween(COVER_MS, easing = LinearEasing))
        ) togetherWith (
        slideOutHorizontally(slide) { -dir * nudge } +
            fadeOut(tween(UNCOVER_MS, delayMillis = COVER_MS, easing = LinearEasing))
        )
}

/** The welcome (or the access screen) grows a touch and fades; the app settles in from slightly smaller. */
private fun settleIn(): ContentTransform {
    val enter = scaleIn(tween(PAGE_MS, delayMillis = 60, easing = SuiMotion.Ease), initialScale = 0.96f) +
        fadeIn(tween(PAGE_MS - 60, delayMillis = 60, easing = LinearEasing))
    val exit = scaleOut(tween(260, easing = SuiMotion.Ease), targetScale = 1.04f) +
        fadeOut(tween(260, easing = LinearEasing))
    // The welcome stays on top while it lifts away.
    return (enter togetherWith exit).apply { targetContentZIndex = -1f }
}

// ---- entry --------------------------------------------------------------------------

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun AgentScreen(
    chatVm: ChatViewModel,
    hasAccess: Boolean,
    onGrantAccess: () -> Unit,
    viewer: ViewerViewModel = viewModel(factory = ViewerViewModel.Factory),
    nasVm: NasViewModel = viewModel(factory = NasViewModel.Factory),
    accountVm: AccountViewModel = viewModel(factory = AccountViewModel.Factory),
    settingsVm: SettingsViewModel = viewModel(factory = SettingsViewModel.Factory),
    aiVm: AiViewModel = viewModel(factory = AiViewModel.Factory),
    updateVm: UpdateViewModel = viewModel(factory = UpdateViewModel.Factory),
    tidyVm: AutoTidyViewModel = viewModel(factory = AutoTidyViewModel.Factory),
    reviewVm: ReviewViewModel = viewModel(factory = ReviewViewModel.Factory),
) {
    val aiState by aiVm.state.collectAsStateWithLifecycle()
    // Kept while the state is the same, so a change elsewhere doesn't redraw every screen that takes these
    // (both pages redrawing mid-slide is what made the Chat <-> Files switch stutter).
    val ai = remember(aiState) { AiUi(aiState, aiVm::onIntent) }
    val settingsState by settingsVm.state.collectAsStateWithLifecycle()
    val settings = remember(settingsState) { SettingsUi(settingsState, settingsVm::onIntent) }
    val updateState by updateVm.state.collectAsStateWithLifecycle()
    val updates = remember(updateState) { UpdateUi(updateState, updateVm::onIntent) }
    val tidyState by tidyVm.state.collectAsStateWithLifecycle()
    val tidy = remember(tidyState) { AutoTidyUi(tidyState, tidyVm::onIntent) }
    val s by chatVm.state.collectAsStateWithLifecycle()
    val chat = remember(chatVm) { ChatUi(chatVm::onIntent, chatVm::phoneFolders, chatVm::localFileFor) }
    val nasState by nasVm.state.collectAsStateWithLifecycle()
    val nas = remember(nasState) { NasUi(nasState, nasVm::onIntent) }
    val accountState by accountVm.state.collectAsStateWithLifecycle()
    val account = remember(accountState) { AccountUi(accountState, accountVm::onIntent) }
    AccountEffects(accountVm.effects)
    val reviewState by reviewVm.state.collectAsStateWithLifecycle()
    val review = remember(reviewState) { ReviewUi(reviewState, reviewVm::onIntent) }
    ReviewEffects(reviewVm.effects)
    val viewing by remember(viewer) { viewer.state.map { it.viewing != null }.distinctUntilChanged() }.collectAsStateWithLifecycle(false)
    val c = LocalSui.current
    // Text size from Settings is applied by SuiTheme (FitTextSize); any screen can open the viewer.
    CompositionLocalProvider(
        LocalFileViewer provides { path -> viewer.onIntent(ViewerIntent.Open(path)) },
        LocalPlanFileViewer provides { path -> viewer.onIntent(ViewerIntent.Open(path, fromPlan = true)) },
        LocalNasThumbs provides chatVm::nasThumb,
        LocalFolderOpener provides { path -> chat.onIntent(ChatIntent.ShowFiles(true, path)) },
    ) {
        // Shared bounds let the chat's round Files button grow into the pill, and shrink back.
        SharedTransitionLayout(Modifier.fillMaxSize().background(c.page)) {
        val shared = this
        Box(Modifier.fillMaxSize()) {
            val screen = when {
                !settings.state.onboarded -> Screen.Welcome
                !hasAccess -> Screen.Gate
                s.showSettings -> Screen.Settings
                s.showFiles -> Screen.Files
                else -> Screen.Chat
            }
            // Each tab says whether it wants the bar right now (hidden in a chat, while picking files...).
            val tabsWanted = remember { mutableStateMapOf<MainTab, Boolean>() }
            val nudge = with(LocalDensity.current) { 24.dp.roundToPx() }
            // Glass: the Chat/Files pill shows the page through it.
            val pageBackdrop = rememberGlassBackdrop()
            AnimatedContent(
                targetState = screen,
                transitionSpec = { pageTransition(initialState, targetState, nudge) },
                label = "page",
                // Lines and buttons stay close together on wide screens; phones held upright are narrower.
                modifier = Modifier.align(Alignment.TopCenter).widthIn(max = SuiSpace.content).fillMaxSize().glassSource(pageBackdrop, c.page),
            ) { shown ->
                when (shown) {
                    Screen.Welcome -> Welcome(chat, s, ai, account, settings, hasAccess, onGrantAccess)
                    Screen.Gate -> Gate(onGrantAccess)
                    Screen.Settings -> SettingsScreen(chat, s, nas, ai, account, settings, updates, tidy, review)
                    Screen.Files -> FilesRoute(chat, s, nas, tidy, onTabsShown = { tabsWanted[MainTab.Files] = it })
                    Screen.Chat -> CompositionLocalProvider(LocalTabsMorph provides TabsMorph(shared, this)) {
                        ChatShell(chat, s, nas, ai, account, settings, tidy, onTabsShown = { tabsWanted[MainTab.Chat] = it })
                    }
                }
            }
            // One bar over both tabs, so it stays still while the page under it changes.
            val tab = if (screen == Screen.Files) MainTab.Files else MainTab.Chat
            AnimatedVisibility(
                visible = (screen == Screen.Chat || screen == Screen.Files) && tabsWanted[tab] != false,
                // Not lifted by the keyboard: the pill slides down behind it instead (see MainTabs).
                modifier = Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing.exclude(WindowInsets.ime)),
                // Fades on the same clock as the round Files button growing into it.
                enter = fadeIn(tween(PAGE_MS * 6 / 10, easing = LinearEasing)),
                exit = fadeOut(tween(PAGE_MS * 6 / 10, easing = LinearEasing)),
            ) {
                CompositionLocalProvider(LocalTabsMorph provides TabsMorph(shared, this), LocalGlassBackdrop provides pageBackdrop) {
                    MainTabs(tab) { chat.onIntent(ChatIntent.ShowFiles(it == MainTab.Files)) }
                }
            }
            // The app-open check found a newer version: one notice over the chat or files.
            updates.state.notice?.takeIf { settings.state.onboarded && hasAccess && !s.showSettings }?.let { info ->
                UpdateNotice(
                    info.version,
                    onLater = { updates.onIntent(UpdateIntent.HideNotice(later = true)) },
                    onUpdate = {
                        updates.onIntent(UpdateIntent.HideNotice(later = false))
                        updates.onIntent(if (info.ready) UpdateIntent.Finish else UpdateIntent.Install)
                    },
                    modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 64.dp, start = 20.dp, end = 20.dp),
                )
            }
            // Plan and messages left: opened by the usage pill, "Get messages", sending with none left,
            // or the plan card in Settings, so it sits over every screen.
            if (account.state.usageSheet) KeySheet(ai, account) { account.onIntent(AccountIntent.CloseUsage) }
            // Google's rating card only comes up over a chat with nothing else going on.
            val covered = viewing || account.state.usageSheet || account.state.signInFor != null ||
                updates.state.notice != null || settings.state.crash != null
            ReviewMoment(quiet = screen == Screen.Chat && !s.working && s.plan == null && !covered, review)
            // The built-in viewer sits over whatever screen opened it.
            ViewerRoute(
                viewer,
                binPick = { path -> binPick(s, path, chat.onIntent) },
                onAsk = { f -> chat.onIntent(ChatIntent.ShareIn(listOf(f.uri))) },
            )
            settings.state.crash?.let { CrashNote(it, onClose = { settings.onIntent(SettingsIntent.ClearCrash) }) }
            // In its own window, so it shows over the plan sheet that opened it (Get Plus, Top up).
            account.state.signInFor?.let { reason ->
                androidx.compose.ui.window.Dialog(
                    onDismissRequest = { account.onIntent(AccountIntent.CloseSignIn) },
                    properties = androidx.compose.ui.window.DialogProperties(
                        usePlatformDefaultWidth = false,
                        decorFitsSystemWindows = false,
                    ),
                ) {
                    SystemBarIcons(dark = c.page.luminance() > 0.5f)
                    FitTextSize {
                        Box(Modifier.fillMaxSize().background(c.page), contentAlignment = Alignment.TopCenter) {
                            Box(Modifier.widthIn(max = SuiSpace.content).fillMaxSize()) { SignInPage(account, reason) }
                        }
                    }
                }
            }
        }
        }
    }
}

/**
 * The screen behind a context. Pop-up sheets and dialogs wrap it, so a plain cast fails there
 * (that's what kept the payment buttons grey inside the AI sheet).
 */
fun android.content.Context.findActivity(): android.app.Activity? {
    var c: android.content.Context? = this
    while (c is android.content.ContextWrapper) {
        if (c is android.app.Activity) return c
        c = c.baseContext
    }
    return null
}
