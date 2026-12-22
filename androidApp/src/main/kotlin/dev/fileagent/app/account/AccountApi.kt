package dev.fileagent.app.account

import dev.fileagent.app.backup.BackupState
import dev.fileagent.app.backup.CloudBackup
import android.app.Activity
import kotlinx.coroutines.flow.StateFlow

/** The File Agent AI account on the server. Calls throw with a short message when they fail. */
interface AccountApi {
    val token: String

    fun setToken(token: String)

    /** Throws when the server doesn't know [key] or can't be reached. */
    suspend fun checkKey(key: String)

    /** Makes the private account if there is none yet. */
    suspend fun ensure()

    suspend fun load(): HostedState

    suspend fun signInWithGoogle(idToken: String, email: String)

    suspend fun emailStart(email: String)

    suspend fun emailVerify(email: String, code: String)

    suspend fun signOut()

    suspend fun deleteEverything()

    /** Sends a bad AI reply to be checked. True when it was sent. */
    suspend fun report(reply: String): Boolean

    /** The page to change card or cancel Plus (GitHub version). */
    suspend fun stripePortal(): String
}

class HostedAccountApi(private val hosted: HostedAccount) : AccountApi {
    override val token: String get() = hosted.token

    override fun setToken(token: String) = hosted.setToken(token)

    override suspend fun checkKey(key: String) = hosted.checkKey(key)

    override suspend fun ensure() {
        hosted.ensure()
    }

    override suspend fun load() = hosted.refresh()

    override suspend fun signInWithGoogle(idToken: String, email: String) {
        hosted.signInWithGoogle(idToken, email)
    }

    override suspend fun emailStart(email: String) {
        hosted.emailStart(email)
    }

    override suspend fun emailVerify(email: String, code: String) {
        hosted.emailVerify(email, code)
    }

    override suspend fun signOut() {
        hosted.signOut()
    }

    override suspend fun deleteEverything() {
        hosted.deleteEverything()
    }

    override suspend fun report(reply: String) = hosted.report(reply)

    override suspend fun stripePortal() = hosted.stripePortal()
}

/** Encrypted cloud backup of chats. */
interface ChatBackup {
    val state: StateFlow<BackupState>

    suspend fun turnOn()

    suspend fun turnOff(deleteCloud: Boolean)

    /** [manual]: Back up now was tapped, so the card says how it went. */
    suspend fun sync(manual: Boolean = false)

    /** Brings chats back from the cloud. Returns how many files came back, or null on failure. */
    suspend fun restore(quiet: Boolean = false): Int?

    fun forget()
}

class CloudChatBackup(private val backup: CloudBackup) : ChatBackup {
    override val state = backup.state

    override suspend fun turnOn() = backup.turnOn()

    override suspend fun turnOff(deleteCloud: Boolean) {
        backup.turnOff(deleteCloud)
    }

    override suspend fun sync(manual: Boolean) = backup.sync(manual)

    override suspend fun restore(quiet: Boolean) = backup.restore(quiet)

    override fun forget() = backup.forget()
}

/** Google accounts on the phone. Needs an Activity to show the account picker. */
interface GoogleAccounts {
    /** Lets the person pick an account. Returns (id token, email), or null if they backed out. */
    suspend fun pick(activity: Activity): Pair<String, String>?

    suspend fun forget(activity: Activity)
}

object CredentialGoogleAccounts : GoogleAccounts {
    override suspend fun pick(activity: Activity) = GoogleSignIn.pick(activity)

    override suspend fun forget(activity: Activity) = GoogleSignIn.forget(activity)
}
