package dev.fileagent.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import dev.fileagent.app.account.Product
import dev.fileagent.desktop.HostOs
import dev.fileagent.desktop.account.AccountIntent
import dev.fileagent.desktop.account.AccountState
import dev.fileagent.desktop.account.Paying
import dev.fileagent.desktop.account.SignIn
import dev.fileagent.desktop.account.SignInProblem
import dev.fileagent.desktop.res.Res
import dev.fileagent.desktop.res.cancel
import dev.fileagent.desktop.res.code_not_sent
import dev.fileagent.desktop.res.email
import dev.fileagent.desktop.res.email_hint
import dev.fileagent.desktop.res.finish_paying
import dev.fileagent.desktop.res.in_your_browser
import dev.fileagent.desktop.res.no_password
import dev.fileagent.desktop.res.open_again
import dev.fileagent.desktop.res.paying_plus
import dev.fileagent.desktop.res.paying_top_up
import dev.fileagent.desktop.res.send_code
import dev.fileagent.desktop.res.send_new_code
import dev.fileagent.desktop.res.sent_code_to
import dev.fileagent.desktop.res.sign_in
import dev.fileagent.desktop.res.six_digit_code
import dev.fileagent.desktop.res.waiting_for_payment
import dev.fileagent.desktop.res.with_your_email
import dev.fileagent.desktop.res.wrong_code
import org.jetbrains.compose.resources.stringResource

/** The boxes for paying and signing in, over the whole window. */
@Composable
fun AccountDialogs(state: AccountState, os: HostOs, onIntent: (AccountIntent) -> Unit) {
    val radius = if (os == HostOs.Windows) 12.dp else 20.dp
    when {
        state.signIn != null -> Dialog({ onIntent(AccountIntent.CloseSignIn) }, radius) { SignInBox(state.signIn, onIntent) }
        // Only Cancel closes it: a stray click must not stop the wait for a payment.
        state.paying != null -> Dialog({}, radius) { PayingBox(state.paying, onIntent) }
    }
}

@Composable
private fun PayingBox(paying: Paying, onIntent: (AccountIntent) -> Unit) {
    val c = Desk.colors
    TwoLines(stringResource(Res.string.finish_paying), stringResource(Res.string.in_your_browser))
    Small(stringResource(if (paying.product == Product.Plus) Res.string.paying_plus else Res.string.paying_top_up))
    Row(
        Modifier.fillMaxWidth().height(48.dp).background(c.tile, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Spinner()
        Line(stringResource(Res.string.waiting_for_payment), deskText(14, FontWeight.SemiBold))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        PillButton(stringResource(Res.string.open_again), {
            onIntent(AccountIntent.OpenPageAgain)
        }, c.primary, c.onPrimary, Modifier.weight(1f), 40.dp)
        PillButton(stringResource(Res.string.cancel), { onIntent(AccountIntent.StopWaiting) }, c.tile, c.text, height = 40.dp)
    }
}

@Composable
private fun SignInBox(state: SignIn, onIntent: (AccountIntent) -> Unit) {
    val c = Desk.colors
    TwoLines(stringResource(Res.string.sign_in), stringResource(Res.string.with_your_email))
    val typing = remember { FocusRequester() }
    LaunchedEffect(Unit) { typing.requestFocus() }
    Field(
        stringResource(Res.string.email),
        state.email,
        stringResource(Res.string.email_hint),
        { onIntent(AccountIntent.EmailTyped(it)) },
        { onIntent(AccountIntent.Continue) },
        Modifier.focusRequester(typing),
        enabled = !state.working && state.sentTo == null,
    )
    if (state.sentTo != null) {
        Small(stringResource(Res.string.sent_code_to, state.sentTo))
        CodeBoxes(state.code, !state.working) { onIntent(AccountIntent.CodeTyped(it)) }
    }
    state.problem?.let {
        Small(stringResource(if (it == SignInProblem.CouldNotSend) Res.string.code_not_sent else Res.string.wrong_code), color = c.onChip)
    }
    PillButton(
        stringResource(if (state.sentTo == null) Res.string.send_code else Res.string.sign_in),
        { onIntent(AccountIntent.Continue) },
        c.primary,
        c.onPrimary,
        Modifier.fillMaxWidth(),
        height = 42.dp,
        style = deskText(15, FontWeight.SemiBold),
        enabled = if (state.sentTo == null) state.canSend else state.canSignIn,
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        if (state.sentTo ==
            null
        ) {
            Box(Modifier)
        } else {
            WordButton(stringResource(Res.string.send_new_code), { onIntent(AccountIntent.SendNewCode) }, c.onChip)
        }
        WordButton(stringResource(Res.string.cancel), { onIntent(AccountIntent.CloseSignIn) }, c.textSub)
    }
    Small(stringResource(Res.string.no_password))
}

/** Six boxes drawn over one text field, so pasting the whole code works. */
@Composable
private fun CodeBoxes(code: String, enabled: Boolean, onChange: (String) -> Unit) {
    val c = Desk.colors
    val label = stringResource(Res.string.six_digit_code)
    val typing = remember { FocusRequester() }
    LaunchedEffect(Unit) { typing.requestFocus() }
    BasicTextField(
        TextFieldValue(code, TextRange(code.length)),
        { onChange(it.text) },
        Modifier.fillMaxWidth().focusRequester(typing).semantics { contentDescription = label },
        enabled = enabled,
        singleLine = true,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            repeat(SignIn.CODE_LENGTH) { i ->
                val here = i == code.length
                val shape = RoundedCornerShape(12.dp)
                Box(
                    Modifier.weight(1f).height(50.dp).border(if (here) 2.dp else 1.dp, if (here) c.primary else c.stroke, shape),
                    contentAlignment = Alignment.Center,
                ) { Line(code.getOrNull(i)?.toString().orEmpty(), deskText(20, FontWeight.Bold)) }
            }
        }
    }
}
