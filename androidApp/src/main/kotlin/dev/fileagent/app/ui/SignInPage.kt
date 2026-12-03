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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.fileagent.app.R
import dev.fileagent.app.account.AccountIntent

// ---- sign in --------------------------------------------------------------------------

/**
 * Sign in with Google. Only shown when someone wants Plus, a top-up or cloud backup;
 * everything else works without an account.
 */
@Composable
internal fun SignInPage(account: AccountUi, reason: String) {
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
