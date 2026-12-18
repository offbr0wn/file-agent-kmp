package dev.fileagent.app.account

import dev.fileagent.app.BuildConfig
import android.app.Activity
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential

/**
 * Shows Android's "Sign in with Google" sheet. Returns Google's ID token and the email,
 * null if the user closed the sheet. Throws with a short message if it can't work.
 */
object GoogleSignIn {
    val available: Boolean get() = BuildConfig.GOOGLE_WEB_CLIENT_ID.isNotBlank()

    suspend fun pick(activity: Activity): Pair<String, String>? {
        if (!available) error("Google sign-in isn't switched on in this version yet. Use email instead.")
        val option = GetSignInWithGoogleOption.Builder(BuildConfig.GOOGLE_WEB_CLIENT_ID).build()
        val result = try {
            CredentialManager.create(activity).getCredential(activity, GetCredentialRequest(listOf(option)))
        } catch (e: GetCredentialCancellationException) {
            // Google also reports set-up problems as a "cancel" (e.g. "[16] Account reauth failed"
            // when the app's signing key isn't registered). Only a real tap on Cancel stays silent.
            if (userClosed(e.message)) return null
            android.util.Log.w("GoogleSignIn", "Sign-in stopped: ${e.message}")
            error("Google sign-in couldn't finish. Try again in a few minutes, or use email instead.")
        } catch (e: Exception) {
            android.util.Log.w("GoogleSignIn", "Sign-in failed: ${e.javaClass.simpleName} ${e.message}")
            error("Google sign-in didn't work. Check you're online and try again, or use email instead.")
        }
        val cred = GoogleIdTokenCredential.createFrom(result.credential.data)
        return cred.idToken to cred.id
    }

    /** True when the person closed the Google sheet themselves, not when Google stopped it. */
    internal fun userClosed(message: String?): Boolean {
        val m = message.orEmpty().lowercase()
        if ("[16]" in m || "reauth" in m || "developer" in m || "28444" in m) return false
        return true
    }

    /** Forgets the chosen Google account on this phone, so the picker shows next time. */
    suspend fun forget(activity: Activity) {
        runCatching { CredentialManager.create(activity).clearCredentialState(androidx.credentials.ClearCredentialStateRequest()) }
    }
}
