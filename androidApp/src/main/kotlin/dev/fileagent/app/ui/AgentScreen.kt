package dev.fileagent.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.fileagent.app.account.AccountIntent
import dev.fileagent.app.account.AccountViewModel
import dev.fileagent.app.ai.AiViewModel
import dev.fileagent.app.chat.ChatIntent
import dev.fileagent.app.chat.ChatViewModel
import dev.fileagent.app.nas.NasViewModel
import dev.fileagent.app.settings.SettingsIntent
import dev.fileagent.app.settings.SettingsViewModel
import dev.fileagent.app.viewer.ViewerIntent
import dev.fileagent.app.viewer.ViewerViewModel

internal val SheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)

// ---- entry --------------------------------------------------------------------------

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
) {
    val aiState by aiVm.state.collectAsStateWithLifecycle()
    val ai = AiUi(aiState, aiVm::onIntent)
    val settingsState by settingsVm.state.collectAsStateWithLifecycle()
    val settings = SettingsUi(settingsState, settingsVm::onIntent)
    val s by chatVm.state.collectAsStateWithLifecycle()
    val chat = remember(chatVm) { ChatUi(chatVm::onIntent, chatVm::phoneFolders, chatVm::localFileFor) }
    val nasState by nasVm.state.collectAsStateWithLifecycle()
    val nas = NasUi(nasState, nasVm::onIntent)
    val accountState by accountVm.state.collectAsStateWithLifecycle()
    val account = AccountUi(accountState, accountVm::onIntent)
    AccountEffects(accountVm)
    val c = LocalSui.current
    val d = LocalDensity.current
    // Reading size from Settings scales every text in the app; any screen can open the viewer.
    CompositionLocalProvider(
        LocalDensity provides Density(d.density, d.fontScale * settings.state.textScale),
        LocalFileViewer provides { path -> viewer.onIntent(ViewerIntent.Open(path)) },
    ) {
        Box(Modifier.fillMaxSize().background(c.page)) {
            val tabs: @Composable () -> Unit = {
                MainTabs(if (s.showFiles) MainTab.Files else MainTab.Chat) { tab ->
                    chat.onIntent(ChatIntent.ShowFiles(tab == MainTab.Files))
                }
            }
            when {
                !settings.state.onboarded -> Welcome(chat, s, ai, account, settings, hasAccess, onGrantAccess)
                !hasAccess -> Gate(onGrantAccess)
                s.showSettings -> SettingsScreen(chat, s, nas, ai, account, settings)
                s.showFiles -> FilesRoute(chat, s, nas, tabs)
                else -> ChatShell(chat, s, nas, ai, account, settings, tabs)
            }
            // The app-open check found a newer version: one notice over the chat or files.
            settings.state.updateNotice?.takeIf { settings.state.onboarded && hasAccess && !s.showSettings }?.let { info ->
                UpdateNotice(
                    info.version,
                    onLater = { settings.onIntent(SettingsIntent.HideUpdateNotice(later = true)) },
                    onUpdate = {
                        settings.onIntent(SettingsIntent.HideUpdateNotice(later = false))
                        settings.onIntent(if (info.ready) SettingsIntent.FinishUpdate else SettingsIntent.InstallUpdate)
                    },
                    modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 64.dp, start = 20.dp, end = 20.dp),
                )
            }
            // The built-in viewer sits over whatever screen opened it.
            ViewerRoute(viewer)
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
                    CompositionLocalProvider(LocalDensity provides Density(d.density, d.fontScale * settings.state.textScale)) {
                        SignInPage(account, reason)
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
