package dev.fileagent.app.ui

import android.net.Uri
import android.speech.tts.TextToSpeech
import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ArrowForward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Undo
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.fileagent.agent.Plan
import dev.fileagent.agent.PlannedAction
import dev.fileagent.app.ChatItem
import dev.fileagent.app.FoundNas
import dev.fileagent.app.ModelStatus
import dev.fileagent.app.PlaceConfig
import dev.fileagent.app.Provider
import dev.fileagent.app.R
import dev.fileagent.app.ReplyStyle
import dev.fileagent.app.ThemeMode
import dev.fileagent.app.account.AccountIntent
import dev.fileagent.app.account.AccountViewModel
import dev.fileagent.app.ai.AiIntent
import dev.fileagent.app.ai.AiViewModel
import dev.fileagent.app.chat.ChatIntent
import dev.fileagent.app.chat.ChatState
import dev.fileagent.app.chat.ChatViewModel
import dev.fileagent.app.nas.NasIntent
import dev.fileagent.app.nas.NasViewModel
import dev.fileagent.app.settings.SettingsIntent
import dev.fileagent.app.settings.SettingsViewModel
import dev.fileagent.app.viewer.ViewerIntent
import dev.fileagent.app.viewer.ViewerViewModel
import kotlinx.coroutines.launch

private val SheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)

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
            when {
                !settings.state.onboarded -> Welcome(chat, s, ai, account, settings, hasAccess, onGrantAccess)
                !hasAccess -> Gate(onGrantAccess)
                s.showSettings -> SettingsScreen(chat, s, nas, ai, account, settings)
                s.showFiles -> FilesRoute(chat, s, nas)
                else -> ChatShell(chat, s, nas, ai, account, settings)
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

// ---- sign in --------------------------------------------------------------------------

/**
 * Sign in with Google. Only shown when someone wants Plus, a top-up or cloud backup;
 * everything else works without an account.
 */
@Composable
private fun SignInPage(account: AccountUi, reason: String) {
    val c = LocalSui.current
    val activity = LocalContext.current.findActivity()
    Column(
        Modifier.fillMaxSize().background(c.page).safeDrawingPadding().padding(horizontal = SuiSpace.page + 8.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Image(
            painterResource(R.drawable.ic_logo),
            contentDescription = "File Agent logo",
            modifier = Modifier.size(80.dp).clip(RoundedCornerShape(20.dp)).background(Color(0xFF161616)),
        )
        Spacer(Modifier.height(SuiSpace.section))
        Text("Sign in", style = SuiType.display, color = c.text)
        Spacer(Modifier.height(8.dp))
        Text(reason, style = SuiType.body, color = c.textSub)
        Spacer(Modifier.height(SuiSpace.section))
        GateLine(Icons.Outlined.AutoAwesome, "Plus and top-ups")
        GateLine(Icons.Outlined.CloudUpload, "Back up your chats")
        GateLine(Icons.Outlined.PhoneAndroid, "Keep them on any phone")
        GateLine(
            Icons.Outlined.Lock,
            if (account.state.usesEmailSignIn) "No password. We don't keep your email" else "No email or name kept on our server",
        )
        Spacer(Modifier.height(SuiSpace.section + 8.dp))
        // Play version: Google first, with email as a fallback (also how app reviewers sign in).
        var useEmail by remember { mutableStateOf(account.state.usesEmailSignIn) }
        if (useEmail) {
            EmailSignIn(account)
        } else {
            PillButton(
                if (account.state.signingIn) "Signing in…" else "Continue with Google",
                { account.onIntent(AccountIntent.SignInWithGoogle) },
                Modifier.fillMaxWidth(),
                primary = true,
                icon = Icons.Outlined.AccountCircle,
                enabled = !account.state.signingIn && activity != null,
            )
            Spacer(Modifier.height(8.dp))
            PillButton("Use email instead", { useEmail = true }, Modifier.fillMaxWidth())
        }
        Spacer(Modifier.height(8.dp))
        PillButton("Not now", { account.onIntent(AccountIntent.CloseSignIn) }, Modifier.fillMaxWidth())
        account.state.signInError?.let {
            Spacer(Modifier.height(12.dp))
            Text(it, style = SuiType.bodySm, color = c.errorDark)
        }
        Spacer(Modifier.height(12.dp))
        Text("Everything else in File Agent works without an account.", style = SuiType.bodySm, color = c.textSoft)
    }
}

/** GitHub version: type your email, get a 6-digit code, type it in. No password. */
@Composable
private fun EmailSignIn(account: AccountUi) {
    val c = LocalSui.current
    var email by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = c.primary,
        unfocusedBorderColor = c.stroke,
        focusedTextColor = c.text,
        unfocusedTextColor = c.text,
        cursorColor = c.primary,
    )
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (account.state.codeSentTo == null) {
            OutlinedTextField(
                email, { email = it.trim() }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text("Email") }, shape = SuiShape.row, colors = fieldColors,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { account.onIntent(AccountIntent.EmailStart(email)) }),
            )
            PillButton(
                if (account.state.signingIn) "Sending…" else "Email me a code",
                { account.onIntent(AccountIntent.EmailStart(email)) },
                Modifier.fillMaxWidth(),
                primary = true,
                enabled = !account.state.signingIn && "@" in email,
            )
        } else {
            Text("We sent a 6-digit code to ${account.state.codeSentTo}", style = SuiType.body, color = c.textSub)
            OutlinedTextField(
                code, { v ->
                    code = v.filter { it.isDigit() }.take(6)
                    if (code.length == 6) account.onIntent(AccountIntent.EmailVerify(code))
                },
                Modifier.fillMaxWidth(), singleLine = true,
                label = { Text("Code") }, shape = SuiShape.row, colors = fieldColors,
                textStyle = SuiType.title.copy(letterSpacing = 6.sp),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { account.onIntent(AccountIntent.EmailVerify(code)) }),
            )
            PillButton(
                if (account.state.signingIn) "Checking…" else "Sign in",
                { account.onIntent(AccountIntent.EmailVerify(code)) },
                Modifier.fillMaxWidth(),
                primary = true,
                enabled = !account.state.signingIn && code.length == 6,
            )
            PillButton("Send a new code", {
                code = ""
                account.onIntent(AccountIntent.EmailStart(account.state.codeSentTo))
            }, Modifier.fillMaxWidth(), small = true, enabled = !account.state.signingIn)
        }
    }
}

// ---- first run ----------------------------------------------------------------------

@Composable
private fun Gate(onGrant: () -> Unit) = BoldAccess(granted = false, onGrant = onGrant)

/**
 * One screen of the bold design: big headline with an orange word on top, an orange panel
 * at the bottom with progress, one dark button and an optional quiet second button.
 */
@Composable
internal fun BoldStep(
    title: String,
    accent: String,
    sub: String,
    button: String,
    onButton: () -> Unit,
    step: Int? = null,
    total: Int = 5,
    onBack: (() -> Unit)? = null,
    enabled: Boolean = true,
    alt: Pair<String, () -> Unit>? = null,
    note: String? = null,
    panel: @Composable ColumnScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit = {},
) {
    val c = LocalSui.current
    val ink = Color(0xFF161616)
    Column(Modifier.fillMaxSize().background(c.page)) {
        Column(
            Modifier.weight(1f).fillMaxWidth().safeDrawingPadding().padding(horizontal = 28.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Row(Modifier.fillMaxWidth().height(SuiSpace.tap), verticalAlignment = Alignment.CenterVertically) {
                if (onBack !=
                    null
                ) {
                    Box(
                        Modifier.offset(
                            x = (-12).dp,
                        ).size(SuiSpace.tap).clip(CircleShape).clickable(onClickLabel = "Back", onClick = onBack),
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Outlined.ArrowBack, "Back", tint = c.text) }
                }
                Spacer(Modifier.weight(1f))
                if (step != null) Text("$step of $total", style = SuiType.sub, color = c.textSoft)
            }
            Text(
                androidx.compose.ui.text.buildAnnotatedString {
                    append(title)
                    append("\n")
                    pushStyle(androidx.compose.ui.text.SpanStyle(color = c.primary))
                    append(accent)
                    pop()
                },
                style = TextStyle(fontSize = 42.sp, lineHeight = 46.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-1.4).sp),
                color = c.text,
            )
            Text(sub, style = TextStyle(fontSize = 17.sp, lineHeight = 26.sp), color = c.textSub)
            content()
            Spacer(Modifier.height(8.dp))
        }
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)).background(c.primary)
                .navigationBarsPadding().padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (step != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    repeat(total) { i ->
                        Box(
                            Modifier.weight(1f).height(5.dp).clip(SuiShape.pill).background(
                                if (i <
                                    step
                                ) {
                                    ink
                                } else {
                                    ink.copy(alpha = 0.18f)
                                },
                            ),
                        )
                    }
                }
            }
            panel()
            Row(
                Modifier.fillMaxWidth().height(58.dp).clip(SuiShape.pill).background(if (enabled) ink else ink.copy(alpha = 0.35f))
                    .clickable(enabled = enabled, onClickLabel = button, onClick = onButton),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(button, style = SuiType.label.copy(fontSize = 17.sp, fontWeight = FontWeight.SemiBold), color = Color.White)
                Spacer(Modifier.width(10.dp))
                Icon(Icons.Outlined.ArrowForward, null, tint = Color.White, modifier = Modifier.size(20.dp))
            }
            if (alt !=
                null
            ) {
                Box(
                    Modifier.fillMaxWidth().height(40.dp).clip(SuiShape.pill).clickable(onClick = alt.second),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(alt.first, style = SuiType.labelSm, color = ink)
                }
            }
            if (note != null) {
                Text(
                    note,
                    style = SuiType.bodySm,
                    // Full ink: at 80% it was 3.7:1 on the orange panel, under WCAG AA (4.5:1).
                    color = ink,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }
        }
    }
}

/** "Allow file access": the 3 steps in the orange panel. */
@Composable
internal fun BoldAccess(granted: Boolean, onGrant: () -> Unit, onBack: (() -> Unit)? = null, step: Int? = null) {
    val c = LocalSui.current
    val ink = Color(0xFF161616)
    BoldStep(
        "Messy phone?", "Sorted.", "One tap to let File Agent see your files. You stay in charge of every move.",
        button = if (granted) "Next" else "Allow file access", onButton = onGrant, step = step, onBack = onBack,
        note = "Your files never leave your phone.",
        panel = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                listOf("Allow access", "Ask me to tidy", "Approve the plan").forEachIndexed { i, label ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        // Steps still to come get an ink ring rather than a tinted fill, so their
                        // numbers sit on the panel colour itself (4.6:1 instead of 3.6:1).
                        val circle = Modifier.size(28.dp).clip(CircleShape)
                        Box(
                            if (i == 0) {
                                circle.background(ink)
                            } else {
                                circle.border(1.5.dp, ink, CircleShape)
                            },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (i == 0 && granted) {
                                Icon(Icons.Outlined.Check, null, tint = c.primary, modifier = Modifier.size(16.dp))
                            } else {
                                Text(
                                    "${i + 1}",
                                    style = SuiType.sub.copy(fontWeight = FontWeight.Bold),
                                    color = if (i ==
                                        0
                                    ) {
                                        c.primary
                                    } else {
                                        ink
                                    },
                                )
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Text(label, style = SuiType.label, color = ink)
                    }
                }
            }
        },
    ) {
        Image(
            painterResource(R.drawable.ic_logo),
            contentDescription = null,
            modifier = Modifier.size(52.dp).clip(RoundedCornerShape(14.dp)).background(ink),
        )
    }
}

@Composable
private fun GateLine(icon: ImageVector, text: String) {
    val c = LocalSui.current
    Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconTile(icon)
        Spacer(Modifier.width(SuiSpace.inner))
        Text(text, style = SuiType.label, color = c.text)
    }
}

// ---- chat shell --------------------------------------------------------------------

@Composable
private fun ChatShell(chat: ChatUi, s: ChatState, nas: NasUi, ai: AiUi, account: AccountUi, settings: SettingsUi) {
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
private fun IconButton(icon: ImageVector, label: String, enabled: Boolean = true, onClick: () -> Unit) {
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

// ---- thread --------------------------------------------------------------------------

@Composable
private fun Thread(chat: ChatUi, s: ChatState, account: AccountUi, settings: SettingsUi, speak: ((String) -> Unit)?) {
    val list = rememberLazyListState()
    val pendingIndex = s.items.indexOfLast { it.kind == "plan" && it.status == "pending" }
    val openPlan = s.plan
    var expanded by remember(openPlan) { mutableStateOf(false) }
    val lastBinNote = s.items.indexOfLast { it.kind == "note" && "in bin" in it.text }
    val binEmptiedAfter = lastBinNote >= 0 && s.items.drop(lastBinNote + 1).any { it.kind == "note" && it.text.startsWith("Bin emptied") }

    LaunchedEffect(s.items.size, s.busy, s.items.lastOrNull()?.text?.length) {
        val total = list.layoutInfo.totalItemsCount
        if (total > 0) list.animateScrollToItem(total - 1)
    }

    LazyColumn(
        state = list,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = SuiSpace.page, vertical = SuiSpace.inner),
        verticalArrangement = Arrangement.spacedBy(SuiSpace.pad),
    ) {
        // One reply per turn: the AI's texts between two user messages are shown together, once.
        val replyAt = HashMap<Int, String>()
        run {
            var parts = mutableListOf<String>()
            var last = -1
            fun flush() {
                if (last >= 0) replyAt[last] = parts.joinToString("\n\n")
                parts = mutableListOf()
                last = -1
            }
            s.items.forEachIndexed { i, it ->
                when (it.kind) {
                    "assistant" -> if (it.text.isNotBlank()) {
                        parts += it.text.trim()
                        last = i
                    }
                    "user", "plan", "files", "error" -> flush()
                }
            }
            flush()
        }
        s.items.forEachIndexed { index, item ->
            when (item.kind) {
                "user" -> item { UserBubble(item.text, item.images) }
                "assistant" -> replyAt[index]?.let { text ->
                    item { AssistantText(text, speak, onReport = { text, done -> chat.onIntent(ChatIntent.Report(text, done)) }) }
                }
                "activity" -> item { Steps(item) }
                "error" -> item {
                    ErrorRow(item.text, onNewChat = {
                        chat.onIntent(ChatIntent.NewChat)
                    }, onGetMessages = { account.onIntent(AccountIntent.OpenUsage) })
                }
                "files" -> item {
                    FilesGrid(chat, item.text, item.images, item.picked.toSet(), enabled = !s.busy) {
                        chat.onIntent(ChatIntent.SetPicked(index, it.toList()))
                    }
                }
                "note" -> item {
                    val canEmpty = "in bin" in item.text && index == lastBinNote && !binEmptiedAfter
                    NoteRow(item.text, onEmptyBin = if (canEmpty) ({ settings.onIntent(SettingsIntent.EmptyBin) }) else null)
                }
                "plan" -> if (index == pendingIndex && openPlan != null) {
                    item {
                        PlanCard(
                            chat,
                            openPlan,
                            s.selected,
                            enabled = !s.busy && s.applying == null,
                            applying = s.applying,
                            expanded = expanded,
                            onExpand = { expanded = !expanded },
                        )
                    }
                } else {
                    item { PlanClosed(item) }
                }
            }
        }
        if (s.busy && s.items.lastOrNull()?.kind != "assistant") item { Thinking() }
    }
}

@Composable
internal fun UserBubble(text: String, images: List<String> = emptyList()) {
    val c = LocalSui.current
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (images.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                images.forEach { PictureThumb(java.io.File(it), 120.dp) }
            }
        }
        if (text.isNotBlank()) {
            Box(
                Modifier.widthIn(
                    max = 300.dp,
                ).clip(SuiShape.bubble).background(c.tile).padding(horizontal = SuiSpace.pad, vertical = SuiSpace.inner),
            ) {
                Text(text, style = SuiType.body, color = c.text)
            }
        }
    }
}

/** A sent picture, from the app's storage. */
@Composable
private fun PictureThumb(file: java.io.File, size: androidx.compose.ui.unit.Dp) {
    val c = LocalSui.current
    val ctx = LocalContext.current
    val px = with(LocalDensity.current) { size.roundToPx() }
    val bmp by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, file) { value = loadFileThumb(ctx, file, px) }
    Box(Modifier.size(size).clip(SuiShape.row).background(c.tile), contentAlignment = Alignment.Center) {
        bmp?.let { Image(it, contentDescription = "Picture", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
            ?: Icon(Icons.Outlined.Image, null, tint = c.textSoft)
    }
}

/** A picked picture waiting to be sent, with a small x to remove it. */
@Composable
private fun PickedThumb(uri: Uri, onRemove: () -> Unit) {
    val c = LocalSui.current
    val ctx = LocalContext.current
    val bmp by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, uri) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { ctx.contentResolver.loadThumbnail(uri, android.util.Size(240, 240), null).asImageBitmap() }.getOrNull()
        }
    }
    Box(Modifier.size(64.dp)) {
        Box(Modifier.fillMaxSize().clip(SuiShape.row).background(c.tile), contentAlignment = Alignment.Center) {
            bmp?.let {
                Image(it, contentDescription = "Picked picture", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
                ?: Icon(Icons.Outlined.Image, null, tint = c.textSoft)
        }
        Box(
            Modifier.align(Alignment.TopEnd).padding(4.dp).size(22.dp).clip(CircleShape).background(c.text)
                .clickable(onClickLabel = "Remove picture", onClick = onRemove),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Outlined.Close, null, tint = c.page, modifier = Modifier.size(14.dp)) }
    }
}

@Composable
internal fun AssistantText(text: String, speak: ((String) -> Unit)?, onReport: ((String, (Boolean) -> Unit) -> Unit)? = null) {
    val c = LocalSui.current
    val ctx = LocalContext.current
    var reported by remember(text) { mutableStateOf(false) }
    var ask by remember { mutableStateOf(false) }
    if (ask) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { ask = false },
            containerColor = c.card,
            title = { Text("Report this reply?", style = SuiType.title, color = c.text) },
            text = {
                Text(
                    "Send it to File Agent if it's wrong, rude or unsafe. Only the reply's text is sent.",
                    style = SuiType.body,
                    color = c.textSub,
                )
            },
            confirmButton = {
                PillButton("Report", {
                    ask = false
                    onReport?.invoke(plainText(text)) { ok ->
                        reported = ok
                        android.widget.Toast.makeText(
                            ctx,
                            if (ok) "Thanks. We'll check it." else "Couldn't send. Try again.",
                            android.widget.Toast.LENGTH_SHORT,
                        ).show()
                    }
                }, primary = true, small = true)
            },
            dismissButton = { PillButton("Cancel", { ask = false }, small = true) },
        )
    }
    val clip = androidx.compose.ui.platform.LocalClipboardManager.current
    Column(Modifier.fillMaxWidth()) {
        RichText(text)
        Row(Modifier.padding(top = 2.dp)) {
            if (speak != null) {
                Box(
                    Modifier.size(SuiSpace.tapSm).clip(CircleShape).clickable(onClickLabel = "Read aloud") { speak(plainText(text)) },
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Outlined.VolumeUp, "Read aloud", tint = c.textSoft, modifier = Modifier.size(20.dp)) }
            }
            Box(
                Modifier.size(SuiSpace.tapSm).clip(CircleShape).clickable(onClickLabel = "Copy") {
                    clip.setText(androidx.compose.ui.text.AnnotatedString(plainText(text)))
                },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Outlined.ContentCopy, "Copy", tint = c.textSoft, modifier = Modifier.size(18.dp)) }
            if (onReport != null) {
                Box(
                    Modifier.size(SuiSpace.tapSm).clip(CircleShape).clickable(enabled = !reported, onClickLabel = "Report reply") {
                        ask = true
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Outlined.Flag,
                        if (reported) "Reported" else "Report reply",
                        tint = if (reported) c.primary else c.textSoft,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

/** The reply without its ** marks, for reading aloud and copying. */
private fun plainText(text: String) = text.replace("**", "").replace("`", "")

/**
 * The AI's reply, drawn nicely: paragraphs with space between, "- " and "1." lists with a
 * hanging indent, and **bold** words. Anything else shows as plain text.
 */
@Composable
internal fun RichText(text: String) {
    val c = LocalSui.current
    val blocks = text.trim().split(Regex("\n\\s*\n"))
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        blocks.forEach { block ->
            val lines = block.lines().filter { it.isNotBlank() }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                lines.forEach { raw ->
                    val line = raw.trim().removePrefix("#").removePrefix("#").removePrefix("#").trim().let {
                        if (raw.trim().startsWith("#")) "**$it**" else it
                    }
                    val bullet = Regex("^[-*•]\\s+(.*)").find(line)
                    val number = Regex("^(\\d+)[.)]\\s+(.*)").find(line)
                    when {
                        bullet != null -> ListLine("•", bullet.groupValues[1])
                        number != null -> ListLine(number.groupValues[1] + ".", number.groupValues[2])
                        else -> Text(boldMarks(line, c.text), style = SuiType.body, color = c.text)
                    }
                }
            }
        }
    }
}

@Composable
private fun ListLine(mark: String, body: String) {
    val c = LocalSui.current
    Row(Modifier.fillMaxWidth()) {
        Text(mark, style = SuiType.body.copy(fontWeight = FontWeight.ExtraBold), color = c.primary, modifier = Modifier.width(22.dp))
        Text(boldMarks(body, c.text), style = SuiType.body, color = c.text, modifier = Modifier.weight(1f))
    }
}

/** Turns **this** into bold and `this` into a quiet code look. */
private fun boldMarks(s: String, color: androidx.compose.ui.graphics.Color) = androidx.compose.ui.text.buildAnnotatedString {
    var i = 0
    val re = Regex("\\*\\*(.+?)\\*\\*|`([^`]+)`")
    re.findAll(s).forEach { m ->
        append(s.substring(i, m.range.first))
        val bold = m.groups[1]?.value
        if (bold != null) {
            pushStyle(androidx.compose.ui.text.SpanStyle(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, color = color))
            append(bold)
            pop()
        } else {
            pushStyle(androidx.compose.ui.text.SpanStyle(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace))
            append(m.groups[2]!!.value)
            pop()
        }
        i = m.range.last + 1
    }
    append(s.substring(i))
}

/** Phone's text-to-speech, for reading replies aloud. Null until it is ready. */
@Composable
private fun rememberSpeaker(): ((String) -> Unit)? {
    val ctx = LocalContext.current
    var ready by remember { mutableStateOf(false) }
    val tts = remember { TextToSpeech(ctx.applicationContext) { ready = it == TextToSpeech.SUCCESS } }
    DisposableEffect(Unit) {
        onDispose {
            tts.stop()
            tts.shutdown()
        }
    }
    return if (ready) { text -> tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "reply") } else null
}

@Composable
private fun Thinking() {
    val c = LocalSui.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(c.brand))
        Spacer(Modifier.width(10.dp))
        Text("Thinking", style = SuiType.bodySm, color = c.textSoft)
    }
}

/** The AI's tool steps: one quiet line, open on tap. */
@Composable
private fun Steps(item: ChatItem) {
    val c = LocalSui.current
    var open by remember { mutableStateOf(false) }
    val lines = item.text.lines().filter { it.isNotBlank() }
    val label = when (item.status) {
        "running" -> lines.lastOrNull() ?: "Working"
        "failed" -> if (lines.size == 1) "Stopped after 1 step" else "Stopped after ${lines.size} steps"
        else -> if (lines.size == 1) "Worked in 1 step" else "Worked in ${lines.size} steps"
    }
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.clip(SuiShape.control).clickable(enabled = lines.isNotEmpty()) { open = !open }.padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when (item.status) {
                "running" -> CircularProgressIndicator(Modifier.size(14.dp), color = c.textSoft, strokeWidth = 2.dp)
                "failed" -> Icon(Icons.Outlined.Close, null, tint = c.errorDark, modifier = Modifier.size(16.dp))
                else -> Icon(Icons.Outlined.Check, null, tint = c.textSoft, modifier = Modifier.size(16.dp))
            }
            Spacer(Modifier.width(8.dp))
            Text(
                label,
                style = SuiType.bodySm,
                color = c.textSoft,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (lines.isNotEmpty()) {
                Icon(
                    if (open) Icons.Outlined.ExpandMore else Icons.Outlined.KeyboardArrowRight,
                    null,
                    tint = c.textSoft,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        if (open) {
            Spacer(Modifier.height(8.dp))
            Box(
                Modifier.fillMaxWidth().clip(
                    SuiShape.row,
                ).background(c.tile).heightIn(max = 240.dp).verticalScroll(rememberScrollState()).padding(SuiSpace.inner),
            ) {
                Column(Modifier.horizontalScroll(rememberScrollState())) {
                    lines.takeLast(60).forEach { Text(it, style = SuiType.mono, color = c.textSub) }
                }
            }
        }
    }
}

/**
 * Files the AI showed, as a picture grid. Tap a picture to open or play it,
 * tick the round mark to pick it, then move the picked ones to the bin.
 */
@Composable
private fun FilesGrid(
    chat: ChatUi,
    title: String,
    paths: List<String>,
    picks: Set<String>,
    enabled: Boolean,
    onPicked: (Set<String>) -> Unit,
) {
    val c = LocalSui.current
    val viewFile = LocalFileViewer.current
    val ctx = LocalContext.current
    // Ticks live in the chat (saved, and sent to the AI), not just on screen.
    val picked = picks
    fun pick(v: Set<String>) = onPicked(paths.filter { it in v }.toSet())
    var all by remember(paths) { mutableStateOf(false) }
    val shown = if (all) paths else paths.take(12)

    Column(
        Modifier.fillMaxWidth().clip(SuiShape.card).background(c.card).padding(SuiSpace.inner),
        verticalArrangement = Arrangement.spacedBy(SuiSpace.inner),
    ) {
        Row(Modifier.padding(start = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    title.ifBlank {
                        "${paths.size} files"
                    },
                    style = SuiType.label,
                    color = c.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    if (picked.isEmpty()) "Tap to open. Tick to pick." else "${picked.size} picked. Ask me to move them.",
                    style = SuiType.bodySm,
                    color = c.textSoft,
                )
            }
            Text(
                if (picked.size == paths.size) "None" else "All",
                style = SuiType.labelSm,
                color = c.textSub,
                modifier = Modifier.clip(SuiShape.pill).clickable(enabled = enabled) {
                    pick(if (picked.size == paths.size) emptySet() else paths.toSet())
                }.padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
        shown.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { path ->
                    FileCell(
                        chat,
                        path,
                        on = path in picked,
                        modifier = Modifier.weight(1f),
                        onOpen = { viewFile(path) },
                        onTick = { if (enabled) pick(if (path in picked) picked - path else picked + path) },
                    )
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        if (paths.size > 12) {
            Text(
                if (all) "Show fewer" else "Show all ${paths.size}",
                style = SuiType.labelSm,
                color = c.textSub,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().clip(SuiShape.pill).clickable { all = !all }.padding(vertical = SuiSpace.inner),
            )
        }
        if (picked.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().clip(
                    RoundedCornerShape(24.dp),
                ).background(c.primary).padding(start = 18.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "${picked.size} picked",
                    style = SuiType.label.copy(fontWeight = FontWeight.ExtraBold),
                    color = Ink,
                    modifier = Modifier.weight(1f),
                )
                InkButton("Move to bin", {
                    chat.onIntent(ChatIntent.BinPicked(paths.filter { it in picked }))
                }, Modifier.width(170.dp), enabled = enabled, arrow = false)
            }
        }
    }
}

@Composable
private fun FileCell(chat: ChatUi, path: String, on: Boolean, modifier: Modifier, onOpen: () -> Unit, onTick: () -> Unit) {
    val c = LocalSui.current
    val ctx = LocalContext.current
    val name = path.substringAfterLast('/')
    val ext = name.substringAfterLast('.', "").lowercase()
    val file = remember(path) { chat.localFileFor(path) }
    val px = with(LocalDensity.current) { 160.dp.roundToPx() }
    val bmp by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, path) {
        value = file?.let { loadFileThumb(ctx, it, px) }
    }
    val video = ext in setOf("mp4", "mkv", "mov", "webm", "3gp", "avi", "m4v")
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(1f).clip(SuiShape.row).background(c.tile)
                .border(if (on) 3.dp else 0.dp, if (on) c.brand else Color.Transparent, SuiShape.row)
                .clickable(onClickLabel = "Open $name", onClick = onOpen),
            contentAlignment = Alignment.Center,
        ) {
            val img = bmp
            if (img != null) {
                Image(img, contentDescription = name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                Icon(iconForExtension(ext), null, tint = c.textSoft, modifier = Modifier.size(32.dp))
            }
            if (video) {
                Box(
                    Modifier.size(36.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Outlined.PlayArrow, "Play", tint = Color.White, modifier = Modifier.size(22.dp)) }
            }
            Box(
                Modifier.align(
                    Alignment.TopEnd,
                ).size(SuiSpace.tapSm).clickable(onClickLabel = if (on) "Unpick" else "Pick", onClick = onTick),
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.clip(CircleShape).background(if (on) Color.Transparent else Color.Black.copy(alpha = 0.35f))) { RoundTick(on) }
            }
        }
        Text(name, style = SuiType.bodySm, color = c.textSub, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun ErrorRow(text: String, onNewChat: () -> Unit, onGetMessages: () -> Unit = {}) {
    val c = LocalSui.current
    // Out of messages: the orange panel, not an error.
    if ("no AI messages left" in text) {
        OrangePanel {
            Text(
                "Out of\nmessages.",
                style = TextStyle(fontSize = 30.sp, lineHeight = 34.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.8).sp),
                color = Ink,
            )
            Text("Get Plus or a top-up to keep chatting. Quick sort still works for free.", style = SuiType.body, color = Ink)
            InkButton("Get Plus or top up", onGetMessages)
        }
        return
    }
    var open by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().clip(SuiShape.card).background(c.errorLighter).padding(SuiSpace.pad),
        verticalArrangement = Arrangement.spacedBy(SuiSpace.inner),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Close, null, tint = c.errorDark, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(SuiSpace.inner))
            Text("Stopped", style = SuiType.label, color = c.errorDark, modifier = Modifier.weight(1f))
            Text(
                if (open) "Hide" else "Details",
                style = SuiType.labelSm,
                color = c.errorDark,
                modifier = Modifier.clip(SuiShape.pill).clickable { open = !open }.padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
        // Full message, selectable so it can be copied.
        if (open) {
            androidx.compose.foundation.text.selection.SelectionContainer {
                Text(text, style = SuiType.bodySm, color = c.errorDark)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(SuiSpace.inner)) {
            Text(
                "Send again to retry, or",
                style = SuiType.bodySm,
                color = c.errorDark,
                modifier = Modifier.align(Alignment.CenterVertically),
            )
            PillButton("New chat", onNewChat, small = true, icon = Icons.Outlined.Edit)
        }
    }
}

/** Status after Apply / Discard / Undo, with the "Delete for good" card when files are in the bin. */
@Composable
internal fun NoteRow(text: String, onEmptyBin: (() -> Unit)? = null) {
    val c = LocalSui.current
    var confirm by remember { mutableStateOf(false) }
    val (icon, tint) = when {
        "failed" in text -> Icons.Outlined.Close to c.errorDark
        text.startsWith("Applied") || text.startsWith("Moved") || "in bin" in text -> Icons.Outlined.Check to c.successDark
        text.startsWith("Undid") -> Icons.Outlined.Undo to c.textSub
        text.startsWith("Bin emptied") -> Icons.Outlined.DeleteOutline to c.errorDark
        else -> Icons.Outlined.Close to c.textSoft
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(SuiSpace.inner)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            Row(
                Modifier.clip(SuiShape.pill).background(c.tile).padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(icon, null, tint = tint, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text(text.removeSuffix("."), style = SuiType.labelSm, color = c.textSub)
            }
        }
        if (onEmptyBin != null) {
            Column(
                Modifier.fillMaxWidth().clip(SuiShape.card).background(c.card).padding(SuiSpace.pad),
                verticalArrangement = Arrangement.spacedBy(SuiSpace.inner),
            ) {
                Text("Space you can free", style = SuiType.label, color = c.text)
                Text("The bin clears itself in 7 days. Or free it now.", style = SuiType.bodySm, color = c.textSoft)
                PillButton("Delete for good", {
                    confirm = true
                }, Modifier.fillMaxWidth(), icon = Icons.Outlined.DeleteOutline, danger = true)
            }
        }
    }
    if (confirm && onEmptyBin != null) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            containerColor = c.card,
            title = { Text("Delete for good?", style = SuiType.title, color = c.text) },
            text = { Text("Empties the bin. You can't undo this.", style = SuiType.body, color = c.textSub) },
            confirmButton = {
                PillButton("Delete", {
                    onEmptyBin()
                    confirm = false
                }, primary = true, small = true)
            },
            dismissButton = { PillButton("Cancel", { confirm = false }, small = true) },
        )
    }
}

// ---- plan --------------------------------------------------------------------------

private fun PlannedAction.path(): String = when (this) {
    is PlannedAction.Move -> from
    is PlannedAction.Delete -> path
    is PlannedAction.Mkdir -> path
}

private fun parentName(path: String): String = path.trim('/').substringBeforeLast('/', "").substringAfterLast('/').ifBlank { "place" }

private fun PlannedAction.destination(): String? = when (this) {
    is PlannedAction.Move -> to.substringBeforeLast('/', "").substringAfterLast('/')
    else -> null
}

/**
 * The plan as a real file list: each file with its own icon or logo, where it goes,
 * and a tick. One big button that says exactly what will happen.
 */
@Composable
private fun PlanCard(
    chat: ChatUi,
    plan: Plan,
    selected: Set<Int>,
    enabled: Boolean,
    applying: String?,
    expanded: Boolean,
    onExpand: () -> Unit,
) {
    val c = LocalSui.current
    val files = plan.actions.withIndex().filter { it.value !is PlannedAction.Mkdir }
    // A plan with only new folders still shows them, so the card is never "0 of 0".
    val foldersOnly = files.isEmpty()
    val rows = if (foldersOnly) plan.actions.withIndex().toList() else files
    val deletes = rows.count { it.value is PlannedAction.Delete }
    val moves = rows.size - deletes
    val ticked = rows.count { it.index in selected }
    val shown = if (expanded) rows else rows.take(4)
    // Short labels so the button never wraps. The count lives in the card header.
    val verb = when {
        foldersOnly -> if (rows.size == 1) "Make folder" else "Make folders"
        deletes > 0 && moves == 0 -> "Move to bin"
        deletes == 0 -> "Move files"
        else -> "Apply"
    }
    val noun = if (foldersOnly) (if (rows.size == 1) "folder" else "folders") else "files"

    val places = rows.mapNotNull { it.value.destination() }.distinct().size
    Column(Modifier.fillMaxWidth().clip(SuiShape.card).background(c.card)) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SectionLabel("The plan")
            BoldHeadline(
                "${rows.size} $noun,",
                when {
                    foldersOnly -> "ready to make."
                    deletes > 0 && moves == 0 -> "to the bin."
                    places > 1 -> "$places folders."
                    else -> "1 folder."
                },
                size = 30,
            )
        }
        Column {
            ListRow(
                "$ticked of ${rows.size} picked",
                when {
                    foldersOnly -> "New"
                    deletes > 0 && moves == 0 -> "Go to the bin, undo any time"
                    else -> "Will move"
                },
                leading = {
                    IconTile(
                        if (deletes >
                            0
                        ) {
                            Icons.Outlined.DeleteOutline
                        } else {
                            Icons.Outlined.FolderOpen
                        },
                        if (deletes >
                            0
                        ) {
                            c.errorDark
                        } else {
                            c.textSub
                        },
                        if (deletes > 0) c.errorLighter else c.tile,
                    )
                },
                trailing = {
                    Text(
                        if (ticked == rows.size) "None" else "All",
                        style = SuiType.labelSm,
                        color = c.textSub,
                        modifier = Modifier.clip(SuiShape.pill).clickable(enabled = enabled) {
                            chat.onIntent(ChatIntent.ToggleGroup(rows.map { it.index }))
                        }.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                },
            )
            shown.forEach { (i, a) ->
                ListDivider()
                val path = a.path()
                val name = path.substringAfterLast('/')
                val meta = when (a) {
                    is PlannedAction.Delete -> "To bin"
                    is PlannedAction.Move -> a.destination()?.let { "To $it" } ?: ""
                    is PlannedAction.Mkdir -> "New folder in ${parentName(path)}"
                }
                ListRow(
                    name,
                    meta,
                    leading = {
                        if (a is PlannedAction.Mkdir) IconTile(Icons.Outlined.Folder) else FileTile(name, chat.localFileFor(path))
                    },
                    onClick = if (enabled) ({ chat.onIntent(ChatIntent.Toggle(i)) }) else null,
                    trailing = { RoundTick(i in selected) },
                )
            }
            if (rows.size > 4) {
                ListDivider(inset = 0.dp)
                Text(
                    if (expanded) "Show fewer" else "Show ${rows.size - 4} more",
                    style = SuiType.labelSm,
                    color = c.textSub,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().clickable(onClick = onExpand).padding(vertical = SuiSpace.inner + 2.dp),
                )
            }
        }
        OrangePanel(shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)) {
            if (applying != null) {
                // Big videos to a NAS take a while: show it is working.
                Text(applying, style = SuiType.label, color = Ink)
                LinearProgressIndicator(
                    Modifier.fillMaxWidth().height(5.dp).clip(SuiShape.pill),
                    color = Ink,
                    trackColor = Ink.copy(alpha = 0.18f),
                )
                Text("Keep the app open until it's done.", style = SuiType.bodySm, color = Ink.copy(alpha = 0.8f))
            } else {
                InkButton(
                    if (ticked == rows.size ||
                        ticked == 0
                    ) {
                        verb
                    } else {
                        "$verb ($ticked)"
                    },
                    { chat.onIntent(ChatIntent.ApplyPlan) },
                    enabled = enabled && ticked > 0,
                    icon = if (deletes > 0) Icons.Outlined.DeleteOutline else null,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    InkTextButton("Not now", { chat.onIntent(ChatIntent.DiscardPlan) })
                    Spacer(Modifier.weight(1f))
                    Text("Undo any time", style = SuiType.bodySm, color = Ink.copy(alpha = 0.75f))
                }
            }
        }
    }
}

@Composable
private fun PlanClosed(item: ChatItem) {
    val c = LocalSui.current
    val label = when (item.status) {
        "applied" -> "Applied"
        "discarded" -> "Discarded"
        else -> "Pending"
    }
    Row(
        Modifier.fillMaxWidth().clip(SuiShape.card).border(1.dp, c.stroke, SuiShape.card).padding(SuiSpace.pad),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            item.text.ifBlank {
                "Plan"
            },
            style = SuiType.bodySm,
            color = c.textSub,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(SuiSpace.inner))
        Text(label, style = SuiType.labelSm, color = if (item.status == "applied") c.successDark else c.textSoft)
    }
}

// ---- composer ---------------------------------------------------------------------

@Composable
private fun Composer(
    s: ChatState,
    placeholder: String,
    onSend: (String, List<Uri>) -> Unit,
    onFolders: () -> Unit,
    onSwitchModel: () -> Unit,
) {
    val c = LocalSui.current
    var text by remember { mutableStateOf("") }
    var images by remember { mutableStateOf(listOf<Uri>()) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(4)) { uris ->
        images = (images + uris).distinct().take(4)
    }
    val enabled = !s.busy
    // Only block when we know for sure the model can't see pictures.
    val blind = images.isNotEmpty() && s.modelVision == false
    val ready = enabled && (text.isNotBlank() || images.isNotEmpty()) && !blind
    fun send() {
        if (!ready) return
        onSend(text, images)
        if (s.chatPlaces.isNotEmpty() && s.hasApiKey) {
            text = ""
            images = emptyList()
        }
    }
    val chipLabel = when {
        s.chatPlaces.isEmpty() -> "Choose folders"
        s.chatPlaces.size == 1 -> s.chatPlaces.first()
        else -> "${s.chatPlaces.first()} +${s.chatPlaces.size - 1}"
    }
    val shape = RoundedCornerShape(28.dp)
    Column(Modifier.fillMaxWidth().padding(start = SuiSpace.inner, end = SuiSpace.inner, bottom = SuiSpace.pad, top = 8.dp)) {
        if (blind) {
            Row(
                Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(SuiShape.row).background(c.brandLighter)
                    .padding(start = SuiSpace.pad, end = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.Image, null, tint = c.brandDark, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    "${s.modelName} can't see pictures",
                    style = SuiType.labelSm,
                    color = c.brandDark,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                PillButton("Switch", onSwitchModel, small = true)
            }
        }
        Column(
            Modifier.fillMaxWidth().clip(shape).background(c.card).border(1.dp, c.stroke, shape)
                .padding(start = SuiSpace.page, end = 8.dp, top = SuiSpace.pad, bottom = 8.dp),
        ) {
            if (images.isNotEmpty()) {
                Row(
                    Modifier.padding(bottom = SuiSpace.inner).horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    images.forEach { u -> PickedThumb(u) { images = images - u } }
                }
            }
            Box(Modifier.fillMaxWidth().padding(end = 8.dp)) {
                if (text.isEmpty()) {
                    Text(
                        if (images.isNotEmpty()) "Ask about the picture" else placeholder,
                        style = SuiType.body,
                        color = c.textSoft,
                    )
                }
                BasicTextField(
                    value = text,
                    onValueChange = {
                        text = it
                    },
                    enabled = enabled,
                    textStyle = SuiType.body.copy(color = c.text),
                    cursorBrush = SolidColor(c.text),
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.height(SuiSpace.inner))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    Modifier.size(SuiSpace.tapSm).clip(CircleShape).border(1.dp, c.stroke, CircleShape)
                        .clickable(enabled = enabled && images.size < 4, onClickLabel = "Add a picture") {
                            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Outlined.AddPhotoAlternate, "Add a picture", tint = c.textSub, modifier = Modifier.size(20.dp)) }
                Row(
                    Modifier.height(SuiSpace.tapSm).clip(SuiShape.pill).border(1.dp, c.stroke, SuiShape.pill)
                        .clickable(enabled = enabled, onClick = onFolders).padding(start = 12.dp, end = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Outlined.Folder,
                        null,
                        tint = if (s.chatPlaces.isEmpty()) c.brand else c.textSub,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        chipLabel,
                        style = SuiType.labelSm,
                        color = c.textSub,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 150.dp),
                    )
                    Icon(Icons.Outlined.KeyboardArrowDown, null, tint = c.textSoft, modifier = Modifier.size(16.dp))
                }
                Spacer(Modifier.weight(1f))
                Box(
                    Modifier.size(SuiSpace.tapSm).clip(CircleShape).background(if (ready) c.primary else c.tile)
                        .clickable(enabled = ready, onClickLabel = "Send", onClick = ::send),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Outlined.ArrowUpward, "Send", tint = if (ready) c.onStrong else c.textSoft, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

// ---- folders sheet ---------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FoldersSheet(chat: ChatUi, s: ChatState, nasUi: NasUi, onClose: () -> Unit) {
    val c = LocalSui.current
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var page by remember { mutableStateOf("list") } // list, phone, nas
    var connect by remember { mutableStateOf<FoundNas?>(null) }
    val nas = nasUi.state.found.filter { f -> s.places.none { it.type == "smb" && it.host == f.host } }

    LaunchedEffect(Unit) { nasUi.onIntent(NasIntent.StartScan) }
    DisposableEffect(Unit) { onDispose { nasUi.onIntent(NasIntent.StopScan) } }

    ModalBottomSheet(onDismissRequest = onClose, sheetState = sheet, containerColor = c.card, shape = SheetShape) {
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().imePadding().verticalScroll(rememberScrollState())
                .padding(horizontal = SuiSpace.page + 4.dp).padding(bottom = SuiSpace.section),
            verticalArrangement = Arrangement.spacedBy(SuiSpace.section),
        ) {
            when (page) {
                "phone" -> {
                    SheetHeader("Add a phone folder", onBack = { page = "list" })
                    PhoneFolderPicker(chat) { page = "list" }
                }
                "nas" -> {
                    SheetHeader("Local network", "Looking for drives on your Wi-Fi", onBack = { page = "list" })
                    NasScanList(nasUi.state.scanning, nas, onPick = { connect = it }, onManual = { connect = FoundNas("", "") })
                }
                else -> {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Folders for this chat", style = SuiType.title, color = c.text)
                        Text("File Agent only sees what you tick.", style = SuiType.bodySm, color = c.textSoft)
                    }
                    // A NAS that is off, or on another network, is hidden unless this chat uses it.
                    fun offline(p: PlaceConfig) = p.type == "smb" && p.host in nasUi.state.offline
                    val shownPlaces = s.places.filter { !offline(it) || it.name in s.chatPlaces }
                    val hidden = s.places.size - shownPlaces.size
                    if (shownPlaces.isNotEmpty()) {
                        Column {
                            SectionLabel("Saved")
                            shownPlaces.forEachIndexed { i, p ->
                                if (i > 0) ListDivider(inset = 40.dp + SuiSpace.inner)
                                val on = p.name in s.chatPlaces
                                PlainRow(
                                    p.name,
                                    if (offline(p)) "Offline. Not on this network." else p.description,
                                    leading = { IconTile(if (p.type == "smb") Icons.Outlined.Dns else Icons.Outlined.PhoneAndroid) },
                                    onClick = { chat.onIntent(ChatIntent.ToggleChatPlace(p.name)) },
                                    trailing = { RoundTick(on) },
                                )
                            }
                        }
                    }
                    if (hidden > 0) {
                        Text(
                            "$hidden NAS ${if (hidden == 1) "folder" else "folders"} hidden. They show when you're on that Wi-Fi.",
                            style = SuiType.bodySm,
                            color = c.textSoft,
                        )
                    }
                    if (nas.isNotEmpty() || nasUi.state.scanning) {
                        Column {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(start = 4.dp, bottom = SuiSpace.inner),
                            ) {
                                Text("On your Wi-Fi", style = SuiType.sub, color = c.textSoft)
                                if (nasUi.state.scanning) {
                                    Spacer(Modifier.width(8.dp))
                                    CircularProgressIndicator(Modifier.size(14.dp), color = c.textSoft, strokeWidth = 2.dp)
                                }
                            }
                            nas.forEachIndexed { i, f ->
                                if (i > 0) ListDivider(inset = 40.dp + SuiSpace.inner)
                                PlainRow(
                                    f.name,
                                    f.host,
                                    leading = { IconTile(Icons.Outlined.Dns, c.successDark, c.successLighter) },
                                    onClick = { connect = f },
                                    trailing = { PillButton("Connect", { connect = f }, small = true) },
                                )
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(SuiSpace.inner)) {
                        PillButton("Phone folder", { page = "phone" }, icon = Icons.Outlined.Add)
                        PillButton("NAS", { page = "nas" }, icon = Icons.Outlined.Dns)
                    }
                    PillButton(
                        "Done · ${s.chatPlaces.size} ${if (s.chatPlaces.size == 1) "folder" else "folders"}",
                        onClose,
                        Modifier.fillMaxWidth(),
                        primary = true,
                    )
                }
            }
        }
    }

    connect?.let { f ->
        NasConnectSheet(chat, s, nasUi, f.name, f.host, onClose = {
            connect = null
            if (f.host.isNotEmpty()) page = "list"
        })
    }
}

@Composable
internal fun SheetHeader(title: String, sub: String? = null, onBack: () -> Unit) {
    val c = LocalSui.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(Icons.Outlined.ArrowBack, "Back", onClick = onBack)
        Spacer(Modifier.width(4.dp))
        Column {
            Text(title, style = SuiType.title, color = c.text)
            if (sub != null) Text(sub, style = SuiType.bodySm, color = c.textSoft)
        }
    }
}

/** A list row with no card around it (inside sheets). */
@Composable
private fun PlainRow(
    title: String,
    meta: String?,
    leading: @Composable () -> Unit,
    onClick: (() -> Unit)? = null,
    trailing: @Composable () -> Unit = {},
) {
    val c = LocalSui.current
    var m = Modifier.fillMaxWidth().heightIn(min = SuiSpace.row).clip(SuiShape.row)
    if (onClick != null) m = m.clickable(onClick = onClick)
    Row(m.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        leading()
        Spacer(Modifier.width(SuiSpace.inner))
        Column(Modifier.weight(1f)) {
            Text(title, style = SuiType.label, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!meta.isNullOrBlank()) {
                Text(
                    meta,
                    style = SuiType.bodySm,
                    color = c.textSoft,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(SuiSpace.inner))
        trailing()
    }
}

@Composable
private fun NasScanList(scanning: Boolean, nas: List<FoundNas>, onPick: (FoundNas) -> Unit, onManual: () -> Unit) {
    val c = LocalSui.current
    Column(verticalArrangement = Arrangement.spacedBy(SuiSpace.section)) {
        if (scanning) LinearProgressIndicator(Modifier.fillMaxWidth().height(3.dp), color = c.successDark, trackColor = c.tile)
        Column {
            SectionLabel(if (nas.isEmpty() && !scanning) "Nothing found" else "Found")
            nas.forEachIndexed { i, f ->
                if (i > 0) ListDivider(inset = 40.dp + SuiSpace.inner)
                PlainRow(
                    f.name,
                    "${f.host} · file sharing",
                    leading = { IconTile(Icons.Outlined.Dns, c.successDark, c.successLighter) },
                    onClick = { onPick(f) },
                    trailing = { Icon(Icons.Outlined.KeyboardArrowRight, null, tint = c.textSoft) },
                )
            }
        }
        Text("Not listed? Check it's on the same Wi-Fi, or type its address.", style = SuiType.bodySm, color = c.textSoft)
        PillButton("Type address", onManual, Modifier.fillMaxWidth())
    }
}

/** Sign in to a NAS, tick the shares to use, save them as places. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NasConnectSheet(chat: ChatUi, s: ChatState, nas: NasUi, foundName: String, foundHost: String, onClose: () -> Unit) {
    val c = LocalSui.current
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var name by remember { mutableStateOf(foundName.ifBlank { "NAS" }) }
    var host by remember { mutableStateOf(foundHost) }
    var user by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var picked by remember { mutableStateOf(setOf<String>()) }
    var manualShare by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val shares = nas.state.shares
    val signedIn = shares != null

    DisposableEffect(Unit) { onDispose { nas.onIntent(NasIntent.ClearSignIn) } }
    // One share only: tick it for them.
    LaunchedEffect(shares) { if (shares?.size == 1) picked = shares.toSet() }

    // Changing the login means signing in again.
    fun edited() {
        if (signedIn || nas.state.error != null) nas.onIntent(NasIntent.ClearSignIn)
        picked = emptySet()
        error = null
    }

    fun save() {
        val chosen = if (picked.isNotEmpty()) picked.toList() else listOf(manualShare.trim()).filter { it.isNotBlank() }
        if (chosen.isEmpty()) {
            error = "Pick a share"
            return
        }
        // The NAS's own name (like SHASHANK-NAS), never a bare address when we can help it.
        val isAddress = name.trim().all { it.isDigit() || it == '.' }
        val server = nas.state.serverName ?: name.trim().takeIf { !isAddress && it != "NAS" }.orEmpty()
        chosen.forEach { share ->
            // Folders are called by their share name. Add the NAS name only if that name is taken.
            val clash = s.places.any { it.name == share && !(it.type == "smb" && it.host == host.trim() && it.share == share) }
            val placeName = if (clash) "${server.ifBlank { host.trim() }} $share" else share
            error = ChatViewModel.placeProblem(placeName)
            if (error != null) return
            chat.onIntent(
                ChatIntent.AddPlace(
                    PlaceConfig(
                        name = placeName,
                        type = "smb",
                        host = host.trim(),
                        share = share,
                        user = user.trim(),
                        password = password,
                        server = server,
                    ),
                ),
            )
        }
        onClose()
    }

    ModalBottomSheet(onDismissRequest = onClose, sheetState = sheet, containerColor = c.card, shape = SheetShape) {
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().imePadding().verticalScroll(rememberScrollState())
                .padding(horizontal = SuiSpace.page + 4.dp).padding(bottom = SuiSpace.section),
            verticalArrangement = Arrangement.spacedBy(SuiSpace.section),
        ) {
            SheetHeader(if (foundName.isNotBlank()) foundName else "Connect a NAS", foundHost.ifBlank { null }, onBack = onClose)
            Column(verticalArrangement = Arrangement.spacedBy(SuiSpace.inner)) {
                if (foundHost.isBlank()) {
                    Field(name, { name = it }, "Name")
                    Field(host, {
                        host = it
                        edited()
                    }, "Address, e.g. 192.168.1.20")
                }
                Field(user, {
                    user = it
                    edited()
                }, "Username")
                Field(password, {
                    password = it
                    edited()
                }, "Password", secret = true)
                Text("Blank username signs in as guest.", style = SuiType.bodySm, color = c.textSoft)
            }

            // Why sign-in failed, in plain words.
            nas.state.error?.let { msg ->
                Row(
                    Modifier.fillMaxWidth().clip(SuiShape.row).background(c.errorLighter).padding(SuiSpace.inner),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.Close, null, tint = c.errorDark, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(msg, style = SuiType.labelSm, color = c.errorDark)
                }
            }

            if (signedIn) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Check, null, tint = c.successDark, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Signed in", style = SuiType.labelSm, color = c.successDark)
                }
                if (shares.isNullOrEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(SuiSpace.inner)) {
                        Text("Type the share name.", style = SuiType.bodySm, color = c.textSoft)
                        Field(manualShare, { manualShare = it }, "Share name, e.g. Photos")
                    }
                } else {
                    Column {
                        SectionLabel("Pick shares")
                        shares.forEachIndexed { i, sh ->
                            if (i > 0) ListDivider(inset = 40.dp + SuiSpace.inner)
                            val on = sh in picked
                            PlainRow(
                                sh,
                                null,
                                leading = { IconTile(Icons.Outlined.Folder) },
                                onClick = { picked = if (on) picked - sh else picked + sh },
                                trailing = { RoundTick(on) },
                            )
                        }
                    }
                }
            }
            error?.let { Text(it, style = SuiType.bodySm, color = c.errorDark) }

            if (!signedIn) {
                PillButton(
                    if (nas.state.signingIn) "Signing in" else "Sign in",
                    { nas.onIntent(NasIntent.SignIn(host.trim(), user.trim(), password)) },
                    Modifier.fillMaxWidth(),
                    primary = true,
                    enabled = host.isNotBlank() && !nas.state.signingIn,
                )
                if (nas.state.signingIn) LinearProgressIndicator(Modifier.fillMaxWidth().height(3.dp), color = c.brand, trackColor = c.tile)
            } else {
                val n = if (picked.isNotEmpty()) {
                    picked.size
                } else if (manualShare.isNotBlank()) {
                    1
                } else {
                    0
                }
                PillButton(if (n > 1) "Connect $n shares" else "Connect", ::save, Modifier.fillMaxWidth(), primary = true, enabled = n > 0)
            }
        }
    }
}

@Composable
private fun Field(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    secret: Boolean = false,
    modifier: Modifier = Modifier.fillMaxWidth(),
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        label = { Text(label) },
        shape = SuiShape.control,
        modifier = modifier,
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
    )
}

@Composable
private fun PhoneFolderPicker(chat: ChatUi, onAdded: () -> Unit) {
    val c = LocalSui.current
    var custom by remember { mutableStateOf("") }
    val folders = remember { chat.phoneFolders() }
    Column(verticalArrangement = Arrangement.spacedBy(SuiSpace.inner)) {
        PlainRow(
            "Whole phone",
            "All folders. App data stays blocked.",
            leading = { IconTile(Icons.Outlined.PhoneAndroid) },
            onClick = {
                chat.onIntent(ChatIntent.AddPlace(PlaceConfig(name = "Phone", type = "local", localPath = "")))
                onAdded()
            },
            trailing = { Icon(Icons.Outlined.Add, null, tint = c.textSoft) },
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Field(custom, { custom = it }, "Nested folder, e.g. DCIM/Camera", modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            PillButton("Add", {
                val path = custom.trim().trim('/')
                chat.onIntent(ChatIntent.AddPlace(PlaceConfig(name = path.substringAfterLast('/'), type = "local", localPath = path)))
                onAdded()
            }, small = true, enabled = custom.isNotBlank())
        }
        folders.forEach { folder ->
            PlainRow(
                folder,
                null,
                leading = { IconTile(Icons.Outlined.Folder) },
                onClick = {
                    chat.onIntent(ChatIntent.AddPlace(PlaceConfig(name = folder, type = "local", localPath = folder)))
                    onAdded()
                },
                trailing = { Icon(Icons.Outlined.Add, null, tint = c.textSoft) },
            )
        }
    }
}

// ---- settings -------------------------------------------------------------------------

@Composable
private fun SettingsScreen(chat: ChatUi, s: ChatState, nas: NasUi, ai: AiUi, account: AccountUi, settings: SettingsUi) {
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
private fun <T> Segmented(options: List<T>, selected: T, label: @Composable (T) -> String, onPick: (T) -> Unit) {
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

/** Most models a sheet lists at once; longer lists get a search box. */
private const val MODEL_LIST_MAX = 12

/** A dropdown of the bring-your-own-key AI providers. Ones with a saved key say so. */
@Composable
private fun ProviderPicker(selected: Provider, hasKey: (Provider) -> Boolean, onPick: (Provider) -> Unit) {
    val c = LocalSui.current
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.fillMaxWidth().heightIn(min = SuiSpace.row).clip(SuiShape.control)
                .border(1.dp, c.stroke, SuiShape.control).clickable { open = true }
                .padding(horizontal = SuiSpace.inner, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Provider", style = SuiType.bodySm, color = c.textSoft)
                Text(selected.label, style = SuiType.label, color = c.text)
            }
            Icon(Icons.Outlined.ExpandMore, "Choose provider", tint = c.textSub)
        }
        DropdownMenu(open, { open = false }, containerColor = c.card) {
            Provider.ownKeyProviders.forEach { p ->
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(p.label, style = SuiType.label, color = c.text)
                            val note = when {
                                hasKey(p) -> "Key saved"
                                p == Provider.Custom -> "Any OpenAI-compatible server"
                                else -> p.keySite.substringBefore('/')
                            }
                            Text(note, style = SuiType.bodySm, color = c.textSoft)
                        }
                    },
                    trailingIcon = { RoundTick(p == selected) },
                    onClick = {
                        open = false
                        if (p != selected) onPick(p)
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun KeySheet(ai: AiUi, account: AccountUi, onClose: () -> Unit) {
    val s = ai.state
    val c = LocalSui.current
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var provider by remember(s.active.provider) { mutableStateOf(s.active.provider) }
    var key by remember { mutableStateOf("") }
    var model by remember(provider) { mutableStateOf(s.modelFor(provider)) }
    var showOther by remember(provider) { mutableStateOf(false) }
    var baseUrl by remember { mutableStateOf(s.customBaseUrl) }
    var search by remember(provider) { mutableStateOf("") }
    val hasKey = s.hasKey(provider)
    val fetched = s.modelsFor(provider)
    // Keep a typed model in the list so it shows as picked.
    val all = if (model.isBlank() || fetched.any { it.id == model }) fetched else fetched + s.modelInfo(provider, model)
    // Long lists (OpenRouter has hundreds) get a search box; show the picked one plus the first matches.
    val models = if (all.size <= MODEL_LIST_MAX) {
        all
    } else {
        val q = search.trim()
        val hits = all.filter { q.isEmpty() || it.name.contains(q, true) || it.id.contains(q, true) }.take(MODEL_LIST_MAX)
        (all.filter { it.id == model && it !in hits } + hits)
    }
    // A fresh list that doesn't have the built-in pick: follow the model the app switched to.
    LaunchedEffect(s.modelLists[provider]) {
        val live = s.modelLists[provider] ?: return@LaunchedEffect
        if (live.none { it.id == model } && (model.isBlank() || provider.defaults.any { it.id == model })) {
            model = s.modelFor(provider)
        }
    }

    // Ask the provider for its models: on open, and once a new key looks complete.
    LaunchedEffect(provider) { if (hasKey) ai.onIntent(AiIntent.RefreshModels(provider)) }
    LaunchedEffect(provider, key, baseUrl) {
        // Other servers may take short keys; the rest are long, so wait until it looks pasted in full.
        val ready = if (provider == Provider.Custom) key.isNotBlank() && baseUrl.isNotBlank() else key.trim().length >= 20
        if (ready) {
            kotlinx.coroutines.delay(700)
            if (provider == Provider.Custom) ai.onIntent(AiIntent.SetCustomBaseUrl(baseUrl))
            ai.onIntent(AiIntent.RefreshModels(provider, key.trim()))
        }
    }

    // Swiping the sheet away still keeps a key that was typed in.
    val dismiss = {
        if (provider.ownKey) ai.onIntent(AiIntent.KeepKey(provider, key))
        if (provider == Provider.Custom && baseUrl.isNotBlank()) ai.onIntent(AiIntent.SetCustomBaseUrl(baseUrl))
        onClose()
    }
    ModalBottomSheet(onDismissRequest = dismiss, sheetState = sheet, containerColor = c.card, shape = SheetShape) {
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().imePadding().verticalScroll(rememberScrollState())
                .padding(horizontal = SuiSpace.page + 4.dp).padding(bottom = SuiSpace.section),
            verticalArrangement = Arrangement.spacedBy(SuiSpace.section),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("AI", style = SuiType.title, color = c.text)
                Text("Pick how File Agent thinks.", style = SuiType.bodySm, color = c.textSoft)
            }
            // Three ways to get AI: ours (paid), your own key, or on the phone.
            Column {
                AiChoice(Icons.Outlined.AutoAwesome, "File Agent AI", "No setup. Monthly plan or top-ups.", provider == Provider.Hosted) {
                    provider = Provider.Hosted
                    account.onIntent(AccountIntent.Refresh(create = true))
                }
                ListDivider(inset = 40.dp + SuiSpace.inner)
                AiChoice(
                    Icons.Outlined.Key,
                    "Your own key",
                    "Claude, OpenAI, Gemini and more. You pay them.",
                    provider.ownKey,
                ) {
                    if (!provider.ownKey) {
                        provider = s.ownKeyProvider
                        key = ""
                    }
                }
                ListDivider(inset = 40.dp + SuiSpace.inner)
                AiChoice(Icons.Outlined.PhoneAndroid, "On phone", "Free and private. Big download.", provider == Provider.Local) {
                    provider = Provider.Local
                }
            }
            if (provider == Provider.Hosted) {
                HostedPanel(account)
                PillButton(
                    "Use File Agent AI",
                    {
                        ai.onIntent(AiIntent.SetModel(provider, model))
                        ai.onIntent(AiIntent.SaveKey(provider))
                        onClose()
                    },
                    Modifier.fillMaxWidth(),
                    primary = true,
                    enabled = account.state.hosted.signedUp,
                )
            } else if (provider == Provider.Local) {
                LocalAiPanel(ai)
                PillButton(
                    stringResource(R.string.use_on_phone_ai),
                    {
                        ai.onIntent(AiIntent.SetModel(provider, model))
                        ai.onIntent(AiIntent.SaveKey(provider))
                        onClose()
                    },
                    Modifier.fillMaxWidth(),
                    primary = true,
                    enabled = s.localModel.status == ModelStatus.Ready,
                )
            } else {
                ProviderPicker(provider, hasKey = { s.hasKey(it) }) {
                    ai.onIntent(AiIntent.KeepKey(provider, key)) // switching provider keeps what was typed
                    provider = it
                    key = ""
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (provider == Provider.Custom) {
                        Field(baseUrl, { baseUrl = it }, "Server address, e.g. https://api.together.xyz/v1")
                    }
                    val ending = s.keyEnding(provider)
                    val keyLabel = if (hasKey) {
                        "Key saved${if (ending.isNotEmpty()) " (…$ending)" else ""}. Paste to replace."
                    } else {
                        "${provider.label} API key"
                    }
                    Field(key, { key = it }, keyLabel, secret = true)
                    Text(
                        if (provider == Provider.Custom) {
                            "Any server that works like OpenAI's API and supports tools."
                        } else {
                            "Get a key at ${provider.keySite}"
                        },
                        style = SuiType.bodySm,
                        color = c.textSoft,
                    )
                    if (s.modelsFailed && !s.modelsLoading && (key.isNotBlank() || hasKey)) {
                        val what = if (provider == Provider.Custom) "key and address" else "key"
                        Text("Couldn't load the models. Check the $what.", style = SuiType.bodySm, color = c.errorDark)
                    }
                }
                Column {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(start = 4.dp, bottom = SuiSpace.inner),
                    ) {
                        Text("Model", style = SuiType.sub, color = c.textSoft)
                        if (s.modelsLoading && models.isEmpty()) {
                            Spacer(Modifier.width(8.dp))
                            Text("Loading…", style = SuiType.bodySm, color = c.textSoft)
                        }
                        if (s.modelsLoading) {
                            Spacer(Modifier.width(8.dp))
                            CircularProgressIndicator(Modifier.size(14.dp), color = c.textSoft, strokeWidth = 2.dp)
                        }
                    }
                    if (!hasKey && key.isBlank()) {
                        Text(
                            "Add your key and its models load here.",
                            style = SuiType.bodySm,
                            color = c.textSoft,
                            modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
                        )
                    }
                    if (all.size > MODEL_LIST_MAX) {
                        Field(search, { search = it }, "Search ${all.size} models")
                        Spacer(Modifier.height(8.dp))
                    }
                    models.forEachIndexed { i, m ->
                        if (i > 0) ListDivider(inset = 40.dp + SuiSpace.inner)
                        PlainRow(
                            m.name,
                            when (m.vision) {
                                true -> "Sees pictures"
                                false -> "Text only"
                                null -> null
                            },
                            leading = { IconTile(if (m.vision == true) Icons.Outlined.Image else Icons.Outlined.ChatBubbleOutline) },
                            onClick = { model = m.id },
                            trailing = { RoundTick(m.id == model) },
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    if (showOther) {
                        Field(
                            if (models.any {
                                    it.id == model && it in fetched
                                }
                            ) {
                                ""
                            } else {
                                model
                            },
                            { if (it.isNotBlank()) model = it.trim() },
                            "Model id",
                        )
                    } else {
                        Text(
                            "Other model",
                            style = SuiType.labelSm,
                            color = c.textSub,
                            modifier = Modifier.clip(SuiShape.pill).clickable {
                                showOther = true
                            }.padding(horizontal = 4.dp, vertical = 8.dp),
                        )
                    }
                }
                PillButton(
                    if (key.isBlank() && hasKey) "Use ${provider.label}" else "Save",
                    {
                        ai.onIntent(AiIntent.SetModel(provider, model))
                        ai.onIntent(AiIntent.SaveKey(provider, key))
                        onClose()
                    },
                    Modifier.fillMaxWidth(),
                    primary = true,
                    enabled = (key.isNotBlank() || hasKey) && model.isNotBlank() && (provider != Provider.Custom || baseUrl.isNotBlank()),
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

// ---- first run: a short guide for anyone new ------------------------------------------------

/** Five small steps in the bold design: hello, file access, folders, look and feel, and the AI. */
@Composable
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
private fun Welcome(
    chat: ChatUi,
    s: ChatState,
    ai: AiUi,
    account: AccountUi,
    settings: SettingsUi,
    hasAccess: Boolean,
    onGrantAccess: () -> Unit,
) {
    val c = LocalSui.current
    var step by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(0) }
    var showKey by remember { mutableStateOf(false) }
    BackHandler(step > 0) { step-- }
    val back: () -> Unit = { step-- }

    when (step) {
        0 -> BoldStep(
            "Your files,",
            "finally tidy.",
            "File Agent sorts your phone and NAS with AI. You say yes to every change.",
            button = "Get started",
            onButton = { step++ },
            step = 1,
            note = "Takes about a minute.",
        ) {
            Image(
                painterResource(R.drawable.ic_logo),
                contentDescription = "File Agent logo",
                modifier = Modifier.size(52.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFF161616)),
            )
            androidx.compose.foundation.layout.FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf("Sort in one tap", "Ask in plain words", "Undo anything", "Works with your NAS").forEach {
                    Text(
                        it,
                        style = SuiType.sub,
                        color = c.textSub,
                        modifier = Modifier.clip(SuiShape.pill).background(c.card)
                            .border(1.dp, c.stroke, SuiShape.pill).padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
            }
        }
        1 -> BoldAccess(granted = hasAccess, onGrant = { if (hasAccess) step++ else onGrantAccess() }, onBack = back, step = 2)
        2 -> {
            val folders = remember(hasAccess) { chat.phoneFolders() }
            val picked = s.places.count { it.type == "local" }
            BoldStep(
                "Where should",
                "I look?",
                "I only open the folders you tick.",
                button = when (picked) {
                    0 -> "Pick a folder"
                    1 -> "Use 1 folder"
                    else -> "Use $picked folders"
                },
                onButton = { step++ },
                enabled = picked > 0,
                step = 3,
                onBack = back,
            ) {
                Column(Modifier.fillMaxWidth().clip(SuiShape.card).background(c.card)) {
                    if (folders.isEmpty()) {
                        Text(
                            "No folders found yet.",
                            style = SuiType.bodySm,
                            color = c.textSoft,
                            modifier = Modifier.padding(SuiSpace.pad),
                        )
                    }
                    folders.forEachIndexed { i, folder ->
                        if (i > 0) ListDivider(inset = 40.dp + SuiSpace.inner)
                        val on = s.places.any { it.type == "local" && it.localPath == folder }
                        PlainRow(
                            folder,
                            null,
                            leading = { IconTile(Icons.Outlined.Folder) },
                            onClick = { chat.onIntent(ChatIntent.TogglePhoneFolder(folder)) },
                            trailing = { RoundTick(on) },
                        )
                    }
                }
                Text("Have a NAS? Add it later from any chat.", style = SuiType.bodySm, color = c.textSoft)
            }
        }
        3 -> BoldStep(
            "Make it",
            "yours.",
            "Change these any time in Settings.",
            button = "Next",
            onButton = { step++ },
            step = 4,
            onBack = back,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.theme), style = SuiType.label, color = c.text)
                Segmented(ThemeMode.entries, settings.state.theme, {
                    stringResource(it.label)
                }) { settings.onIntent(SettingsIntent.SetTheme(it)) }
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.text_size), style = SuiType.label, color = c.text)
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
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.ai_replies), style = SuiType.label, color = c.text)
                Segmented(ReplyStyle.entries, settings.state.replyStyle, {
                    stringResource(it.label)
                }) { settings.onIntent(SettingsIntent.SetReplyStyle(it)) }
            }
        }
        else -> {
            val hosted = s.provider == Provider.Hosted
            val own = s.provider.ownKey
            BoldStep(
                "Pick your",
                "AI.",
                "Quick tidy works without it. To chat, pick one.",
                button = "Start tidying",
                onButton = { settings.onIntent(SettingsIntent.FinishOnboarding) },
                step = 5,
                onBack = back,
                alt = if (s.hasApiKey) null else "Skip for now" to { settings.onIntent(SettingsIntent.FinishOnboarding) },
            ) {
                AiChoice("File Agent AI", "25 free messages, no sign-in needed", hosted) { ai.onIntent(AiIntent.SaveKey(Provider.Hosted)) }
                AiChoice(
                    "Your own key",
                    if (own &&
                        s.hasApiKey
                    ) {
                        "${s.provider.label} key saved"
                    } else {
                        "Claude, OpenAI, Gemini and more"
                    },
                    own,
                ) { showKey = true }
                AiChoice("On this phone", "Free and private, slower", s.provider == Provider.Local) { showKey = true }
            }
        }
    }
    if (showKey) KeySheet(ai, account) { showKey = false }
}

/** A big tappable AI option with a round tick. */
@Composable
private fun AiChoice(title: String, sub: String, on: Boolean, onClick: () -> Unit) {
    val c = LocalSui.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(if (on) c.brandLighter else Color.Transparent)
            .border(if (on) 2.dp else 1.dp, if (on) c.primary else c.stroke, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = SuiType.label, color = c.text)
            Text(sub, style = SuiType.bodySm, color = c.textSub)
        }
        RoundTick(on)
    }
}

@Composable
internal fun WelcomeTitle(title: String, sub: String) {
    val c = LocalSui.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = SuiType.display, color = c.text)
        Text(sub, style = SuiType.body, color = c.textSub)
    }
}

/** A newer build is ready: what changed, and one button to get it. */
@Composable
private fun UpdateCard(settings: SettingsUi) {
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

/** The on-phone AI: what it is, the one-time download, and its state. */
@Composable
private fun LocalAiPanel(ai: AiUi) {
    val s = ai.state
    val c = LocalSui.current
    val m = s.localModel
    Column(verticalArrangement = Arrangement.spacedBy(SuiSpace.inner)) {
        Column {
            GateLine(Icons.Outlined.Lock, stringResource(R.string.local_private))
            GateLine(Icons.Outlined.Check, stringResource(R.string.local_free))
            GateLine(Icons.Outlined.Bolt, stringResource(R.string.local_simple))
        }
        if (s.ramGb in 1..5) {
            Text(
                stringResource(R.string.model_low_memory, s.ramGb),
                style = SuiType.bodySm,
                color = c.errorDark,
                modifier = Modifier.fillMaxWidth().clip(SuiShape.row).background(c.errorLighter).padding(SuiSpace.inner),
            )
        }
        when (m.status) {
            ModelStatus.Ready -> Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Check, null, tint = c.successDark, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    stringResource(R.string.model_downloaded),
                    style = SuiType.label,
                    color = c.successDark,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    stringResource(R.string.model_delete),
                    style = SuiType.labelSm,
                    color = c.errorDark,
                    modifier = Modifier.clip(SuiShape.pill).clickable {
                        ai.onIntent(AiIntent.RemoveLocalModel)
                    }.padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
            ModelStatus.Downloading -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        m.note ?: stringResource(R.string.model_downloading, m.percent),
                        style = SuiType.label,
                        color = c.text,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        stringResource(R.string.model_cancel),
                        style = SuiType.labelSm,
                        color = c.textSub,
                        modifier = Modifier.clip(SuiShape.pill).clickable {
                            ai.onIntent(AiIntent.RemoveLocalModel)
                        }.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
                LinearProgressIndicator(
                    progress = m.percent / 100f,
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(SuiShape.pill),
                    color = c.brand,
                    trackColor = c.tile,
                )
                Text(stringResource(R.string.model_keeps_going), style = SuiType.bodySm, color = c.textSoft)
            }
            else -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                (s.localProblem ?: m.note)?.let { Text(it, style = SuiType.bodySm, color = c.errorDark) }
                PillButton(
                    stringResource(if (m.status == ModelStatus.Failed) R.string.model_try_again else R.string.model_download),
                    { ai.onIntent(AiIntent.DownloadLocalModel) },
                    Modifier.fillMaxWidth(),
                    icon = Icons.Outlined.Download,
                )
                Text(stringResource(R.string.model_one_time), style = SuiType.bodySm, color = c.textSoft)
            }
        }
    }
}

/** One way to get AI, as a tickable row. */
@Composable
private fun AiChoice(icon: ImageVector, title: String, meta: String, on: Boolean, onClick: () -> Unit) {
    val c = LocalSui.current
    PlainRow(
        title,
        meta,
        leading = { IconTile(icon, if (on) c.brand else null, if (on) c.brandLighter else null) },
        onClick = onClick,
        trailing = { RoundTick(on) },
    )
}

/** File Agent AI: messages left, the plan and top-up, and the account backup. */
@Composable
private fun HostedPanel(account: AccountUi) {
    val c = LocalSui.current
    val h = account.state.hosted
    val ctx = LocalContext.current
    var restore by remember { mutableStateOf(false) }
    var restoreKey by remember { mutableStateOf("") }
    var problem by remember { mutableStateOf<String?>(null) }
    // Coming back from the payment page: load the new balance.
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e ==
                androidx.lifecycle.Lifecycle.Event.ON_RESUME
            ) {
                account.onIntent(AccountIntent.Refresh())
            }
        }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }
    LaunchedEffect(Unit) {
        account.onIntent(AccountIntent.Refresh(create = true))
        account.onIntent(AccountIntent.SyncStore)
    }

    Column(verticalArrangement = Arrangement.spacedBy(SuiSpace.inner)) {
        when {
            h.loading && !h.signedUp -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(16.dp), color = c.brand, strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text("Setting up", style = SuiType.label, color = c.textSub)
            }
            h.error != null && !h.signedUp -> Text(h.error, style = SuiType.bodySm, color = c.errorDark)
            else -> Column(
                Modifier.fillMaxWidth().clip(SuiShape.card).background(c.tile).padding(SuiSpace.pad),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                BoldHeadline(if (h.left == 1) "1 message" else "${h.left} messages", "left.", size = 34)
                if (h.plan == "plus") {
                    val until = java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(java.util.Date(h.planUntil * 1000))
                    Text("Plus · renews $until", style = SuiType.labelSm, color = c.successDark)
                }
                h.error?.let { Text(it, style = SuiType.bodySm, color = c.errorDark) }
            }
        }
        if (h.signedUp) {
            val prices = account.state.prices
            val activity = ctx.findActivity()
            // Not signed in: the buttons open sign-in first (buying needs an account).
            // Always tappable: a tap opens sign-in, the payment, or says why it can't (never nothing).
            val canPlus = activity != null
            val canTop = activity != null
            if (h.plan != "plus") {
                OrangePanel {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            "Plus",
                            style = TextStyle(fontSize = 26.sp, fontWeight = FontWeight.ExtraBold),
                            color = Ink,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            prices[dev.fileagent.app.Product.Plus]?.let {
                                "$it /month"
                            } ?: "",
                            style = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.ExtraBold),
                            color = Ink,
                        )
                    }
                    listOf("${h.planMessages} messages every month", "Cloud backup of your chats", "Cancel any time").forEach {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.Check, null, tint = Ink, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(10.dp))
                            Text(it, style = SuiType.label, color = Ink)
                        }
                    }
                    InkButton("Get Plus", { account.onIntent(AccountIntent.Buy(dev.fileagent.app.Product.Plus)) }, enabled = canPlus)
                }
            }
            PillButton(
                prices[dev.fileagent.app.Product.TopUp]?.let { "Top up · $it for ${h.packMessages}" } ?: "Top up ${h.packMessages}",
                { account.onIntent(AccountIntent.Buy(dev.fileagent.app.Product.TopUp)) },
                Modifier.fillMaxWidth(),
                enabled = canTop,
            )
            Text("Top-ups never expire. One message can take a few AI steps; it counts as one.", style = SuiType.bodySm, color = c.textSoft)
            account.state.payNote?.let { Text(it, style = SuiType.bodySm, color = c.textSub) }

            // Backup, so a reinstall or a new phone keeps what was paid for.
            Row(horizontalArrangement = Arrangement.spacedBy(SuiSpace.inner)) {
                PillButton("Copy account key", {
                    account.onIntent(AccountIntent.CopyAccountKey)
                }, small = true)
                PillButton("Restore", { restore = !restore }, small = true)
            }
            Text("Save your account key. You need it to keep your plan after a reinstall.", style = SuiType.bodySm, color = c.textSoft)
            if (restore) {
                Field(restoreKey, {
                    restoreKey = it
                    problem = null
                }, "Paste account key", secret = true)
                problem?.let { Text(it, style = SuiType.bodySm, color = c.errorDark) }
                PillButton(
                    "Restore account",
                    {
                        problem = AccountViewModel.keyProblem(restoreKey)
                        if (problem == null) account.onIntent(AccountIntent.RestoreKey(restoreKey))
                        if (problem == null) restore = false
                    },
                    Modifier.fillMaxWidth(),
                    enabled = restoreKey.isNotBlank(),
                )
            }
        }
    }
}
