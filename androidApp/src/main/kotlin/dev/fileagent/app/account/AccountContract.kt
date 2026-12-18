package dev.fileagent.app.account

import android.app.Activity
import dev.fileagent.app.BackupState
import dev.fileagent.app.HostedState
import dev.fileagent.app.Product

/** The File Agent AI account, payments, sign-in and cloud backup. */
data class AccountState(
    /** The paid File Agent AI account: messages left and where to pay. */
    val hosted: HostedState = HostedState(),
    /** The plan and messages sheet is open (Get Plus, top up). */
    val usageSheet: Boolean = false,
    /** A short message about a payment (pending, failed, thank you). */
    val payNote: String? = null,
    /** Prices as the store formats them. A product is missing until it can be bought. */
    val prices: Map<Product, String> = emptyMap(),
    val backup: BackupState = BackupState(),
    /** Result of "Delete my data". Null until it has run. */
    val deleted: DeleteResult? = null,
    /** The sign-in page is open, and why (the screen shows a line for it). Null when closed. */
    val signInFor: SignInReason? = null,
    val signingIn: Boolean = false,
    val signInError: String? = null,
    /** Email sign-in: the address a code was sent to (null until sent). */
    val codeSentTo: String? = null,
    /** The GitHub version signs in by email code; the Play version by Google. */
    val usesEmailSignIn: Boolean = false,
    /** The store has its own page to change or cancel Plus (Google Play). */
    val storeManagesPlus: Boolean = false,
)

sealed interface AccountIntent {
    /** Loads messages left, making the private account first when [create]. */
    data class Refresh(val create: Boolean = false) : AccountIntent

    /** Loads prices and finishes half-done purchases. */
    data object SyncStore : AccountIntent

    data object OpenUsage : AccountIntent

    data object CloseUsage : AccountIntent

    /** Opens the sign-in page. Only Plus, top-ups and cloud backup need an account. */
    data class AskSignIn(val reason: SignInReason = SignInReason.General) : AccountIntent

    data object CloseSignIn : AccountIntent

    /** Email sign-in, step 1: send the code. */
    data class EmailStart(val email: String) : AccountIntent

    /** Email sign-in, step 2: check the code. */
    data class EmailVerify(val code: String) : AccountIntent

    data object SignInWithGoogle : AccountIntent

    data object SignOut : AccountIntent

    /** The account, messages left and cloud backup. Chats on the phone stay. */
    data object DeleteMyData : AccountIntent

    /** Starts buying Plus or a top-up (signing in first if needed). */
    data class Buy(val product: Product) : AccountIntent

    /** Opens the page to change card or cancel Plus (GitHub version). */
    data object ManageSubscription : AccountIntent

    data object BackupOn : AccountIntent

    data object BackupNow : AccountIntent

    data class BackupOff(val deleteCloud: Boolean) : AccountIntent

    data object BackupRestore : AccountIntent

    /** Copies the account key, for the person to keep as a backup. */
    data object CopyAccountKey : AccountIntent

    /** Signs in with a backed-up account key. Check it with [AccountViewModel.keyLooksRight] first. */
    data class RestoreKey(val key: String) : AccountIntent
}

/** Why the sign-in page opened. The screen picks the line it shows for each. */
enum class SignInReason { General, Backup, Restore, RestorePlan, Plus, TopUp }

/** How "Delete my data" went. [reason] is the server's own words when it failed, if it gave any. */
data class DeleteResult(val ok: Boolean, val reason: String? = null)

sealed interface AccountEffect {
    /** Work that needs the screen's Activity (account picker, payment sheet). Skipped if there is none. */
    class WithActivity(val block: suspend (Activity) -> Unit) : AccountEffect

    data class OpenUrl(val url: String) : AccountEffect

    data class CopyAccountKey(val key: String) : AccountEffect
}
