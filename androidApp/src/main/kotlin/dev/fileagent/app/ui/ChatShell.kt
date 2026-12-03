package dev.fileagent.app.ui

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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.fileagent.app.FoundNas
import dev.fileagent.app.Provider
import dev.fileagent.app.R
import dev.fileagent.app.account.AccountIntent
import dev.fileagent.app.ai.AiIntent
import dev.fileagent.app.chat.ChatIntent
import dev.fileagent.app.chat.ChatState
import dev.fileagent.app.nas.NasIntent
import kotlinx.coroutines.launch

// ---- chat shell --------------------------------------------------------------------

@Composable
internal fun ChatShell(chat: ChatUi, s: ChatState, nas: NasUi, ai: AiUi, account: AccountUi, settings: SettingsUi) {
    val c = LocalSui.current
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var showFolders by remember { mutableStateOf(false) }
    val speak = rememberSpeaker()
    fun close() = scope.launch { drawer.close() }
    // Plan and messages left: opened by the usage pill, "Get messages", or sending with none left.
    if (account.state.usageSheet) KeySheet(ai, account) { account.onIntent(AccountIntent.CloseUsage) }
    // Back from Stripe checkout (or anywhere): reload messages left.
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        if (s.provider == dev.fileagent.app.Provider.Hosted) account.onIntent(AccountIntent.Refresh())
        onPauseOrDispose { }
    }

    BackHandler(drawer.isOpen) { close() }

    // No folders yet: ask first. No AI key yet: open Settings (the key is optional for Quick sort).
    fun send(text: String, images: List<Uri>) {
        when {
            s.chatPlaces.isEmpty() -> showFolders = true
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

    ModalNavigationDrawer(
        drawerState = drawer,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = c.sidebar,
                drawerShape = RoundedCornerShape(topEnd = 24.dp, bottomEnd = 24.dp),
                modifier = Modifier.width(300.dp),
            ) {
                Sidebar(
                    s,
                    onNew = {
                        chat.onIntent(ChatIntent.NewChat)
                        close()
                    },
                    onOpen = {
                        chat.onIntent(ChatIntent.OpenChat(it))
                        close()
                    },
                    onDelete = { chat.onIntent(ChatIntent.DeleteChat(it)) },
                    onFiles = {
                        chat.onIntent(ChatIntent.ShowFiles(true))
                        close()
                    },
                    onSettings = {
                        chat.onIntent(ChatIntent.ShowSettings(true))
                        close()
                    },
                )
            }
        },
    ) {
        Column(Modifier.fillMaxSize().background(c.page).safeDrawingPadding().imePadding()) {
            TopBar(
                title = if (s.items.isEmpty()) "" else s.title,
                onMenu = { scope.launch { drawer.open() } },
                onNew = { chat.onIntent(ChatIntent.NewChat) },
                newEnabled = !s.busy && s.items.isNotEmpty(),
                usage = if (s.provider == dev.fileagent.app.Provider.Hosted && account.state.hosted.signedUp) {
                    { UsagePill(account.state.hosted) { account.onIntent(AccountIntent.OpenUsage) } }
                } else {
                    null
                },
            )
            Box(Modifier.weight(1f)) {
                if (s.items.isEmpty() && !s.busy) {
                    Home(chat, s, nas, settings, onSend = { send(it, emptyList()) }, onQuick = ::quick, onFolders = { showFolders = true })
                } else {
                    Thread(chat, s, account, settings, speak)
                }
            }
            Composer(
                s = s,
                placeholder = if (s.plan != null) "Ask about this plan" else "Ask File Agent",
                onSend = ::send,
                onFolders = { showFolders = true },
                onSwitchModel = ::switchToVision,
            )
        }
    }

    if (showFolders) FoldersSheet(chat, s, nas, onClose = { showFolders = false })
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Sidebar(
    s: ChatState,
    onNew: () -> Unit,
    onOpen: (String) -> Unit,
    onDelete: (String) -> Unit,
    onFiles: () -> Unit,
    onSettings: () -> Unit,
) {
    val c = LocalSui.current
    var confirm by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxHeight().safeDrawingPadding().padding(horizontal = SuiSpace.inner, vertical = 8.dp)) {
        Row(Modifier.padding(SuiSpace.inner), verticalAlignment = Alignment.CenterVertically) {
            Image(
                painterResource(R.drawable.ic_logo),
                contentDescription = null,
                modifier = Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF161616)),
            )
            Spacer(Modifier.width(SuiSpace.inner))
            Text("File Agent", style = SuiType.title, color = c.text)
        }
        SideRow(Icons.Outlined.Add, "New chat", enabled = !s.busy, onClick = onNew)
        SideRow(Icons.Outlined.Folder, "Files", onClick = onFiles)
        Spacer(Modifier.height(SuiSpace.section))
        Text("Recents", style = SuiType.sub, color = c.textSoft, modifier = Modifier.padding(horizontal = SuiSpace.inner))
        Spacer(Modifier.height(8.dp))
        LazyColumn(Modifier.weight(1f)) {
            if (s.chats.isEmpty()) {
                item {
                    Text(
                        "Your chats will show up here.",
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
        Text("Long-press a chat to delete it.", style = SuiType.bodySm, color = c.textSoft, modifier = Modifier.padding(SuiSpace.inner))
        SideRow(Icons.Outlined.Settings, "Settings", onClick = onSettings)
    }

    confirm?.let { id ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            containerColor = c.card,
            title = { Text("Delete this chat?", style = SuiType.title, color = c.text) },
            text = { Text("Its messages are removed. Files are not touched.", style = SuiType.body, color = c.textSub) },
            confirmButton = {
                PillButton("Delete", {
                    onDelete(id)
                    confirm = null
                }, primary = true, small = true)
            },
            dismissButton = { PillButton("Cancel", { confirm = null }, small = true) },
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

@Composable
private fun TopBar(title: String, onMenu: () -> Unit, onNew: () -> Unit, newEnabled: Boolean, usage: (@Composable () -> Unit)? = null) {
    val c = LocalSui.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(Icons.Outlined.Menu, "Open chats", onClick = onMenu)
        Text(
            title,
            style = SuiType.label,
            color = c.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
        )
        usage?.invoke()
        IconButton(Icons.Outlined.Edit, "New chat", enabled = newEnabled, onClick = onNew)
    }
}

/**
 * File Agent AI: messages left, always in view. Turns orange when running low and red at zero,
 * where it reads "Get more". Tap to see the plan and buy more.
 */
@Composable
private fun UsagePill(hosted: dev.fileagent.app.HostedState, onClick: () -> Unit) {
    val c = LocalSui.current
    val h = hosted
    val left = h.left
    val (fg, bg) = when {
        left <= 0 -> c.errorDark to c.errorLighter
        left <= 25 -> c.brandDark to c.brandLighter
        else -> c.textSub to c.tile
    }
    val label = when {
        left <= 0 -> "Get more"
        h.plan == "plus" -> "Plus · $left left"
        else -> "$left left"
    }
    Row(
        Modifier.clip(SuiShape.pill).background(bg).clickable(onClick = onClick)
            .semantics {
                contentDescription =
                    if (left <= 0) "No File Agent AI messages left. Get more." else "$left File Agent AI messages left"
            }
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
    nasUi: NasUi,
    settings: SettingsUi,
    onSend: (String) -> Unit,
    onQuick: () -> Unit,
    onFolders: () -> Unit,
) {
    val c = LocalSui.current
    val place = s.chatPlaces.firstOrNull()
    val cfg = s.places.firstOrNull { it.name == place }
    val nas = nasUi.state.found.filter { f -> s.places.none { it.type == "smb" && it.host == f.host } }
    var connect by remember { mutableStateOf<FoundNas?>(null) }

    LaunchedEffect(Unit) { nasUi.onIntent(NasIntent.StartScan) }
    DisposableEffect(Unit) { onDispose { nasUi.onIntent(NasIntent.StopScan) } }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = SuiSpace.page, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(SuiSpace.section),
    ) {
        // Hello, and where we are (tap to change folder)
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            BoldHeadline("Hi there,", "let’s tidy.", size = 38)
            Row(
                Modifier.clip(SuiShape.pill).background(c.card).clickable(onClick = onFolders).padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    if (cfg?.type ==
                        "smb"
                    ) {
                        Icons.Outlined.Dns
                    } else {
                        Icons.Outlined.Folder
                    },
                    null,
                    tint = c.primary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(place ?: "Pick a folder", style = SuiType.labelSm, color = c.text)
                Spacer(Modifier.width(4.dp))
                Icon(Icons.Outlined.KeyboardArrowDown, null, tint = c.textSoft, modifier = Modifier.size(18.dp))
            }
        }

        settings.state.update?.let { UpdateCard(settings) }

        // The one big action: sort this folder now, free, no AI.
        OrangePanel {
            Text("Free, no AI needed", style = SuiType.sub.copy(fontWeight = FontWeight.SemiBold), color = Ink.copy(alpha = 0.75f))
            Text(
                "Sort ${place ?: "a folder"}\nin one tap.",
                style = TextStyle(fontSize = 30.sp, lineHeight = 34.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.8).sp),
                color = Ink,
            )
            InkButton("Quick sort", onQuick)
        }

        // Things to try
        Column {
            SectionLabel("Quick tidy")
            ListCard {
                ListRow(
                    "Old installers",
                    "Older copies of apps",
                    leading = {
                        IconTile(iconForExtension("apk"), c.successDark, c.successLighter)
                    },
                    onClick = { onSend("Find old or duplicate APK installers I can delete") },
                    trailing = { PillButton("Review", { onSend("Find old or duplicate APK installers I can delete") }, small = true) },
                )
                ListDivider()
                ListRow(
                    "Duplicates",
                    "Same file saved twice",
                    leading = {
                        IconTile(Icons.Outlined.ContentCopy, c.brandDark, c.brandLighter)
                    },
                    onClick = { onSend("Find duplicate files") },
                    trailing = { PillButton("Review", { onSend("Find duplicate files") }, small = true) },
                )
                ListDivider()
                ListRow(
                    "Big files",
                    "What takes up the most space",
                    leading = {
                        IconTile(Icons.Outlined.Search, c.infoDark, c.infoLighter)
                    },
                    onClick = { onSend("What's taking up the most space?") },
                    trailing = { PillButton("Review", { onSend("What's taking up the most space?") }, small = true) },
                )
            }
        }

        // NAS on the Wi-Fi
        if (nas.isNotEmpty() || nasUi.state.scanning) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 4.dp, bottom = SuiSpace.inner)) {
                    Text("On your Wi-Fi", style = SuiType.sub, color = c.textSoft)
                    if (nasUi.state.scanning) {
                        Spacer(Modifier.width(8.dp))
                        CircularProgressIndicator(Modifier.size(14.dp), color = c.textSoft, strokeWidth = 2.dp)
                    }
                }
                if (nas.isNotEmpty()) {
                    ListCard {
                        nas.forEachIndexed { i, f ->
                            if (i > 0) ListDivider()
                            ListRow(
                                f.name,
                                f.host,
                                leading = { IconTile(Icons.Outlined.Dns, c.successDark, c.successLighter) },
                                onClick = { connect = f },
                                trailing = { PillButton("Connect", { connect = f }, small = true) },
                            )
                        }
                    }
                }
            }
        }

        if (!s.hasApiKey) {
            PillButton("Set up AI to chat", { chat.onIntent(ChatIntent.ShowSettings(true)) }, icon = Icons.Outlined.ChatBubbleOutline)
        }
    }

    connect?.let { f -> NasConnectSheet(chat, s, nasUi, f.name, f.host, onClose = { connect = null }) }
}
