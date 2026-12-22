package dev.fileagent.app.account

import android.app.Activity
import dev.fileagent.app.backup.BackupState
import dev.fileagent.app.backup.CloudBackup
import kotlinx.coroutines.flow.StateFlow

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
