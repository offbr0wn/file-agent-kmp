package dev.fileagent.app.ui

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
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Undo
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import dev.fileagent.app.ReplyStyle
import dev.fileagent.app.ThemeMode
import dev.fileagent.app.account.AccountIntent
import dev.fileagent.app.chat.ChatIntent
import dev.fileagent.app.chat.ChatState
import dev.fileagent.app.settings.SettingsIntent

// ---- settings -------------------------------------------------------------------------

@Composable
internal fun SettingsScreen(chat: ChatUi, s: ChatState, nas: NasUi, ai: AiUi, account: AccountUi, settings: SettingsUi) {
    LaunchedEffect(Unit) { settings.onIntent(SettingsIntent.CountBin) }
    val c = LocalSui.current
    // Load plan, messages left and payment links, so Get Plus is ready to tap.
    LaunchedEffect(Unit) {
        account.onIntent(AccountIntent.Refresh())
        account.onIntent(AccountIntent.SyncStore)
    }
    var showKey by remember { mutableStateOf(false) }
    var showFolders by remember { mutableStateOf(false) }
    var showMemory by remember { mutableStateOf(false) }
    var confirmBin by remember { mutableStateOf(false) }
    var confirmBackupOff by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val activity = LocalContext.current.findActivity()
    val (files, bytes) = settings.state.bin ?: (0 to 0L)
    BackHandler { chat.onIntent(ChatIntent.ShowSettings(false)) }

    Column(Modifier.fillMaxSize().background(c.page).safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(Icons.Outlined.ArrowBack, "Back") { chat.onIntent(ChatIntent.ShowSettings(false)) }
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = SuiSpace.page, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(SuiSpace.section),
        ) {
            BoldHeadline("Settings", "", size = 40)
            // Your plan, front and centre.
            if (s.provider == Provider.Hosted && account.state.hosted.signedUp) {
                OrangePanel {
                    Text(
                        "YOUR PLAN",
                        style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp),
                        color = Ink.copy(alpha = 0.7f),
                    )
                    Text(
                        if (account.state.hosted.plan ==
                            "plus"
                        ) {
                            "Plus · ${account.state.hosted.left} left"
                        } else {
                            "${account.state.hosted.left} messages left"
                        },
                        style = TextStyle(
                            fontSize = 26.sp,
                            lineHeight = 30.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-0.5).sp,
                        ),
                        color = Ink,
                    )
                    InkButton(if (account.state.hosted.plan == "plus") "Manage" else "Get Plus or top up", {
                        if (account.state.hosted.plan == "plus" &&
                            account.state.hosted.canManage &&
                            activity != null
                        ) {
                            account.onIntent(AccountIntent.ManageSubscription)
                        } else {
                            account.onIntent(AccountIntent.OpenUsage)
                        }
                    }, arrow = account.state.hosted.plan != "plus")
                }
            }
            Column {
                SectionLabel("AI (optional)")
                ListCard {
                    SettingRow("AI", s.provider.label) { showKey = true }
                    ListDivider(inset = SuiSpace.pad)
                    if (s.provider != Provider.Hosted) SettingRow("Model", s.modelName) { showKey = true }
                    ListDivider(inset = SuiSpace.pad)
                    if (s.provider == Provider.Hosted) {
                        SettingRow("Messages left", if (account.state.hosted.signedUp) "${account.state.hosted.left}" else "") {
                            showKey =
                                true
                        }
                    } else if (s.provider == Provider.Local) {
                        SettingRow(
                            stringResource(R.string.model_file),
                            when (ai.state.localModel.status) {
                                ModelStatus.Ready -> stringResource(R.string.model_ready)
                                ModelStatus.Downloading -> stringResource(R.string.model_percent, ai.state.localModel.percent)
                                else -> stringResource(R.string.model_not_downloaded)
                            },
                        ) {
                            showKey =
                                true
                        }
                    } else {
                        SettingRow("API key", if (s.hasApiKey) "Saved" else "Not set") { showKey = true }
                    }
                }
                Text(
                    "Needed for chat. Quick sort works without it.",
                    style = SuiType.bodySm,
                    color = c.textSoft,
                    modifier = Modifier.padding(start = 4.dp, top = 8.dp),
                )
            }
            Column {
                SectionLabel(stringResource(R.string.look_and_feel))
                ListCard {
                    Column(Modifier.padding(SuiSpace.pad), verticalArrangement = Arrangement.spacedBy(SuiSpace.inner)) {
                        Text(stringResource(R.string.theme), style = SuiType.body, color = c.text)
                        Segmented(ThemeMode.entries, settings.state.theme, {
                            stringResource(it.label)
                        }) { settings.onIntent(SettingsIntent.SetTheme(it)) }
                    }
                    ListDivider(inset = SuiSpace.pad)
                    Column(Modifier.padding(SuiSpace.pad), verticalArrangement = Arrangement.spacedBy(SuiSpace.inner)) {
                        Text(stringResource(R.string.text_size), style = SuiType.body, color = c.text)
                        Segmented(listOf(1f, 1.15f, 1.3f), settings.state.textScale, {
                            if (it <
                                1.1f
                            ) {
                                "A"
                            } else if (it < 1.2f) {
                                "A+"
                            } else {
                                "A++"
                            }
                        }) { settings.onIntent(SettingsIntent.SetTextScale(it)) }
                    }
                    ListDivider(inset = SuiSpace.pad)
                    Column(Modifier.padding(SuiSpace.pad), verticalArrangement = Arrangement.spacedBy(SuiSpace.inner)) {
                        Text(stringResource(R.string.ai_replies), style = SuiType.body, color = c.text)
                        Segmented(ReplyStyle.entries, settings.state.replyStyle, {
                            stringResource(it.label)
                        }) { settings.onIntent(SettingsIntent.SetReplyStyle(it)) }
                    }
                }
            }
            Column {
                SectionLabel("Storage")
                ListCard {
                    SettingRow("Folders", "${s.places.size}") { showFolders = true }
                    ListDivider(inset = SuiSpace.pad)
                    SettingRow(
                        "Bin",
                        if (settings.state.bin ==
                            null
                        ) {
                            ""
                        } else if (files == 0) {
                            "Empty"
                        } else {
                            "$files files · ${sizeLabel(bytes)}"
                        },
                        chevron = false,
                    )
                    ListDivider(inset = SuiSpace.pad)
                    SettingRow("Clear bin after", "7 days", chevron = false)
                    ListDivider(inset = SuiSpace.pad)
                    SettingRow("Empty bin now", "", chevron = false, color = c.errorDark, enabled = files > 0) { confirmBin = true }
                }
            }
            Column {
                SectionLabel("Account")
                ListCard {
                    if (account.state.hosted.signedIn) {
                        SettingRow(
                            "Signed in",
                            account.state.hosted.email.ifBlank {
                                if (account.state.usesEmailSignIn) "Email" else "Google"
                            },
                            chevron = false,
                        )
                        ListDivider(inset = SuiSpace.pad)
                        if (account.state.hosted.plan == "plus") {
                            SettingRow("Plan", "Plus · ${account.state.hosted.left} messages left", chevron = false)
                            if (account.state.hosted.canManage) {
                                ListDivider(inset = SuiSpace.pad)
                                SettingRow("Manage Plus", "Change card or cancel") { account.onIntent(AccountIntent.ManageSubscription) }
                            }
                        } else {
                            SettingRow("Get Plus", "£4.99 a month · 1,000 messages", color = c.primary) {
                                account.onIntent(AccountIntent.Buy(dev.fileagent.app.Product.Plus))
                            }
                        }
                        ListDivider(inset = SuiSpace.pad)
                        SettingRow("Sign out", "", chevron = false) { account.onIntent(AccountIntent.SignOut) }
                    } else {
                        SettingRow(
                            if (account.state.usesEmailSignIn) "Sign in with email" else "Sign in with Google",
                            "For Plus and backup",
                        ) {
                            account.onIntent(AccountIntent.AskSignIn())
                        }
                    }
                }
                account.state.payNote?.let {
                    Text(it, style = SuiType.bodySm, color = c.textSub, modifier = Modifier.padding(start = 4.dp, top = 8.dp))
                }
            }
            Column {
                SectionLabel("Backup")
                BackupCard(account) { confirmBackupOff = true }
            }
            Column {
                SectionLabel("Privacy")
                ListCard {
                    SettingRow("Delete my data", "", chevron = false, color = c.errorDark) { confirmDelete = true }
                }
                Text(
                    "Deletes your File Agent AI account, messages left and cloud backup. Chats on this phone stay. " +
                        "You can also do this at file-agent.shashank201011.workers.dev/delete",
                    style = SuiType.bodySm,
                    color = c.textSoft,
                    modifier = Modifier.padding(start = 4.dp, top = 8.dp),
                )
                account.state.deleteNote?.let {
                    Text(it, style = SuiType.bodySm, color = c.textSub, modifier = Modifier.padding(start = 4.dp, top = 4.dp))
                }
            }
            Column {
                SectionLabel("Automation")
                ListCard {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = SuiSpace.row).padding(horizontal = SuiSpace.pad, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Daily auto-sort", style = SuiType.body, color = c.text)
                            Text("Sorts new Downloads once a day.", style = SuiType.bodySm, color = c.textSoft)
                        }
                        Switch(
                            checked = settings.state.autoSort,
                            onCheckedChange = { settings.onIntent(SettingsIntent.SetAutoSort(it)) },
                            colors = SwitchDefaults.colors(
                                checkedTrackColor = c.brand,
                                checkedThumbColor = Color.White,
                                checkedBorderColor = c.brand,
                                uncheckedTrackColor = c.tile,
                                uncheckedThumbColor = c.textSoft,
                                uncheckedBorderColor = c.stroke,
                            ),
                        )
                    }
                }
            }
            Column {
                SectionLabel("App")
                if (settings.state.update != null) {
                    UpdateCard(settings)
                } else {
                    ListCard {
                        SettingRow("Version", settings.state.appVersion, chevron = false)
                        // The Play version is updated by Google Play, so it has no update button.
                        if (dev.fileagent.app.BuildConfig.SELF_UPDATE) {
                            ListDivider(inset = SuiSpace.pad)
                            SettingRow("Check for updates", settings.state.updateStatus.orEmpty(), enabled = !settings.state.updateBusy) {
                                settings.onIntent(SettingsIntent.CheckUpdate())
                            }
                        }
                    }
                }
            }
            Column {
                SectionLabel("Memory")
                ListCard { SettingRow("Things File Agent remembers", "${s.memory.size}") { showMemory = true } }
            }
            if (s.undo.isNotEmpty()) PillButton("Undo last change", { chat.onIntent(ChatIntent.UndoLast) }, icon = Icons.Outlined.Undo)
        }
    }

    if (showKey) KeySheet(ai, account) { showKey = false }
    if (showFolders) FoldersSheet(chat, s, nas) { showFolders = false }
    if (showMemory) MemorySheet(chat, s) { showMemory = false }
    if (confirmBackupOff) {
        AlertDialog(
            onDismissRequest = { confirmBackupOff = false },
            containerColor = c.card,
            title = { Text("Turn off cloud backup?", style = SuiType.title, color = c.text) },
            text = {
                Text(
                    "Keep what's already in the cloud, or delete it too. Chats on this phone stay either way.",
                    style = SuiType.body,
                    color = c.textSub,
                )
            },
            confirmButton = {
                PillButton("Delete cloud copy", {
                    account.onIntent(AccountIntent.BackupOff(deleteCloud = true))
                    confirmBackupOff = false
                }, danger = true, small = true)
            },
            dismissButton = {
                PillButton("Keep it", {
                    account.onIntent(AccountIntent.BackupOff(deleteCloud = false))
                    confirmBackupOff = false
                }, primary = true, small = true)
            },
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = c.card,
            title = { Text("Delete my data?", style = SuiType.title, color = c.text) },
            text = {
                Text(
                    "This deletes your File Agent AI account, messages left and cloud backup straight away. It can't be undone. " +
                        "Chats on this phone stay. A Google Play subscription is cancelled in the Play Store.",
                    style = SuiType.body,
                    color = c.textSub,
                )
            },
            confirmButton = {
                PillButton("Delete", {
                    account.onIntent(AccountIntent.DeleteMyData)
                    confirmDelete = false
                }, danger = true, small = true)
            },
            dismissButton = { PillButton("Cancel", { confirmDelete = false }, primary = true, small = true) },
        )
    }
    if (confirmBin) {
        AlertDialog(
            onDismissRequest = { confirmBin = false },
            containerColor = c.card,
            title = { Text("Empty the bin?", style = SuiType.title, color = c.text) },
            text = { Text("Files in the bin go for good. This can't be undone.", style = SuiType.body, color = c.textSub) },
            confirmButton = {
                PillButton("Empty", {
                    settings.onIntent(SettingsIntent.EmptyBin)
                    confirmBin = false
                }, primary = true, small = true)
            },
            dismissButton = { PillButton("Cancel", { confirmBin = false }, small = true) },
        )
    }
}

/** Cloud backup: on or off, last backup, space used, and restore. */
@Composable
private fun BackupCard(account: AccountUi, onTurnOff: () -> Unit) {
    val c = LocalSui.current
    val b = account.state.backup
    val plus = account.state.hosted.plan == "plus"
    val signedIn = account.state.hosted.signedIn
    ListCard {
        Column(Modifier.fillMaxWidth().padding(SuiSpace.pad), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Phone backup", style = SuiType.body, color = c.text)
            Text(
                "Your chats are in your Google backup, locked with your screen lock. Keys and passwords are left out.",
                style = SuiType.bodySm,
                color = c.textSoft,
            )
            ListDivider()
            Text("Cloud backup" + if (!plus && !b.on) " · Plus" else "", style = SuiType.body, color = c.text)
            if (!b.on) {
                Text(
                    "Chats and pictures, encrypted and kept with your account. Sign in on a new phone and they come back.",
                    style = SuiType.bodySm,
                    color = c.textSoft,
                )
                val label = when {
                    !signedIn -> "Sign in to back up"
                    plus -> "Turn on cloud backup"
                    else -> "Get Plus to turn on"
                }
                PillButton(
                    label,
                    {
                        when {
                            !signedIn -> account.onIntent(AccountIntent.AskSignIn("Sign in to back up your chats."))
                            plus -> account.onIntent(AccountIntent.BackupOn)
                            else -> account.onIntent(AccountIntent.Buy(dev.fileagent.app.Product.Plus))
                        }
                    },
                    Modifier.fillMaxWidth(),
                    primary = true,
                    enabled = !b.busy,
                )
            } else {
                val last = if (b.lastSync ==
                    0L
                ) {
                    "Not yet"
                } else {
                    android.text.format.DateUtils.getRelativeTimeSpanString(b.lastSync).toString()
                }
                Text(
                    (if (b.busy) "Backing up…" else "Last backup: $last") +
                        (if (b.quota > 0) " · ${sizeLabel(b.used)} of ${sizeLabel(b.quota)}" else ""),
                    style = SuiType.bodySm,
                    color = c.textSub,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillButton("Back up now", {
                        account.onIntent(AccountIntent.BackupNow)
                    }, Modifier.weight(1f), enabled = !b.busy, small = true)
                    PillButton("Turn off", onTurnOff, Modifier.weight(1f), enabled = !b.busy, small = true)
                }
            }
            if (signedIn) {
                PillButton("Restore from cloud", {
                    account.onIntent(AccountIntent.BackupRestore)
                }, Modifier.fillMaxWidth(), enabled = !b.busy, small = true)
            }
            b.note?.let { Text(it, style = SuiType.bodySm, color = c.textSub) }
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
    onClick: (() -> Unit)? = null,
) {
    val c = LocalSui.current
    var m = Modifier.fillMaxWidth().heightIn(min = SuiSpace.row)
    if (onClick != null) m = m.clickable(enabled = enabled, onClick = onClick)
    Row(m.padding(horizontal = SuiSpace.pad), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = SuiType.body, color = if (!enabled) c.textSoft else color ?: c.text, modifier = Modifier.weight(1f))
        Text(value, style = SuiType.bodySm.copy(fontSize = 15.sp), color = c.textSoft)
        if (chevron) {
            Spacer(Modifier.width(4.dp))
            Icon(Icons.Outlined.KeyboardArrowRight, null, tint = c.textSoft, modifier = Modifier.size(20.dp))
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
                Modifier.weight(1f).clip(SuiShape.control).background(if (on) c.page else Color.Transparent).clickable {
                    onPick(o)
                }.padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label(o),
                    style = SuiType.labelSm.copy(fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium),
                    color = if (on) c.text else c.textSub,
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
                Text("Memory", style = SuiType.title, color = c.text)
                Text(
                    "Facts File Agent keeps across chats. Say \"remember that\" in a chat to add one.",
                    style = SuiType.bodySm,
                    color = c.textSoft,
                )
            }
            Column {
                if (s.memory.isEmpty()) Text("Nothing saved yet.", style = SuiType.bodySm, color = c.textSoft)
                s.memory.forEachIndexed { i, m ->
                    if (i > 0) ListDivider(inset = 0.dp)
                    Row(Modifier.fillMaxWidth().heightIn(min = SuiSpace.row), verticalAlignment = Alignment.CenterVertically) {
                        Text(m, style = SuiType.body, color = c.text, modifier = Modifier.weight(1f).padding(vertical = 8.dp))
                        IconButton(Icons.Outlined.Close, "Forget") { chat.onIntent(ChatIntent.RemoveMemory(m)) }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Field(fact, { fact = it }, "Add a fact", modifier = Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                PillButton("Add", {
                    chat.onIntent(ChatIntent.AddMemory(fact))
                    fact = ""
                }, small = true, enabled = fact.isNotBlank())
            }
        }
    }
}

private fun sizeLabel(bytes: Long): String = when {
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
    AlertDialog(
        onDismissRequest = onClose,
        containerColor = c.card,
        title = { Text("The app closed last time", style = SuiType.title, color = c.text) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Email us these details so we can fix it.", style = SuiType.bodySm, color = c.textSub)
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
            PillButton("Email us", {
                val email = android.content.Intent(android.content.Intent.ACTION_SENDTO, android.net.Uri.parse("mailto:"))
                email.putExtra(android.content.Intent.EXTRA_EMAIL, arrayOf(SUPPORT_EMAIL))
                email.putExtra(android.content.Intent.EXTRA_SUBJECT, "File Agent closed unexpectedly")
                email.putExtra(android.content.Intent.EXTRA_TEXT, text)
                try {
                    ctx.startActivity(email)
                } catch (e: android.content.ActivityNotFoundException) {
                    // No email app: copy the details so they can be pasted anywhere.
                    val cm = ctx.getSystemService(android.content.ClipboardManager::class.java)
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("File Agent crash", text))
                    android.widget.Toast.makeText(ctx, "Copied. Send it to $SUPPORT_EMAIL", android.widget.Toast.LENGTH_LONG).show()
                }
                onClose()
            }, primary = true, small = true)
        },
        dismissButton = { PillButton("Close", onClose, small = true) },
    )
}

/** A newer build is ready: what changed, and one button to get it. */
@Composable
internal fun UpdateCard(settings: SettingsUi) {
    val c = LocalSui.current
    val info = settings.state.update ?: return
    Column(
        Modifier.fillMaxWidth().clip(SuiShape.card).background(c.brandLighter).padding(SuiSpace.pad),
        verticalArrangement = Arrangement.spacedBy(SuiSpace.inner),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.ArrowUpward, null, tint = c.brandDark, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text("Update ready", style = SuiType.label, color = c.brandDark, modifier = Modifier.weight(1f))
            Text("Build ${info.build} · ${info.bytes / (1024 * 1024)} MB", style = SuiType.bodySm, color = c.brandDark)
        }
        val firstLine = info.notes.lineSequence().firstOrNull { it.isNotBlank() }
        if (firstLine != null) Text(firstLine, style = SuiType.bodySm, color = c.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
        settings.state.updateStatus?.let { Text(it, style = SuiType.labelSm, color = c.textSub) }
        if (settings.state.updateBusy) {
            LinearProgressIndicator(
                Modifier.fillMaxWidth().height(4.dp).clip(SuiShape.pill),
                color = c.brand,
                trackColor = c.tile,
            )
        }
        PillButton("Update", {
            settings.onIntent(SettingsIntent.InstallUpdate)
        }, Modifier.fillMaxWidth(), primary = true, enabled = !settings.state.updateBusy)
    }
}
