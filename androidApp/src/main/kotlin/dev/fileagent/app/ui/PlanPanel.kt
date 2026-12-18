package dev.fileagent.app.ui

import dev.fileagent.app.account.HostedPlan
import dev.fileagent.app.account.HostedState
import dev.fileagent.app.account.Product
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.fileagent.app.R
import dev.fileagent.app.account.AccountIntent
import dev.fileagent.app.account.SignInReason
import dev.fileagent.app.account.AccountViewModel
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Date

/** Messages a new account starts with: the bar is full at this many on the free plan. */
internal const val FREE_MESSAGES = 10

private val OfferShape = RoundedCornerShape(20.dp)

/**
 * File Agent AI: messages left, Plus and Top up side by side with one button for the picked one,
 * and "Already paid? Restore".
 */
@Composable
internal fun PlanPanel(
    h: HostedState,
    prices: Map<Product, String>,
    payNote: String?,
    /** There is a screen to show the payment or sign-in on. */
    canBuy: Boolean,
    onIntent: (AccountIntent) -> Unit,
) {
    val c = LocalSui.current
    val plus = h.plan == HostedPlan.Plus
    // On Plus there is only the top-up left to buy.
    var pickedName by rememberSaveable { mutableStateOf(Product.Plus.name) }
    val picked = if (plus) Product.TopUp else Product.valueOf(pickedName)
    var restore by rememberSaveable { mutableStateOf(false) }
    val count = NumberFormat.getIntegerInstance()

    Column(verticalArrangement = Arrangement.spacedBy(SuiSpace.pad)) {
        MessagesLeft(h)
        h.error?.let { Text(it, style = SuiType.bodySm, color = c.errorDark) }

        Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(SuiSpace.inner)) {
            if (!plus) {
                OfferCard(
                    stringResource(R.string.ai_plus),
                    prices[Product.Plus],
                    stringResource(R.string.ai_a_month),
                    listOf(
                        stringResource(R.string.ai_count_a_month, count.format(h.planMessages)),
                        stringResource(R.string.ai_cloud_backup),
                    ),
                    on = picked == Product.Plus,
                    tag = stringResource(R.string.ai_best_value),
                ) { pickedName = Product.Plus.name }
            }
            OfferCard(
                stringResource(R.string.ai_top_up),
                prices[Product.TopUp],
                stringResource(R.string.ai_one_time),
                listOf(
                    stringResource(R.string.ai_count_messages, count.format(h.packMessages)),
                    stringResource(R.string.ai_never_run_out),
                ),
                on = picked == Product.TopUp,
                tag = null,
            ) { pickedName = Product.TopUp.name }
        }

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            PillButton(
                stringResource(if (picked == Product.Plus) R.string.settings_get_plus else R.string.ai_top_up),
                { onIntent(AccountIntent.Buy(picked)) },
                Modifier.fillMaxWidth(),
                primary = true,
                enabled = canBuy,
            )
            payNote?.let { Text(it, style = SuiType.bodySm, color = c.textSub, modifier = Modifier.padding(top = 8.dp)) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                if (!plus) {
                    Text(stringResource(R.string.ai_cancel_any_time), style = SuiType.bodySm, color = c.textSub)
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    stringResource(R.string.ai_already_paid_restore),
                    style = SuiType.sub.copy(fontWeight = FontWeight.SemiBold),
                    color = c.brandDark,
                    modifier = Modifier.clip(SuiShape.control).clickable(role = Role.Button) { restore = !restore }
                        .heightIn(min = SuiSpace.tap).wrapContentHeight().padding(horizontal = 6.dp),
                )
            }
        }
        if (restore) RestorePlan(h, onIntent)
    }
}

/** "10 messages left", the plan, and a bar that empties as messages are used. */
@Composable
private fun MessagesLeft(h: HostedState) {
    val c = LocalSui.current
    val plus = h.plan == HostedPlan.Plus
    val full = maxOf(if (plus) h.planMessages else FREE_MESSAGES, 1)
    val part = (h.left.toFloat() / full).coerceIn(0f, 1f)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                pluralStringResource(R.plurals.ai_messages_left, h.left, h.left),
                style = SuiType.label.copy(fontWeight = FontWeight.SemiBold),
                color = c.text,
                modifier = Modifier.weight(1f),
            )
            Text(
                if (plus) {
                    stringResource(R.string.ai_plus_renews, DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(h.planUntil * 1000)))
                } else {
                    stringResource(R.string.ai_free_plan)
                },
                style = SuiType.bodySm,
                color = c.textSub,
            )
        }
        Box(Modifier.fillMaxWidth().height(6.dp).clip(SuiShape.pill).background(c.stroke)) {
            Box(Modifier.fillMaxWidth(part).fillMaxHeight().clip(SuiShape.pill).background(c.brand))
        }
    }
}

/** One thing to buy. The picked one gets the orange edge. */
@Composable
private fun RowScope.OfferCard(
    title: String,
    /** As the store formats it, or null until the store has answered. */
    price: String?,
    per: String,
    lines: List<String>,
    on: Boolean,
    tag: String?,
    onClick: () -> Unit,
) {
    val c = LocalSui.current
    Column(
        Modifier.weight(1f).fillMaxHeight().clip(OfferShape)
            .background(if (on) c.brandLighter else c.page)
            .border(if (on) 2.dp else 1.dp, if (on) c.brand else c.stroke, OfferShape)
            .selectable(selected = on, role = Role.RadioButton, onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = SuiType.label.copy(fontWeight = FontWeight.Bold), color = c.text, modifier = Modifier.weight(1f))
            if (tag != null && on) {
                Text(
                    tag,
                    style = TextStyle(fontFamily = SuiType.family, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold),
                    color = Ink,
                    maxLines = 1,
                    modifier = Modifier.clip(SuiShape.pill).background(c.brand).padding(horizontal = 10.dp, vertical = 3.dp),
                )
            }
        }
        if (price != null) {
            Column {
                FitText(
                    price,
                    style = TextStyle(fontFamily = SuiType.family, fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.ExtraBold),
                    color = c.text,
                )
                Text(per, style = SuiType.bodySm, color = c.textSub)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            lines.forEach {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Check, null, tint = if (on) c.brandDark else c.textSub, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(it, style = SuiType.bodySm, color = c.text)
                }
            }
        }
    }
}

/** Bringing a paid plan back: sign in, or paste an account key saved from an older version. */
@Composable
private fun RestorePlan(h: HostedState, onIntent: (AccountIntent) -> Unit) {
    val c = LocalSui.current
    var key by rememberSaveable { mutableStateOf("") }
    var problem by rememberSaveable { mutableStateOf<String?>(null) }
    val reason = stringResource(R.string.ai_sign_in_to_restore)
    val badKey = stringResource(R.string.account_key_looks_wrong)
    Column(verticalArrangement = Arrangement.spacedBy(SuiSpace.inner)) {
        if (h.signedIn) {
            Text(stringResource(R.string.ai_signed_in_plan_here), style = SuiType.bodySm, color = c.textSub)
        } else {
            Text(reason, style = SuiType.bodySm, color = c.textSub)
            PillButton(stringResource(R.string.folders_sign_in), { onIntent(AccountIntent.AskSignIn(SignInReason.RestorePlan)) }, Modifier.fillMaxWidth())
        }
        Field(key, {
            key = it
            problem = null
        }, stringResource(R.string.ai_paste_account_key), secret = true)
        problem?.let { Text(it, style = SuiType.bodySm, color = c.errorDark) }
        Row(horizontalArrangement = Arrangement.spacedBy(SuiSpace.inner)) {
            PillButton(
                stringResource(R.string.ai_restore_account),
                {
                    problem = badKey.takeUnless { AccountViewModel.keyLooksRight(key) }
                    if (problem == null) onIntent(AccountIntent.RestoreKey(key))
                },
                small = true,
                enabled = key.isNotBlank(),
            )
            PillButton(stringResource(R.string.ai_copy_account_key), { onIntent(AccountIntent.CopyAccountKey) }, small = true)
        }
    }
}
