package dev.fileagent.app.ui

import dev.fileagent.app.account.HostedPlan
import dev.fileagent.app.account.HostedState
import dev.fileagent.app.account.Product
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.Logout
import androidx.compose.material.icons.outlined.Login
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import dev.fileagent.app.Provider
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.fileagent.app.R
import dev.fileagent.app.account.AccountIntent

// ---- Settings building blocks: icon rows, switch rows, the account card ------------------

/** The rounded square on the left of a settings row. 40dp, so rows line up with [ListDivider]'s inset. */
@Composable
internal fun SettingIcon(icon: ImageVector, accent: Boolean = false, danger: Boolean = false) {
    val c = LocalSui.current
    val bg = when {
        danger -> c.errorLighter
        accent -> c.brandLighter
        else -> c.tile
    }
    val fg = when {
        danger -> c.errorDark
        accent -> c.brandDark
        else -> c.text
    }
    Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(bg), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = fg, modifier = Modifier.size(20.dp))
    }
}

/** A settings row with an icon tile: label (and a small line under it), value, badge, chevron. */
@Composable
internal fun IconSettingRow(
    modifier: Modifier,
    label: String,
    value: String,
    icon: ImageVector,
    accent: Boolean,
    danger: Boolean,
    sub: String?,
    color: Color?,
    enabled: Boolean,
    chevron: Boolean,
    trailing: (@Composable () -> Unit)?,
) {
    val c = LocalSui.current
    val valueStyle = SuiType.bodySm.copy(fontSize = 15.sp)
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val density = androidx.compose.ui.platform.LocalDensity.current
    androidx.compose.foundation.layout.BoxWithConstraints(modifier) {
    // With big text or a narrow phone the value goes under the label, so the label never breaks mid-word.
    val beside = value.isEmpty() ||
        with(density) {
            val labelW = measurer.measure(label, SuiType.body).size.width.toDp()
            val valueW = minOf(measurer.measure(value, valueStyle).size.width.toDp(), 170.dp)
            // padding, icon tile, gaps and chevron around the two texts
            SuiSpace.pad * 2 + 40.dp + SuiSpace.inner * 3 + labelW + valueW + (if (chevron) 20.dp else 0.dp) <= maxWidth
        }
    Row(
        Modifier.padding(horizontal = SuiSpace.pad, vertical = 10.dp.roomy),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SuiSpace.inner),
    ) {
        SettingIcon(icon, accent, danger)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp + SuiSpace.lineGap)) {
            Text(label, style = SuiType.body, color = if (!enabled) c.textSoft else color ?: c.text)
            if (sub != null) Text(sub, style = SuiType.bodySm, color = c.textSoft)
            if (!beside) Text(value, style = valueStyle, color = c.textSoft, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (beside && value.isNotEmpty()) {
            Text(
                value,
                style = valueStyle,
                color = c.textSoft,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 170.dp),
            )
        }
        trailing?.invoke()
        if (chevron) Icon(Icons.Outlined.KeyboardArrowRight, null, tint = c.textSoft, modifier = Modifier.size(20.dp))
    }
    }
}

/** A titled block with an icon and a control under it (Theme, Text size, AI replies). */
@Composable
internal fun SettingBlock(title: String, icon: ImageVector, content: @Composable ColumnScope.() -> Unit) {
    val c = LocalSui.current
    Column(Modifier.fillMaxWidth().padding(SuiSpace.pad), verticalArrangement = Arrangement.spacedBy(SuiSpace.inner)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(SuiSpace.inner)) {
            SettingIcon(icon)
            Text(title, style = SuiType.body, color = c.text)
        }
        content()
    }
}

/** A row with an icon, label, small line and a switch. */
@Composable
internal fun SettingSwitchRow(label: String, sub: String, icon: ImageVector, checked: Boolean, onChange: (Boolean) -> Unit) {
    val c = LocalSui.current
    Row(
        // Read as one item with its label ("Auto sort, on"), not as a switch with no name.
        Modifier.fillMaxWidth().heightIn(min = SuiSpace.row).semantics(mergeDescendants = true) {}
            .padding(horizontal = SuiSpace.pad, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SuiSpace.inner),
    ) {
        SettingIcon(icon)
        Column(Modifier.weight(1f)) {
            Text(label, style = SuiType.body, color = c.text)
            Text(sub, style = SuiType.bodySm, color = c.textSoft)
        }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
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

/** A green dot and a word, for things that are on (Cloud backup). */
@Composable
internal fun OnDot(label: String) {
    val c = LocalSui.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(c.successDark))
        Text(label, style = SuiType.bodySm.copy(fontSize = 15.sp), color = c.textSub)
    }
}

/** Who is signed in, the plan and messages left, and the one plan button, at the top of Settings. */
@Composable
internal fun SettingsAccountCard(account: AccountUi, provider: Provider) {
    val hostedChat = provider == Provider.Hosted
    val c = LocalSui.current
    val h = account.state.hosted
    val plus = h.plan == HostedPlan.Plus
    val bigText = androidx.compose.ui.platform.LocalDensity.current.fontScale > BIG_TEXT_SCALE
    ListCard {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(16.dp.roomy)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.size(48.dp).clip(CircleShape).background(c.brandLighter), contentAlignment = Alignment.Center) {
                    val initial = h.email.firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()
                    if (h.signedIn && initial != null) {
                        Text(initial.toString(), style = SuiType.title.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold), color = c.brandDark)
                    } else {
                        Icon(Icons.Outlined.Person, null, tint = c.brandDark, modifier = Modifier.size(24.dp))
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    val name = when {
                        !h.signedIn -> stringResource(R.string.settings_not_signed_in)
                        h.email.isNotBlank() -> h.email
                        account.state.usesEmailSignIn -> stringResource(R.string.settings_email)
                        else -> stringResource(R.string.settings_google)
                    }
                    FitText(name, style = SuiType.body.copy(fontSize = 17.sp, fontWeight = FontWeight.Bold), color = c.text)
                    Text(
                        when {
                            !h.signedIn -> stringResource(R.string.settings_for_plus_and_backup)
                            account.state.usesEmailSignIn -> stringResource(R.string.settings_signed_in_with_email)
                            else -> stringResource(R.string.settings_signed_in_with_google)
                        },
                        style = SuiType.bodySm,
                        color = c.textSub,
                    )
                    // With big text the badge sits under the words, so they keep the full width.
                    if (bigText && (h.signedIn || h.signedUp)) {
                        Spacer(Modifier.height(4.dp))
                        PlanBadge(stringResource(if (plus) R.string.settings_plus_badge else R.string.settings_free_badge))
                    }
                }
                if (!bigText && (h.signedIn || h.signedUp)) {
                    PlanBadge(stringResource(if (plus) R.string.settings_plus_badge else R.string.settings_free_badge))
                }
            }
            // File Agent AI's messages left: on File Agent AI (signed in or not), or labelled as unused on another AI.
            if (h.signedUp && (hostedChat || h.signedIn)) FileAgentMessagesLeft(h, provider)
            when {
                !h.signedIn -> PillButton(
                    stringResource(
                        if (account.state.usesEmailSignIn) R.string.settings_sign_in_with_email else R.string.settings_sign_in_with_google,
                    ),
                    { account.onIntent(AccountIntent.AskSignIn()) },
                    Modifier.fillMaxWidth(),
                    primary = true,
                )
                plus -> if (h.canManage || account.state.storeManagesPlus) {
                    PillButton(
                        stringResource(R.string.settings_manage_plus),
                        { account.onIntent(AccountIntent.ManageSubscription) },
                        Modifier.fillMaxWidth(),
                    )
                }
                hostedChat && h.signedUp -> PillButton(
                    stringResource(R.string.chat_get_plus_or_top_up),
                    { account.onIntent(AccountIntent.OpenUsage) },
                    Modifier.fillMaxWidth(),
                    primary = true,
                )
                else -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillButton(
                        stringResource(R.string.settings_get_plus_price),
                        { account.onIntent(AccountIntent.Buy(Product.Plus)) },
                        Modifier.fillMaxWidth(),
                        primary = true,
                    )
                    Text(
                        stringResource(R.string.settings_plus_includes),
                        style = SuiType.bodySm,
                        color = c.textSub,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun MessagesBar(fraction: Float) {
    val c = LocalSui.current
    val f = fraction.coerceIn(0f, 1f)
    Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(c.tile)) {
        Box(Modifier.fillMaxWidth(f).height(6.dp).clip(CircleShape).background(c.primary))
    }
}

/**
 * File Agent AI's messages left: a tag, the count, what it's out of, and a bar. While chat uses
 * another AI a note says they aren't being used.
 */
@Composable
internal fun FileAgentMessagesLeft(h: HostedState, provider: Provider) {
    val c = LocalSui.current
    val plus = h.plan == HostedPlan.Plus
    val full = maxOf(if (plus) h.planMessages else FREE_MESSAGES, 1)
    val topUps = !plus && h.packLeft > 0
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.clip(RoundedCornerShape(10.dp)).background(c.tile).padding(horizontal = 9.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(Icons.Outlined.AutoAwesome, null, tint = c.primary, modifier = Modifier.size(14.dp))
            Text(Provider.Hosted.label, style = SuiType.bodySm, fontWeight = FontWeight.SemiBold, color = c.textSub)
        }
        // "of 10 free" goes under the count when big text leaves no room beside it.
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                pluralStringResource(R.plurals.ai_messages_left, h.left, h.left),
                style = SuiType.body.copy(fontWeight = FontWeight.SemiBold),
                color = c.text,
                modifier = Modifier.padding(end = 8.dp),
            )
            Text(
                when {
                    plus -> stringResource(R.string.settings_of_month, full)
                    topUps -> stringResource(R.string.settings_free_and_top_ups, full)
                    else -> stringResource(R.string.settings_of_free, full)
                },
                style = SuiType.bodySm,
                color = c.textSub,
            )
        }
        MessagesBar(if (plus) h.monthlyLeft.toFloat() / full else h.left.toFloat() / full)
        if (provider != Provider.Hosted) {
            Text(
                when (provider) {
                    Provider.Local -> stringResource(R.string.settings_unused_on_phone)
                    Provider.Custom -> stringResource(R.string.settings_unused_own_key)
                    else -> stringResource(R.string.settings_unused_key, provider.label)
                },
                style = SuiType.bodySm,
                color = c.textSub,
            )
        }
    }
}

@Composable
private fun PlanBadge(label: String) {
    val c = LocalSui.current
    Text(
        label,
        style = SuiType.bodySm,
        fontWeight = FontWeight.Bold,
        color = c.brandDark,
        modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(c.brandLighter).padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

/** Cloud backup's buttons and states, in a sheet opened from the Backup row. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CloudBackupSheet(account: AccountUi, onTurnOff: () -> Unit, onDeleteBackup: () -> Unit, onClose: () -> Unit) {
    val c = LocalSui.current
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    AppSheet(onDismissRequest = onClose, sheetState = sheet, containerColor = c.card) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            CloudBackupSection(account, onTurnOff, onDeleteBackup)
        }
    }
}

/**
 * The last section of Settings. Signed out: only a way to sign in, since there is no named
 * account to sign out of or delete yet. Signed in: Sign out and Delete my data.
 */
@Composable
internal fun SettingsAccountSection(account: AccountUi, onDelete: () -> Unit) {
    val c = LocalSui.current
    val h = account.state.hosted
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionLabel(stringResource(if (h.signedIn) R.string.settings_account_and_privacy else R.string.settings_account))
            // Plan and messages are being fetched: a small spinner rather than stale numbers in silence.
            if (h.loading) {
                Spacer(Modifier.width(8.dp))
                Box(Modifier.padding(bottom = SuiSpace.inner)) { Spinner(c.textSoft, 12.dp) }
            }
        }
        ListCard {
            if (h.signedIn) {
                SettingRow(stringResource(R.string.settings_sign_out), "", icon = Icons.Outlined.Logout, chevron = false) {
                    account.onIntent(AccountIntent.SignOut)
                }
                ListDivider()
                SettingRow(
                    stringResource(R.string.settings_delete_my_data),
                    "",
                    icon = Icons.Outlined.DeleteForever,
                    danger = true,
                    chevron = false,
                    color = c.errorDark,
                    onClick = onDelete,
                )
            } else {
                SettingRow(
                    stringResource(
                        if (account.state.usesEmailSignIn) R.string.settings_sign_in_with_email else R.string.settings_sign_in_with_google,
                    ),
                    "",
                    icon = Icons.Outlined.Login,
                    sub = stringResource(R.string.settings_for_plus_and_backup),
                    accent = true,
                ) { account.onIntent(AccountIntent.AskSignIn()) }
            }
        }
        Text(
            stringResource(if (h.signedIn) R.string.settings_delete_my_data_note else R.string.settings_signed_out_note),
            style = SuiType.bodySm,
            color = c.textSoft,
            modifier = Modifier.padding(start = 4.dp, top = 8.dp),
        )
        account.state.deleted?.let {
            val note = if (it.ok) stringResource(R.string.settings_deleted_my_data) else it.reason ?: stringResource(R.string.settings_delete_failed)
            Text(note, style = SuiType.bodySm, color = c.textSub, modifier = Modifier.padding(start = 4.dp, top = 4.dp))
        }
    }
}
