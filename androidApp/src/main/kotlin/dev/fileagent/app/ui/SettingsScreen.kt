package dev.fileagent.app.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.style.TextAlign
import dev.fileagent.app.BackupTask
import dev.fileagent.app.HostedPlan
import android.net.Uri
import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.AutoMode
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Contrast
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FormatSize
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Logout
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Notes
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
                                else -> stringResource(R.string.settings_files, files, sizeLabel(bytes))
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
        AlertDialog(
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
        AlertDialog(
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
        AlertDialog(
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

/** Cloud backup: on or off, last backup, space used, and restore. Shown in its own sheet from Settings. */
@Composable
internal fun CloudBackupSection(account: AccountUi, onTurnOff: () -> Unit, onDeleteBackup: () -> Unit) {
    val c = LocalSui.current
    val b = account.state.backup
    val plus = account.state.hosted.plan == HostedPlan.Plus
    val signedIn = account.state.hosted.signedIn
    val signInReason = stringResource(R.string.settings_sign_in_to_back_up_reason)
    run {
        Column(Modifier.fillMaxWidth().padding(horizontal = SuiSpace.page).padding(bottom = SuiSpace.section), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // Cloud backup is a Plus feature. Without Plus: a Plus badge when it's off, and a
            // Paused card when it's on but the server won't take new files (Plus ended).
            val paused = b.on && !plus && (account.state.hosted.signedIn || b.paused)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.settings_cloud_backup),
                    style = SuiType.title,
                    color = c.text,
                    modifier = Modifier.weight(1f),
                )
                when {
                    paused -> BackupBadge(stringResource(R.string.settings_backup_paused), Icons.Rounded.Pause)
                    !plus && !b.on -> BackupBadge(stringResource(R.string.settings_plus_badge), Icons.Outlined.Lock)
                }
            }
            if (!b.on) {
                Text(
                    stringResource(R.string.settings_chats_and_pictures_encrypted_and),
                    style = SuiType.bodySm,
                    color = c.textSoft,
                )
                val label = when {
                    !signedIn -> stringResource(R.string.settings_sign_in_to_back_up)
                    plus -> stringResource(R.string.settings_turn_on_cloud_backup)
                    else -> stringResource(R.string.settings_get_plus_to_turn_on)
                }
                PillButton(
                    label,
                    {
                        when {
                            !signedIn -> account.onIntent(AccountIntent.AskSignIn(signInReason))
                            plus -> account.onIntent(AccountIntent.BackupOn)
                            else -> account.onIntent(AccountIntent.Buy(dev.fileagent.app.Product.Plus))
                        }
                    },
                    Modifier.fillMaxWidth(),
                    primary = true,
                    enabled = !b.busy,
                    loading = b.task == BackupTask.TurnOn,
                )
                if (signedIn && !plus) {
                    Text(
                        stringResource(R.string.settings_plus_backup_price),
                        style = SuiType.bodySm,
                        color = c.textSub,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            } else if (paused) {
                val last = if (b.lastSync == 0L) {
                    stringResource(R.string.settings_not_yet)
                } else {
                    android.text.format.DateUtils.getRelativeTimeSpanString(b.lastSync).toString()
                }
                Text(
                    stringResource(R.string.settings_last_backup, last) +
                        (if (b.quota > 0) stringResource(R.string.settings_of, sizeLabel(b.used), sizeLabel(b.quota)) else ""),
                    style = SuiType.bodySm,
                    color = c.textSub,
                )
                Text(stringResource(R.string.settings_backup_paused_body), style = SuiType.bodySm, color = c.textSoft)
                PillButton(
                    stringResource(R.string.settings_get_plus_to_keep_backing_up),
                    { account.onIntent(AccountIntent.Buy(dev.fileagent.app.Product.Plus)) },
                    Modifier.fillMaxWidth(),
                    primary = true,
                    enabled = !b.busy,
                )
            } else {
                val last = if (b.lastSync ==
                    0L
                ) {
                    stringResource(R.string.settings_not_yet)
                } else {
                    dev.fileagent.app.BackupNotes.lastBackup(b.lastSync, System.currentTimeMillis()) {
                        android.text.format.DateUtils.getRelativeTimeSpanString(b.lastSync).toString()
                    }
                }
                val idleLine = stringResource(R.string.settings_last_backup, last) +
                    (if (b.quota > 0) stringResource(R.string.settings_of, sizeLabel(b.used), sizeLabel(b.quota)) else "")
                // The cloud fills while a backup or restore runs, then turns green with a tick.
                val filling = b.task == BackupTask.Sync || b.task == BackupTask.Restore
                var wasFilling by remember { mutableStateOf(false) }
                var cloudDone by remember { mutableStateOf(false) }
                LaunchedEffect(b.task) {
                    if (filling) {
                        wasFilling = true
                        cloudDone = false
                    } else if (wasFilling) {
                        wasFilling = false
                        if (b.noteGood) {
                            cloudDone = true
                            kotlinx.coroutines.delay(CLOUD_DONE_SHOW_MS)
                            cloudDone = false
                        }
                    }
                }
                AnimatedVisibility(
                    filling || cloudDone,
                    enter = fadeIn(tween(SuiMotion.FADE)) + expandVertically(tween(SuiMotion.MOVE, easing = SuiMotion.Ease)),
                    exit = fadeOut(tween(SuiMotion.FADE)) + shrinkVertically(tween(SuiMotion.MOVE, easing = SuiMotion.Ease)),
                ) {
                    BackupCloud(filling = filling, done = cloudDone)
                }
                // Fades between "Last backup…" and what it is doing now, with a spinner.
                AnimatedContent(
                    b.task,
                    transitionSpec = { fadeIn(tween(SuiMotion.FADE)) togetherWith fadeOut(tween(SuiMotion.FADE)) },
                    label = "backupLine",
                ) { task ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (task != null) {
                            Spinner(c.textSoft, 14.dp)
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(
                            when (task) {
                                null -> idleLine
                                BackupTask.Restore -> stringResource(R.string.settings_bringing_back_chats)
                                BackupTask.TurnOff -> stringResource(R.string.settings_turning_off)
                                else -> stringResource(R.string.settings_backing_up)
                            },
                            style = SuiType.bodySm,
                            color = c.textSub,
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val syncing = b.task == BackupTask.Sync
                    PillButton(
                        stringResource(if (syncing) R.string.settings_backing_up else R.string.settings_back_up_now),
                        { account.onIntent(AccountIntent.BackupNow) },
                        Modifier.weight(1f),
                        enabled = !b.busy,
                        small = true,
                        loading = syncing,
                    )
                    val stopping = b.task == BackupTask.TurnOff
                    PillButton(
                        stringResource(if (stopping) R.string.settings_turning_off else R.string.settings_turn_off),
                        onTurnOff,
                        Modifier.weight(1f),
                        enabled = !b.busy,
                        small = true,
                        loading = stopping,
                    )
                }
            }
            if (signedIn) {
                val restoring = b.task == BackupTask.Restore
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillButton(
                        stringResource(if (restoring) R.string.settings_restoring else R.string.settings_restore_from_cloud),
                        { account.onIntent(AccountIntent.BackupRestore) },
                        Modifier.weight(1f),
                        enabled = !b.busy,
                        small = true,
                        loading = restoring,
                    )
                    if (paused) {
                        val deleting = b.task == BackupTask.TurnOff
                        PillButton(
                            stringResource(if (deleting) R.string.settings_turning_off else R.string.settings_delete_backup),
                            onDeleteBackup,
                            Modifier.weight(1f),
                            enabled = !b.busy,
                            small = true,
                            loading = deleting,
                        )
                    }
                }
            }
            // The result of the last tap: a green tick when it worked.
            AnimatedVisibility(
                b.note != null && !b.busy,
                enter = fadeIn(tween(SuiMotion.FADE)) + expandVertically(tween(SuiMotion.MOVE, easing = SuiMotion.Ease)),
                exit = fadeOut(tween(SuiMotion.FADE)) + shrinkVertically(tween(SuiMotion.MOVE, easing = SuiMotion.Ease)),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (b.noteGood) {
                        Icon(Icons.Rounded.Check, null, tint = c.successDark, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(b.note.orEmpty(), style = SuiType.bodySm, color = if (b.noteGood) c.successDark else c.textSub)
                }
            }
        }
    }
}

@Composable
internal fun SettingRow(
    label: String,
    value: String,
    chevron: Boolean = true,
    color: Color? = null,
    enabled: Boolean = true,
    /** Never wrap the value (an email): it shrinks a little to fit instead. */
    oneLine: Boolean = false,
    /** A tile with this icon on the left. Rows with an icon use [IconSettingRow]'s layout. */
    icon: ImageVector? = null,
    /** Orange icon tile (the AI row). */
    accent: Boolean = false,
    /** Red icon tile (Delete my data). */
    danger: Boolean = false,
    /** A small line under the label. */
    sub: String? = null,
    /** Shown before the chevron, for a badge or an On dot. */
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    val c = LocalSui.current
    var m = Modifier.fillMaxWidth().heightIn(min = SuiSpace.row)
    if (onClick != null) m = m.clickable(enabled = enabled, onClick = onClick)
    if (icon != null) {
        IconSettingRow(m, label, value, icon, accent, danger, sub, color, enabled, chevron, trailing)
        return
    }
    val labelStyle = SuiType.body
    val valueStyle = SuiType.bodySm.copy(fontSize = 15.sp)
    val labelColor = if (!enabled) c.textSoft else color ?: c.text
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val density = androidx.compose.ui.platform.LocalDensity.current
    androidx.compose.foundation.layout.BoxWithConstraints(m.padding(horizontal = SuiSpace.pad), contentAlignment = Alignment.CenterStart) {
        // Label and value side by side when both fit on one line. A long value (an email,
        // a price with details) goes under the label instead of wrapping on the right.
        val fits = value.isEmpty() ||
            with(density) {
                val labelW = measurer.measure(label, labelStyle).size.width.toDp()
                val valueW = measurer.measure(value, valueStyle).size.width.toDp()
                labelW + SuiSpace.inner + valueW + (if (chevron) 24.dp else 0.dp) <= maxWidth
            }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (fits) {
                Text(label, style = labelStyle, color = labelColor, modifier = Modifier.weight(1f))
                Spacer(Modifier.width(SuiSpace.inner))
                Text(value, style = valueStyle, color = c.textSoft, maxLines = 1)
            } else {
                Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
                    Text(label, style = labelStyle, color = labelColor)
                    if (oneLine) {
                        FitText(value, style = valueStyle, color = c.textSoft)
                    } else {
                        Text(value, style = valueStyle, color = c.textSoft, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            if (chevron) {
                Spacer(Modifier.width(4.dp))
                Icon(Icons.Outlined.KeyboardArrowRight, null, tint = c.textSoft, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
internal fun <T> Segmented(options: List<T>, selected: T, label: @Composable (T) -> String, onPick: (T) -> Unit) {
    val c = LocalSui.current
    Row(Modifier.fillMaxWidth().clip(SuiShape.control).background(c.tile).padding(4.dp)) {
        options.forEach { o ->
            val on = o == selected
            Box(
                Modifier.weight(1f).clip(SuiShape.control).background(if (on) c.segmentOn else Color.Transparent).clickable {
                    onPick(o)
                }.padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                // Shrinks rather than breaking a word over two lines on narrow screens.
                FitText(
                    label(o),
                    style = SuiType.labelSm.copy(fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium),
                    color = if (on) c.text else c.textSub,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MemorySheet(chat: ChatUi, s: ChatState, onClose: () -> Unit) {
    val c = LocalSui.current
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var fact by remember { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = onClose, sheetState = sheet, containerColor = c.card, shape = SheetShape) {
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().imePadding().verticalScroll(rememberScrollState())
                .padding(horizontal = SuiSpace.page + 4.dp).padding(bottom = SuiSpace.section),
            verticalArrangement = Arrangement.spacedBy(SuiSpace.section),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.settings_memory), style = SuiType.title, color = c.text)
                Text(
                    stringResource(R.string.settings_facts_file_agent_keeps_across),
                    style = SuiType.bodySm,
                    color = c.textSoft,
                )
            }
            Column {
                if (s.memory.isEmpty()) {
                    Text(
                        stringResource(R.string.settings_nothing_saved_yet),
                        style = SuiType.bodySm,
                        color = c.textSoft,
                    )
                }
                s.memory.forEachIndexed { i, m ->
                    if (i > 0) ListDivider(inset = 0.dp)
                    Row(Modifier.fillMaxWidth().heightIn(min = SuiSpace.row), verticalAlignment = Alignment.CenterVertically) {
                        Text(m, style = SuiType.body, color = c.text, modifier = Modifier.weight(1f).padding(vertical = 8.dp))
                        IconButton(Icons.Outlined.Close, stringResource(R.string.settings_forget)) {
                            chat.onIntent(ChatIntent.RemoveMemory(m))
                        }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Field(fact, { fact = it }, stringResource(R.string.settings_add_a_fact), modifier = Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                PillButton(stringResource(R.string.settings_add), {
                    chat.onIntent(ChatIntent.AddMemory(fact))
                    fact = ""
                }, small = true, enabled = fact.isNotBlank())
            }
        }
    }
}

internal fun sizeLabel(bytes: Long): String = when {
    bytes >= 1L shl 30 -> "%.1f GB".format(bytes / (1L shl 30).toDouble())
    bytes >= 1L shl 20 -> "%.0f MB".format(bytes / (1L shl 20).toDouble())
    bytes >= 1L shl 10 -> "%.0f KB".format(bytes / 1024.0)
    else -> "$bytes B"
}

/** Where crash details and feedback go (the Play support address). */
internal const val SUPPORT_EMAIL = "rbremoveapp@gmail.com"

/** Shown once after a crash, so the reason can be emailed to us (or copied if there's no email app). */
@Composable
internal fun CrashNote(text: String, onClose: () -> Unit) {
    val c = LocalSui.current
    val ctx = LocalContext.current
    val subject = stringResource(R.string.settings_crash_subject)
    val copied = stringResource(R.string.settings_crash_copied, SUPPORT_EMAIL)
    AlertDialog(
        onDismissRequest = onClose,
        containerColor = c.card,
        title = { Text(stringResource(R.string.settings_the_app_closed_last_time), style = SuiType.title, color = c.text) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.settings_email_us_these_details_so), style = SuiType.bodySm, color = c.textSub)
                Box(
                    Modifier.heightIn(
                        max = 220.dp,
                    ).clip(SuiShape.row).background(c.tile).verticalScroll(rememberScrollState()).padding(SuiSpace.inner),
                ) {
                    Text(text.lines().take(14).joinToString("\n"), style = SuiType.mono, color = c.textSub)
                }
            }
        },
        confirmButton = {
            PillButton(stringResource(R.string.settings_email_us), {
                val email = android.content.Intent(android.content.Intent.ACTION_SENDTO, android.net.Uri.parse("mailto:"))
                email.putExtra(android.content.Intent.EXTRA_EMAIL, arrayOf(SUPPORT_EMAIL))
                email.putExtra(android.content.Intent.EXTRA_SUBJECT, subject)
                email.putExtra(android.content.Intent.EXTRA_TEXT, text)
                try {
                    ctx.startActivity(email)
                } catch (e: android.content.ActivityNotFoundException) {
                    // No email app: copy the details so they can be pasted anywhere.
                    val cm = ctx.getSystemService(android.content.ClipboardManager::class.java)
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("File Agent crash", text))
                    android.widget.Toast.makeText(ctx, copied, android.widget.Toast.LENGTH_LONG).show()
                }
                onClose()
            }, primary = true, small = true)
        },
        dismissButton = { PillButton(stringResource(R.string.settings_close), onClose, small = true) },
    )
}

/** A small orange label next to "Cloud backup": Plus (locked) or Paused. */
@Composable
private fun BackupBadge(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector) {
    val c = LocalSui.current
    Row(
        Modifier.clip(RoundedCornerShape(12.dp)).background(c.brandLighter).padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(icon, null, tint = c.brandDark, modifier = Modifier.size(14.dp))
        Text(label, style = SuiType.bodySm, color = c.brandDark, fontWeight = FontWeight.SemiBold)
    }
}

/** How long the green cloud stays after a backup worked. */
private const val CLOUD_DONE_SHOW_MS = 1800L
