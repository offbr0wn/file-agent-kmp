package dev.fileagent.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.fileagent.app.account.Product
import dev.fileagent.desktop.account.AccountIntent
import dev.fileagent.desktop.account.AccountState
import dev.fileagent.desktop.res.Res
import dev.fileagent.desktop.res.a_month
import dev.fileagent.desktop.res.best_value
import dev.fileagent.desktop.res.free_plan
import dev.fileagent.desktop.res.get_plus
import dev.fileagent.desktop.res.have_plus
import dev.fileagent.desktop.res.manage_plus
import dev.fileagent.desktop.res.messages_left
import dev.fileagent.desktop.res.n_of_n_free_left
import dev.fileagent.desktop.res.never_run_out
import dev.fileagent.desktop.res.one_time
import dev.fileagent.desktop.res.opens_card_page
import dev.fileagent.desktop.res.opens_top_up_page
import dev.fileagent.desktop.res.pay_problem
import dev.fileagent.desktop.res.plus
import dev.fileagent.desktop.res.plus_backup
import dev.fileagent.desktop.res.plus_messages
import dev.fileagent.desktop.res.plus_price
import dev.fileagent.desktop.res.sign_out
import dev.fileagent.desktop.res.signed_in
import dev.fileagent.desktop.res.signed_in_as
import dev.fileagent.desktop.res.top_up
import dev.fileagent.desktop.res.top_up_messages
import dev.fileagent.desktop.res.top_up_price
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import java.text.NumberFormat

/** Messages left with File Agent AI, and the two ways to get more. */
@Composable
fun YourMessages(state: AccountState, onIntent: (AccountIntent) -> Unit) {
    val c = Desk.colors
    val left = state.left
    var topUp by remember { mutableStateOf(false) }
    val buyingTopUp = topUp || state.plus
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val number = NumberFormat.getInstance().format(left)
            val words = if (!state.plus && left <= state.full) {
                stringResource(Res.string.n_of_n_free_left, left, state.full)
            } else {
                pluralStringResource(Res.plurals.messages_left, left, number)
            }
            Line(words, deskText(14, FontWeight.SemiBold), Modifier.weight(1f))
            Line(stringResource(if (state.plus) Res.string.plus else Res.string.free_plan), deskText(13), color = c.textSub)
        }
        Bar(left.toFloat() / state.full)
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val plusLines = listOf(stringResource(Res.string.plus_messages), stringResource(Res.string.plus_backup))
            val topUpLines = listOf(stringResource(Res.string.top_up_messages), stringResource(Res.string.never_run_out))
            if (!state.plus) {
                Offer(Res.string.plus, Res.string.plus_price, Res.string.a_month, plusLines, !buyingTopUp, tag = true) { topUp = false }
            }
            Offer(Res.string.top_up, Res.string.top_up_price, Res.string.one_time, topUpLines, buyingTopUp, tag = false) { topUp = true }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            PillButton(
                stringResource(if (buyingTopUp) Res.string.top_up else Res.string.get_plus),
                { onIntent(AccountIntent.Buy(if (buyingTopUp) Product.TopUp else Product.Plus)) },
                c.primary,
                c.onPrimary,
                Modifier.widthIn(min = 112.dp),
                height = 40.dp,
                enabled = !state.opening,
            )
            Small(stringResource(if (buyingTopUp) Res.string.opens_top_up_page else Res.string.opens_card_page))
        }
        if (state.payProblem) Small(stringResource(Res.string.pay_problem), color = c.onChip)
        SignedInRow(state, onIntent)
    }
}

@Composable
private fun SignedInRow(state: AccountState, onIntent: (AccountIntent) -> Unit) {
    val c = Desk.colors
    if (!state.hosted.signedIn) {
        WordButton(stringResource(Res.string.have_plus), {
            onIntent(AccountIntent.SignIn)
        }, c.onChip, modifier = Modifier.offset(x = (-8).dp))
        return
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        val email = state.hosted.email
        Line(
            if (email.isBlank()) stringResource(Res.string.signed_in) else stringResource(Res.string.signed_in_as, email),
            deskText(13),
            Modifier.weight(1f),
            c.textSub,
        )
        if (state.hosted.canManage) WordButton(stringResource(Res.string.manage_plus), { onIntent(AccountIntent.ManagePlus) }, c.onChip)
        WordButton(stringResource(Res.string.sign_out), { onIntent(AccountIntent.SignOut) }, c.onChip)
    }
}

@Composable
private fun RowScope.Offer(
    name: StringResource,
    price: StringResource,
    per: StringResource,
    lines: List<String>,
    on: Boolean,
    tag: Boolean,
    onPick: () -> Unit,
) {
    val c = Desk.colors
    val shape = RoundedCornerShape(16.dp)
    Column(
        Modifier.weight(1f).fillMaxHeight().clip(shape).border(if (on) 2.dp else 1.dp, if (on) c.primary else c.stroke, shape)
            .selectable(on, role = Role.RadioButton, onClick = onPick).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(Modifier.height(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Line(stringResource(name), deskText(13, FontWeight.Bold), Modifier.weight(1f))
            if (tag) {
                Box(
                    Modifier.height(20.dp).background(c.chip, CircleShape).padding(horizontal = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Line(stringResource(Res.string.best_value), deskText(11, FontWeight.Bold), color = c.onChip)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Line(stringResource(price), deskText(24, FontWeight.ExtraBold, 30).copy(letterSpacing = (-0.4).sp), Modifier.alignByBaseline())
            Line(stringResource(per), deskText(13), Modifier.alignByBaseline(), c.textSub)
        }
        lines.forEach {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Tick, null, Modifier.size(14.dp), tint = c.primary)
                Line(it, deskText(13))
            }
        }
    }
}
