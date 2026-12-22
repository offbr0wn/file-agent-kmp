package dev.fileagent.desktop.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.fileagent.app.account.Product
import dev.fileagent.desktop.account.AccountIntent
import dev.fileagent.desktop.account.AccountState
import dev.fileagent.desktop.account.FREE_MESSAGES
import dev.fileagent.desktop.ai.AiIntent
import dev.fileagent.desktop.ai.AiState
import dev.fileagent.desktop.res.Res
import dev.fileagent.desktop.res.get_plus_price
import dev.fileagent.desktop.res.n_free_messages
import dev.fileagent.desktop.res.n_messages
import dev.fileagent.desktop.res.own_key_sub
import dev.fileagent.desktop.res.pay_problem
import dev.fileagent.desktop.res.plus_gives
import dev.fileagent.desktop.res.question_kept
import dev.fileagent.desktop.res.top_up_gives
import dev.fileagent.desktop.res.top_up_once
import dev.fileagent.desktop.res.use_own_key
import dev.fileagent.desktop.res.used_your
import org.jetbrains.compose.resources.stringResource

/** Shown under the question when File Agent AI has no messages left: every way to get an answer. */
@Composable
fun OutOfMessages(plus: Boolean, account: AccountState, ai: AiState, onAccount: (AccountIntent) -> Unit, onAi: (AiIntent) -> Unit) {
    val c = Desk.colors
    CardBox {
        Column(Modifier.padding(16.dp, 16.dp, 16.dp, 14.dp)) {
            val second = if (plus) {
                stringResource(
                    Res.string.n_messages,
                )
            } else {
                stringResource(Res.string.n_free_messages, FREE_MESSAGES)
            }
            TwoLines(stringResource(Res.string.used_your), second)
            Small(stringResource(Res.string.question_kept), Modifier.padding(top = 2.dp, bottom = 12.dp))
            if (!plus) {
                PillButton(
                    stringResource(Res.string.get_plus_price),
                    { onAccount(AccountIntent.Buy(Product.Plus)) },
                    c.primary,
                    c.onPrimary,
                    Modifier.fillMaxWidth(),
                    height = 42.dp,
                    style = deskText(15, FontWeight.SemiBold),
                    enabled = !account.opening,
                )
                Small(stringResource(Res.string.plus_gives), Modifier.padding(top = 8.dp))
            }
            if (account.payProblem) Small(stringResource(Res.string.pay_problem), Modifier.padding(top = 8.dp), c.onChip)
        }
        WayRow(Icons.Plus, stringResource(Res.string.top_up_once), stringResource(Res.string.top_up_gives)) {
            onAccount(AccountIntent.Buy(Product.TopUp))
        }
        WayRow(Icons.Key, stringResource(Res.string.use_own_key), stringResource(Res.string.own_key_sub)) { onAi(AiIntent.UseOwnKey) }
        if (ai.localFits) UseThisComputer(ai.local) { onAi(AiIntent.UseComputer) }
    }
}
