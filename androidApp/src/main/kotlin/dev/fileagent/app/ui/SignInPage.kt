package dev.fileagent.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.fileagent.app.R
import dev.fileagent.app.account.AccountIntent
import dev.fileagent.app.account.SignInReason

// ---- sign in --------------------------------------------------------------------------

/**
 * Sign in with Google. Only shown when someone wants Plus, a top-up or cloud backup;
 * everything else works without an account.
 */
@Composable
internal fun SignInPage(account: AccountUi, reason: SignInReason) {
    val c = LocalSui.current
    val activity = LocalContext.current.findActivity()
    Column(
        Modifier.fillMaxSize().background(c.page).safeDrawingPadding().padding(horizontal = SuiSpace.page + 8.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Image(
            painterResource(R.drawable.ic_logo),
            contentDescription = stringResource(R.string.welcome_file_agent_logo),
            modifier = Modifier.size(80.dp).clip(RoundedCornerShape(20.dp)).background(Color(0xFF161616)),
        )
        Spacer(Modifier.height(SuiSpace.section))
        Text(stringResource(R.string.folders_sign_in), style = SuiType.display, color = c.text)
        Spacer(Modifier.height(8.dp))
        Text(reason.text(), style = SuiType.body, color = c.textSub)
        Spacer(Modifier.height(SuiSpace.section))
        GateLine(Icons.Outlined.AutoAwesome, stringResource(R.string.signin_plus_and_top_ups))
        GateLine(Icons.Outlined.CloudUpload, stringResource(R.string.signin_back_up_your_chats))
        GateLine(Icons.Outlined.PhoneAndroid, stringResource(R.string.signin_keep_them_on_any_phone))
        GateLine(
            Icons.Outlined.Lock,
            if (account.state.usesEmailSignIn) {
                stringResource(
                    R.string.signin_no_password_we_don_t,
                )
            } else {
                stringResource(R.string.signin_no_email_or_name_kept)
            },
        )
        Spacer(Modifier.height(SuiSpace.section + 8.dp))
        // Play version: Google first, with email as a fallback (also how app reviewers sign in).
        var useEmail by remember { mutableStateOf(account.state.usesEmailSignIn) }
        if (useEmail) {
            EmailSignIn(account)
        } else {
            PillButton(
                if (account.state.signingIn) {
                    stringResource(
                        R.string.signin_signing_in,
                    )
                } else {
                    stringResource(R.string.signin_continue_with_google)
                },
                { account.onIntent(AccountIntent.SignInWithGoogle) },
                Modifier.fillMaxWidth(),
                primary = true,
                icon = Icons.Outlined.AccountCircle,
                enabled = !account.state.signingIn && activity != null,
                loading = account.state.signingIn,
            )
            Spacer(Modifier.height(8.dp))
            PillButton(stringResource(R.string.signin_use_email_instead), { useEmail = true }, Modifier.fillMaxWidth())
        }
        Spacer(Modifier.height(8.dp))
        PillButton(stringResource(R.string.plan_not_now), { account.onIntent(AccountIntent.CloseSignIn) }, Modifier.fillMaxWidth())
        account.state.signInError?.let {
            Spacer(Modifier.height(12.dp))
            Text(it, style = SuiType.bodySm, color = c.errorDark)
        }
        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.signin_everything_else_in_file_agent), style = SuiType.bodySm, color = c.textSoft)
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
                label = { Text(stringResource(R.string.settings_email)) }, shape = SuiShape.row, colors = fieldColors,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { account.onIntent(AccountIntent.EmailStart(email)) }),
            )
            PillButton(
                if (account.state.signingIn) stringResource(R.string.signin_sending) else stringResource(R.string.signin_email_me_a_code),
                { account.onIntent(AccountIntent.EmailStart(email)) },
                Modifier.fillMaxWidth(),
                primary = true,
                enabled = !account.state.signingIn && "@" in email,
                loading = account.state.signingIn,
            )
        } else {
            Text(stringResource(R.string.signin_we_sent_a_6_digit, account.state.codeSentTo), style = SuiType.body, color = c.textSub)
            OutlinedTextField(
                code, { v ->
                    code = v.filter { it.isDigit() }.take(6)
                    if (code.length == 6) account.onIntent(AccountIntent.EmailVerify(code))
                },
                Modifier.fillMaxWidth(), singleLine = true,
                label = { Text(stringResource(R.string.signin_code)) }, shape = SuiShape.row, colors = fieldColors,
                textStyle = SuiType.title.copy(letterSpacing = 6.sp),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { account.onIntent(AccountIntent.EmailVerify(code)) }),
            )
            PillButton(
                if (account.state.signingIn) stringResource(R.string.signin_checking) else stringResource(R.string.folders_sign_in),
                { account.onIntent(AccountIntent.EmailVerify(code)) },
                Modifier.fillMaxWidth(),
                primary = true,
                enabled = !account.state.signingIn && code.length == 6,
                loading = account.state.signingIn,
            )
            PillButton(stringResource(R.string.signin_send_a_new_code), {
                code = ""
                account.onIntent(AccountIntent.EmailStart(account.state.codeSentTo))
            }, Modifier.fillMaxWidth(), small = true, enabled = !account.state.signingIn)
        }
    }
}

/** The line under the sign-in title that says why it's asking. */
@Composable
internal fun SignInReason.text(): String = stringResource(
    when (this) {
        SignInReason.General -> R.string.sign_in_reason_general
        SignInReason.Backup -> R.string.settings_sign_in_to_back_up_reason
        SignInReason.Restore -> R.string.sign_in_reason_restore_chats
        SignInReason.RestorePlan -> R.string.ai_sign_in_to_restore
        SignInReason.Plus -> R.string.sign_in_reason_plus
        SignInReason.TopUp -> R.string.sign_in_reason_top_up
    },
)
