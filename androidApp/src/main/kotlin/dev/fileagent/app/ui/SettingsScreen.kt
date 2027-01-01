package dev.fileagent.app.ui

import dev.fileagent.app.account.HostedPlan
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.outlined.Lock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.AutoMode
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Contrast
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FormatSize
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Notes
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.fileagent.app.ModelStatus
import dev.fileagent.app.Provider
import dev.fileagent.app.R
import dev.fileagent.app.autotidy.AutoTidyIntent
import dev.fileagent.app.ReplyStyle
import dev.fileagent.app.ThemeMode
import dev.fileagent.app.account.AccountIntent
import dev.fileagent.app.chat.ChatIntent
import dev.fileagent.app.chat.ChatState
import dev.fileagent.app.review.ReviewIntent
import dev.fileagent.app.settings.SettingsIntent

// ---- settings -------------------------------------------------------------------------

@Composable
internal fun SettingsScreen(
    chat: ChatUi,
    s: ChatState,
    nas: NasUi,
    ai: AiUi,
    account: AccountUi,
    settings: SettingsUi,
    updates: UpdateUi,
    tidy: AutoTidyUi,
    review: ReviewUi,
) {
    // Recount each time Settings shows, also when coming back to the app, so files binned meanwhile appear.
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        settings.onIntent(SettingsIntent.CountBin)
        onPauseOrDispose { }
    }
    val c = LocalSui.current
    // Load plan, messages left and payment links, so Get Plus is ready to tap.
    LaunchedEffect(Unit) {
        account.onIntent(AccountIntent.Refresh())
        account.onIntent(AccountIntent.SyncStore)
    }
    var showKey by remember { mutableStateOf(false) }
    var showFolders by remember { mutableStateOf(false) }
    var showMemory by remember { mutableStateOf(false) }
    var showFont by remember { mutableStateOf(false) }
    var showStyle by remember { mutableStateOf(false) }
    var showBackup by remember { mutableStateOf(false) }
    var showBin by remember { mutableStateOf(false) }
    var showTidy by remember { mutableStateOf(false) }
    var confirmBackupOff by remember { mutableStateOf(false) }
    var confirmBackupDelete by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val (files, bytes) = settings.state.bin ?: (0 to 0L)
    BackHandler { chat.onIntent(ChatIntent.ShowSettings(false)) }

    Box(Modifier.fillMaxSize()) {
        val floating = LocalGlass.current.on
        val backdrop = rememberGlassBackdrop()
        val density = LocalDensity.current
        var topHeight by remember { mutableStateOf(0.dp) }
        // Glass: frosted cards on a slightly greyer page, under a floating glass title bar.
        val page = if (floating) frostedPage(c) else c.page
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
                IconButton(Icons.Outlined.ArrowBack, stringResource(R.string.settings_back)) { chat.onIntent(ChatIntent.ShowSettings(false)) }
                Text(
                    stringResource(R.string.chat_settings),
                    style = TextStyle(fontFamily = SuiType.family, fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.4).sp),
                    color = c.text,
                    modifier = Modifier.padding(start = 4.dp),
                )
            }
            }
            if (!floating) bar()
            Box(Modifier.weight(1f)) {
            Column(
                Modifier.fillMaxSize().glassSource(backdrop, page).verticalScroll(rememberScrollState())
                    .padding(start = SuiSpace.pad, end = SuiSpace.pad, top = 4.dp + if (floating) topHeight else 0.dp, bottom = 4.dp),
                verticalArrangement = Arrangement.spacedBy(SuiSpace.section),
            ) {
                // Who you are and your plan, in one card.
                Column {
                    SettingsAccountCard(account, s.provider)
                    account.state.payNote?.let {
                        Text(it, style = SuiType.bodySm, color = c.textSub, modifier = Modifier.padding(start = 4.dp, top = 8.dp))
                    }
                }
                Column {
                    SectionLabel(stringResource(R.string.settings_ai))
                    ListCard {
                        SettingRow(stringResource(R.string.settings_ai), s.provider.label, icon = Icons.Outlined.AutoAwesome, accent = true) {
                            showKey = true
                        }
                        if (s.provider != Provider.Hosted) {
                            ListDivider()
                            SettingRow(stringResource(R.string.settings_model), s.modelName, icon = Icons.Outlined.Memory) { showKey = true }
                        }
                        // File Agent AI's messages left are on the account card above, so no row here.
                        if (s.provider != Provider.Hosted) ListDivider()
                        when (s.provider) {
                            Provider.Hosted -> Unit
                            Provider.Local -> SettingRow(
                                stringResource(R.string.model_file),
                                when (ai.state.localModel.status) {
                                    ModelStatus.Ready -> stringResource(R.string.model_ready)
                                    ModelStatus.Downloading -> stringResource(R.string.model_percent, ai.state.localModel.percent)
                                    else -> stringResource(R.string.model_not_downloaded)
                                },
                                icon = Icons.Outlined.Download,
                            ) { showKey = true }
                            else -> SettingRow(
                                stringResource(R.string.settings_api_key),
                                if (s.hasApiKey) stringResource(R.string.settings_saved) else stringResource(R.string.settings_not_set),
                                icon = Icons.Outlined.Key,
                            ) { showKey = true }
                        }
                    }
                    Text(
                        stringResource(R.string.settings_needed_for_chat_quick_sort),
                        style = SuiType.bodySm,
                        color = c.textSoft,
                        modifier = Modifier.padding(start = 4.dp, top = 8.dp),
                    )
                }
                Column {
                    SectionLabel(stringResource(R.string.look_and_feel))
                    ListCard {
                        SettingBlock(stringResource(R.string.theme), Icons.Outlined.Contrast) {
                            Segmented(ThemeMode.entries, settings.state.theme, {
                                stringResource(it.label)
                            }) { settings.onIntent(SettingsIntent.SetTheme(it)) }
                        }
                        ListDivider()
                        SettingRow(
                            stringResource(R.string.style),
                            stringResource(settings.state.style.label),
                            icon = Icons.Outlined.Layers,
                            trailing = { BetaTag() },
                        ) { showStyle = true }
                        ListDivider()
                        SettingBlock(stringResource(R.string.text_size), Icons.Outlined.FormatSize) {
                            Segmented(listOf(1f, 1.15f, 1.3f), settings.state.textScale, {
                                when {
                                    it < 1.1f -> stringResource(R.string.text_size_a)
                                    it < 1.2f -> stringResource(R.string.text_size_a_plus)
                                    else -> stringResource(R.string.text_size_a_plus_plus)
                                }
                            }) { settings.onIntent(SettingsIntent.SetTextScale(it)) }
                        }
                        ListDivider()
                        SettingRow(stringResource(R.string.font), stringResource(settings.state.font.label), icon = Icons.Outlined.TextFields) {
                            showFont = true
                        }
                        ListDivider()
                        SettingBlock(stringResource(R.string.ai_replies), Icons.Outlined.Notes) {
                            Segmented(ReplyStyle.entries, settings.state.replyStyle, {
                                stringResource(it.label)
                            }) { settings.onIntent(SettingsIntent.SetReplyStyle(it)) }
                        }
                    }
                }
                Column {
                    SectionLabel(stringResource(R.string.settings_your_files))
                    ListCard {
                        SettingRow(stringResource(R.string.settings_folders), "${s.places.size}", icon = Icons.Outlined.Folder) { showFolders = true }
                        ListDivider()
                        SettingRow(
                            stringResource(R.string.settings_bin),
                            when {
                                settings.state.bin == null -> ""
                                files == 0 -> stringResource(R.string.settings_empty)
                                else -> pluralStringResource(R.plurals.settings_files, files, files, sizeLabel(bytes))
                            },
                            icon = Icons.Outlined.DeleteOutline,
                            sub = stringResource(R.string.settings_bin_clears_after),
                        ) { showBin = true }
                        ListDivider()
                        SettingRow(
                            stringResource(R.string.settings_things_file_agent_remembers),
                            "${s.memory.size}",
                            icon = Icons.Outlined.BookmarkBorder,
                        ) { showMemory = true }
                        ListDivider()
                        SettingRow(
                            stringResource(R.string.auto_tidy_title),
                            if (tidy.state.on) "" else stringResource(R.string.auto_tidy_off),
                            icon = Icons.Outlined.AutoMode,
                            sub = if (tidy.state.on) {
                                stringResource(
                                    R.string.auto_tidy_row_on,
                                    tidy.state.folders.joinToString(", ") { it.path.substringAfterLast('/') },
                                )
                            } else {
                                stringResource(R.string.auto_tidy_row_off)
                            },
                            trailing = if (tidy.state.on) {
                                { OnDot(stringResource(R.string.settings_on)) }
                            } else {
                                null
                            },
                        ) {
                            tidy.onIntent(AutoTidyIntent.Load)
                            showTidy = true
                        }
                    }
                }
                Column {
                    SectionLabel(stringResource(R.string.settings_backup))
                    ListCard {
                        val b = account.state.backup
                        val plus = account.state.hosted.plan == HostedPlan.Plus
                        // Free accounts can't add to the cloud, so a backup that's on reads Paused, never On.
                        // Until the account has loaded (plan unknown), go by what the server last said.
                        val paused = b.on && !plus && (account.state.hosted.signedIn || b.paused)
                        SettingRow(
                            stringResource(R.string.settings_phone_backup),
                            "",
                            icon = Icons.Outlined.PhoneAndroid,
                            sub = stringResource(
                                if (b.on && !paused) R.string.settings_phone_backup_sub_cloud_on else R.string.settings_phone_backup_sub,
                            ),
                            chevron = false,
                        )
                        ListDivider()
                        SettingRow(
                            stringResource(R.string.settings_cloud_backup),
                            "",
                            icon = Icons.Outlined.Cloud,
                            sub = stringResource(R.string.settings_cloud_backup_sub),
                            trailing = {
                                when {
                                    paused -> BackupBadge(stringResource(R.string.settings_backup_paused), Icons.Rounded.Pause)
                                    !plus && !b.on -> BackupBadge(stringResource(R.string.settings_plus_badge), Icons.Outlined.Lock)
                                    b.on -> OnDot(stringResource(R.string.settings_on))
                                }
                            },
                        ) { showBackup = true }
                    }
                }
                Column {
                    SectionLabel(stringResource(R.string.settings_app))
                    AppUpdateSection(
                        version = updates.state.appVersion,
                        step = updates.state.step,
                        autoCheck = updates.state.autoCheck,
                        restartsToInstall = updates.state.restartsToInstall,
                        onIntent = updates.onIntent,
                        onRate = if (review.state.onPlay) ({ review.onIntent(ReviewIntent.OpenStorePage) }) else null,
                    )
                }
                SettingsAccountSection(account) { confirmDelete = true }
                Spacer(Modifier.height(SuiSpace.inner))
            }
            if (floating) {
                Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().onSizeChanged { topHeight = with(density) { it.height.toDp() } }) {
                    CompositionLocalProvider(LocalGlassBackdrop provides backdrop) { bar() }
                }
            }
            }
        }
        }
        // The Bin slides in over Settings from the right, and back out.
        AnimatedVisibility(showBin, enter = PushEnter, exit = PushExit) {
            BinRoute(chat.localFileFor) {
                showBin = false
                settings.onIntent(SettingsIntent.CountBin)
            }
        }
    }

    if (showKey) KeySheet(ai, account) { showKey = false }
    if (showFolders) FoldersSheet(chat, s, nas) { showFolders = false }
    if (showMemory) MemorySheet(chat, s) { showMemory = false }
    if (showTidy) AutoTidySheet(tidy) { showTidy = false }
    if (showBackup) {
        CloudBackupSheet(account, onTurnOff = { confirmBackupOff = true }, onDeleteBackup = { confirmBackupDelete = true }) { showBackup = false }
    }
    if (showStyle) {
        StyleSheet(
            settings.state.style,
            settings.state.glassEasyRead,
            { settings.onIntent(SettingsIntent.SetStyle(it)) },
            { settings.onIntent(SettingsIntent.SetGlassEasyRead(it)) },
        ) { showStyle = false }
    }
    if (showFont) FontSheet(settings.state.font, { settings.onIntent(SettingsIntent.SetFont(it)) }) { showFont = false }
    if (confirmBackupOff) {
        AppDialog(
            onDismissRequest = { confirmBackupOff = false },
            containerColor = c.card,
            title = { Text(stringResource(R.string.settings_turn_off_cloud_backup), style = SuiType.title, color = c.text) },
            text = {
                Text(
                    stringResource(R.string.settings_keep_what_s_already_in),
                    style = SuiType.body,
                    color = c.textSub,
                )
            },
            confirmButton = {
                PillButton(stringResource(R.string.settings_delete_cloud_copy), {
                    account.onIntent(AccountIntent.BackupOff(deleteCloud = true))
                    confirmBackupOff = false
                }, danger = true, small = true)
            },
            dismissButton = {
                PillButton(stringResource(R.string.settings_keep_it), {
                    account.onIntent(AccountIntent.BackupOff(deleteCloud = false))
                    confirmBackupOff = false
                }, primary = true, small = true)
            },
        )
    }
    if (confirmBackupDelete) {
        AppDialog(
            onDismissRequest = { confirmBackupDelete = false },
            containerColor = c.card,
            title = { Text(stringResource(R.string.settings_delete_backup_title), style = SuiType.title, color = c.text) },
            text = { Text(stringResource(R.string.settings_delete_backup_body), style = SuiType.body, color = c.textSub) },
            confirmButton = {
                PillButton(stringResource(R.string.settings_delete_backup), {
                    account.onIntent(AccountIntent.BackupOff(deleteCloud = true))
                    confirmBackupDelete = false
                }, danger = true, small = true)
            },
            dismissButton = {
                PillButton(stringResource(R.string.settings_keep_it), { confirmBackupDelete = false }, primary = true, small = true)
            },
        )
    }
    if (confirmDelete) {
        AppDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = c.card,
            title = { Text(stringResource(R.string.settings_delete_my_data_title), style = SuiType.title, color = c.text) },
            text = {
                Text(
                    stringResource(R.string.settings_delete_my_data_warning),
                    style = SuiType.body,
                    color = c.textSub,
                )
            },
            confirmButton = {
                PillButton(stringResource(R.string.model_delete), {
                    account.onIntent(AccountIntent.DeleteMyData)
                    confirmDelete = false
                }, danger = true, small = true)
            },
            dismissButton = { PillButton(stringResource(R.string.model_cancel), { confirmDelete = false }, primary = true, small = true) },
        )
    }
}
