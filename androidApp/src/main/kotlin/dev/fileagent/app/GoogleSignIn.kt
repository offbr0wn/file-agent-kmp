package dev.fileagent.app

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
            return null
        } catch (e: Exception) {
            error("Google sign-in didn't work. Check you're online and try again.")
        }
        val cred = GoogleIdTokenCredential.createFrom(result.credential.data)
        return cred.idToken to cred.id
    }

    /** Forgets the chosen Google account on this phone, so the picker shows next time. */
    suspend fun forget(activity: Activity) {
        runCatching { CredentialManager.create(activity).clearCredentialState(androidx.credentials.ClearCredentialStateRequest()) }
    }
}
