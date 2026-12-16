package dev.fileagent.app.ui

import androidx.compose.animation.core.tween

import androidx.compose.animation.togetherWith

import androidx.compose.animation.fadeOut

import androidx.compose.animation.fadeIn

import androidx.compose.animation.slideOutVertically

import androidx.compose.animation.slideInVertically

import androidx.compose.animation.AnimatedContent

import dev.fileagent.app.PlaceType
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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.outlined.PhoneAndroid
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
import androidx.compose.ui.semantics.semantics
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
                        ).size(
                            SuiSpace.tap,
                        ).clip(CircleShape).clickable(onClickLabel = stringResource(R.string.settings_back), onClick = onBack),
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Outlined.ArrowBack, stringResource(R.string.settings_back), tint = c.text) }
                }
                Spacer(Modifier.weight(1f))
                if (step != null) Text(stringResource(R.string.welcome_of, step, total), style = SuiType.sub, color = c.textSoft)
            }
            Text(
                androidx.compose.ui.text.buildAnnotatedString {
                    append(title)
                    append("\n")
                    pushStyle(androidx.compose.ui.text.SpanStyle(color = c.primary))
                    append(accent)
                    pop()
                },
                style = TextStyle(fontFamily = SuiType.family, fontSize = 42.sp, lineHeight = 46.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-1.4).sp),
                color = c.text,
            )
            Text(sub, style = TextStyle(fontFamily = SuiType.family, fontSize = 17.sp, lineHeight = 26.sp), color = c.textSub)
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
                // A new label (Allow file access to Next) rolls up into place.
                AnimatedContent(
                    button,
                    transitionSpec = {
                        (slideInVertically(tween(SuiMotion.MOVE, easing = SuiMotion.Ease)) { it } + fadeIn(tween(SuiMotion.FADE))) togetherWith
                            (slideOutVertically(tween(SuiMotion.MOVE, easing = SuiMotion.Ease)) { -it } + fadeOut(tween(SuiMotion.FADE)))
                    },
                    label = "stepButton",
                ) { label ->
                    Text(label, style = SuiType.label.copy(fontSize = 17.sp, fontWeight = FontWeight.SemiBold), color = Color.White)
                }
                Spacer(Modifier.width(10.dp))
                Icon(Icons.Outlined.ArrowForward, null, tint = Color.White, modifier = Modifier.size(20.dp))
            }
            if (alt !=
                null
            ) {
                Box(
                    Modifier.fillMaxWidth().height(SuiSpace.tap).clip(SuiShape.pill).clickable(onClick = alt.second),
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
        stringResource(
            R.string.welcome_messy_phone,
        ),
        stringResource(R.string.welcome_sorted), stringResource(R.string.welcome_one_tap_to_let_file),
        button = if (granted) {
            stringResource(
                R.string.welcome_next,
            )
        } else {
            stringResource(R.string.welcome_allow_file_access)
        },
        onButton = onGrant, step = step, onBack = onBack,
        note = stringResource(R.string.welcome_your_files_never_leave_your),
        panel = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                listOf(
                    stringResource(R.string.welcome_allow_access),
                    stringResource(R.string.welcome_ask_me_to_tidy),
                    stringResource(R.string.welcome_approve_the_plan),
                ).forEachIndexed {
                        i,
                        label,
                    ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        // Steps still to come get an ink ring rather than a tinted fill, so their
                        // numbers sit on the panel colour itself (4.6:1 instead of 3.6:1).
                        if (i == 0) {
                            // Turns into a tick that draws itself in once access is granted.
                            AccessStepMark(granted, ink, c.primary, "1")
                        } else {
                            Box(
                                Modifier.size(28.dp).clip(CircleShape).border(1.5.dp, ink, CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("${i + 1}", style = SuiType.sub.copy(fontWeight = FontWeight.Bold), color = ink)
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
    // The AI sheet, opened on the option that was tapped. Saveable so turning the phone keeps it open.
    var keyStart by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<Provider?>(null) }
    BackHandler(step > 0) { step-- }
    // File access was taken away in Settings part way through: go back to the access step.
    androidx.compose.runtime.LaunchedEffect(hasAccess) { if (!hasAccess && step > 1) step = 1 }
    val back: () -> Unit = { step-- }

    val welcomeLogo = stringResource(R.string.welcome_file_agent_logo)
    when (step) {
        0 -> BoldStep(
            stringResource(R.string.welcome_your_files),
            stringResource(R.string.welcome_finally_tidy),
            stringResource(R.string.welcome_file_agent_sorts_your_phone),
            button = stringResource(R.string.welcome_get_started),
            onButton = { step++ },
            step = 1,
            note = stringResource(R.string.welcome_takes_about_a_minute),
        ) {
            WelcomeFolder(Modifier.semantics { contentDescription = welcomeLogo })
            androidx.compose.foundation.layout.FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                    stringResource(R.string.welcome_sort_in_one_tap),
                    stringResource(R.string.welcome_ask_in_plain_words),
                    stringResource(R.string.welcome_undo_anything),
                    stringResource(R.string.welcome_works_with_your_nas),
                ).forEach {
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
            val picked = s.places.count { it.type == PlaceType.Local }
            BoldStep(
                stringResource(R.string.welcome_where_should),
                stringResource(R.string.welcome_i_look),
                stringResource(R.string.welcome_i_only_open_the_folders),
                button = when (picked) {
                    0 -> stringResource(R.string.chat_pick_a_folder)
                    1 -> stringResource(R.string.welcome_use_1_folder)
                    else -> stringResource(R.string.welcome_use_folders, picked)
                },
                onButton = { step++ },
                enabled = picked > 0,
                step = 3,
                onBack = back,
            ) {
                Column(Modifier.fillMaxWidth().clip(SuiShape.card).background(c.card)) {
                    if (folders.isEmpty()) {
                        Text(
                            stringResource(R.string.welcome_no_folders_found_yet),
                            style = SuiType.bodySm,
                            color = c.textSoft,
                            modifier = Modifier.padding(SuiSpace.pad),
                        )
                    }
                    folders.forEachIndexed { i, folder ->
                        if (i > 0) ListDivider(inset = 40.dp + SuiSpace.inner)
                        val on = s.places.any { it.type == PlaceType.Local && it.localPath == folder }
                        PlainRow(
                            folder,
                            null,
                            leading = { IconTile(Icons.Outlined.Folder) },
                            onClick = { chat.onIntent(ChatIntent.TogglePhoneFolder(folder)) },
                            trailing = { RoundTick(on) },
                        )
                    }
                }
                Text(stringResource(R.string.welcome_have_a_nas_add_it), style = SuiType.bodySm, color = c.textSoft)
            }
        }
        3 -> BoldStep(
            stringResource(R.string.welcome_make_it),
            stringResource(R.string.welcome_yours),
            stringResource(R.string.welcome_change_these_any_time_in),
            button = stringResource(R.string.welcome_next),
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
                        stringResource(R.string.text_size_a)
                    } else if (it < 1.2f) {
                        stringResource(R.string.text_size_a_plus)
                    } else {
                        stringResource(R.string.text_size_a_plus_plus)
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
            // Own keys are for developers: tucked behind a small link unless one is already in use.
            var showKey by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(own) }
            BoldStep(
                stringResource(R.string.welcome_your_ai_is),
                stringResource(R.string.welcome_ready),
                stringResource(R.string.welcome_change_any_time),
                button = stringResource(R.string.welcome_start_tidying),
                onButton = { settings.onIntent(SettingsIntent.FinishOnboarding) },
                step = 5,
                onBack = back,
                note = stringResource(R.string.welcome_no_account_needed),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    AiChoice(
                        stringResource(R.string.welcome_file_agent_ai),
                        stringResource(R.string.welcome_runs_online),
                        hosted,
                        icon = Icons.Outlined.AutoAwesome,
                        badge = stringResource(R.string.welcome_recommended),
                        points = listOf(
                            true to stringResource(R.string.welcome_online_quick),
                            true to stringResource(R.string.welcome_online_no_setup),
                            false to stringResource(R.string.welcome_online_sees),
                            false to stringResource(R.string.welcome_online_free),
                        ),
                    ) {
                        ai.onIntent(AiIntent.SaveKey(Provider.Hosted))
                    }
                    AiChoice(
                        stringResource(R.string.welcome_on_this_phone),
                        stringResource(R.string.welcome_runs_on_phone),
                        s.provider == Provider.Local,
                        icon = Icons.Outlined.PhoneAndroid,
                        points = listOf(
                            true to stringResource(R.string.welcome_phone_private),
                            false to stringResource(R.string.welcome_phone_slower),
                            false to stringResource(R.string.welcome_phone_download),
                        ),
                    ) { keyStart = Provider.Local }
                    if (showKey) {
                        AiChoice(
                            stringResource(R.string.welcome_my_own_api_key),
                            if (own && s.hasApiKey) {
                                stringResource(R.string.welcome_key_saved, s.provider.label)
                            } else {
                                stringResource(R.string.welcome_developer_key_note)
                            },
                            own,
                            icon = Icons.Outlined.Key,
                            badge = stringResource(R.string.welcome_advanced),
                        ) { keyStart = if (own) s.provider else ai.state.ownKeyProvider }
                    } else {
                        Row(
                            Modifier.heightIn(min = SuiSpace.tap).clip(SuiShape.pill)
                                .clickable { showKey = true }.padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Outlined.Key, null, tint = c.textSub, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                stringResource(R.string.welcome_i_have_my_own_api_key),
                                style = SuiType.label.copy(textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline),
                                color = c.textSub,
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.welcome_for_developers), style = SuiType.label, color = c.textSub)
                        }
                    }
                }
            }
        }
    }
    keyStart?.let { start -> KeySheet(ai, account, start) { keyStart = null } }
}

/** A big tappable AI option with a round tick, an optional icon tile and a small badge by the title. */
@Composable
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
internal fun AiChoice(
    title: String,
    sub: String,
    on: Boolean,
    icon: ImageVector? = null,
    badge: String? = null,
    points: List<Pair<Boolean, String>> = emptyList(),
    onClick: () -> Unit,
) {
    val c = LocalSui.current
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(if (on) c.brandLighter else Color.Transparent)
            .border(if (on) 2.dp else 1.dp, if (on) c.primary else c.stroke, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        AiChoiceHead(title, sub, on, icon, badge)
        if (points.isNotEmpty()) {
            // Ticks for what's good, grey notes for the trade-offs, lined up under the title.
            Column(
                Modifier.padding(start = if (icon != null) 58.dp else 0.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                points.forEach { (good, text) ->
                    Row {
                        Icon(
                            if (good) Icons.Rounded.Check else Icons.Outlined.Info,
                            contentDescription = null,
                            tint = if (good) c.primary else c.textSoft,
                            modifier = Modifier.padding(top = 2.dp).size(16.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(text, style = SuiType.bodySm, color = if (good) c.text else c.textSub)
                    }
                }
            }
        }
    }
}

@Composable
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
private fun AiChoiceHead(title: String, sub: String, on: Boolean, icon: ImageVector?, badge: String?) {
    val c = LocalSui.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) {
            IconTile(icon, tint = if (on) c.onStrong else c.text, bg = if (on) c.primary else c.card, size = 44.dp)
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(title, style = SuiType.label, color = c.text)
                if (badge != null) SuiBadge(badge, BadgeTone.Highlight)
            }
            Text(sub, style = SuiType.bodySm, color = c.textSub)
        }
        Spacer(Modifier.width(12.dp))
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
