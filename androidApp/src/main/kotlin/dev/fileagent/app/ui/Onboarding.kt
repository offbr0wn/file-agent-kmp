package dev.fileagent.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.fileagent.app.Provider
import dev.fileagent.app.R
import dev.fileagent.app.ReplyStyle
import dev.fileagent.app.ThemeMode
import dev.fileagent.app.ai.AiIntent
import dev.fileagent.app.chat.ChatIntent
import dev.fileagent.app.chat.ChatState
import dev.fileagent.app.settings.SettingsIntent

// ---- first run ----------------------------------------------------------------------

@Composable
internal fun Gate(onGrant: () -> Unit) = BoldAccess(granted = false, onGrant = onGrant)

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
internal fun GateLine(icon: ImageVector, text: String) {
    val c = LocalSui.current
    Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconTile(icon)
        Spacer(Modifier.width(SuiSpace.inner))
        Text(text, style = SuiType.label, color = c.text)
    }
}

// ---- first run: a short guide for anyone new ------------------------------------------------

/** Five small steps in the bold design: hello, file access, folders, look and feel, and the AI. */
@Composable
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
internal fun Welcome(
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
internal fun AiChoice(title: String, sub: String, on: Boolean, onClick: () -> Unit) {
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
