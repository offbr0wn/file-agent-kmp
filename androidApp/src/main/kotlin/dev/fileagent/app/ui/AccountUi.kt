package dev.fileagent.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import dev.fileagent.app.R
import dev.fileagent.app.account.AccountEffect
import dev.fileagent.app.account.AccountIntent
import dev.fileagent.app.account.AccountState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/** Account state and its intents, handed to every screen that shows the plan, sign-in or backup. */
class AccountUi(val state: AccountState, val onIntent: (AccountIntent) -> Unit)

/** Carries out the account's one-off effects with this screen's Activity. */
@Composable
fun AccountEffects(effects: Flow<AccountEffect>) {
    val context = LocalContext.current
    val copied = stringResource(R.string.account_key_copied)
    val clipLabel = stringResource(R.string.account_key_clip_label)
    LaunchedEffect(effects) {
        effects.collect { effect ->
            when (effect) {
                // The account picker and payment sheet can take a while: don't hold up other effects.
                is AccountEffect.WithActivity -> context.findActivity()?.let { activity -> launch { effect.block(activity) } }
                is AccountEffect.OpenUrl -> runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(effect.url)))
                }
                is AccountEffect.CopyAccountKey -> {
                    val cm = context.getSystemService(ClipboardManager::class.java)
                    cm.setPrimaryClip(ClipData.newPlainText(clipLabel, effect.key))
                    Toast.makeText(context, copied, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
}
