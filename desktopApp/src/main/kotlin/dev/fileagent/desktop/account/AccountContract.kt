package dev.fileagent.desktop.account

import dev.fileagent.app.account.HostedPlan
import dev.fileagent.app.account.HostedState
import dev.fileagent.app.account.Product

/** What a new account gets, until the server says how many are left. The server decides the real number. */
const val FREE_MESSAGES = 10

/** The "Sign in with your email" box. */
data class SignIn(
    val email: String = "",
    /** The email a code was sent to. Null until then. */
    val sentTo: String? = null,
    val code: String = "",
    val working: Boolean = false,
    val problem: SignInProblem? = null,
    /** What the person wanted to buy, to go on with once they are signed in. */
    val then: Product? = null,
) {
    val canSend: Boolean get() = !working && emailOk(email)
    val canSignIn: Boolean get() = !working && sentTo != null && code.length == CODE_LENGTH

    companion object {
        const val CODE_LENGTH = 6

        fun emailOk(email: String): Boolean = Regex("""[^\s@]+@[^\s@]+\.[^\s@]+""").matches(email.trim())
    }
}

enum class SignInProblem { CouldNotSend, WrongCode }

/** The "Finish paying in your browser" box. */
data class Paying(val product: Product, val page: String)

data class AccountState(
    val hosted: HostedState = HostedState(),
    val signIn: SignIn? = null,
    val paying: Paying? = null,
    /** Finding the payment page. */
    val opening: Boolean = false,
    /** The payment page could not be opened. */
    val payProblem: Boolean = false,
) {
    val plus: Boolean get() = hosted.plan == HostedPlan.Plus
    val left: Int get() = if (hosted.signedUp) hosted.left else FREE_MESSAGES

    /** What a full bar stands for. */
    val full: Int get() = maxOf(if (plus) hosted.planMessages else FREE_MESSAGES, 1)
}

sealed interface AccountIntent {
    /** The count may have changed: Settings opened, or the person came back to the window. */
    data object Refresh : AccountIntent
    data class Buy(val product: Product) : AccountIntent
    data object OpenPageAgain : AccountIntent
    data object StopWaiting : AccountIntent

    /** Stripe's page to change card or cancel Plus. */
    data object ManagePlus : AccountIntent
    data object SignIn : AccountIntent
    data class EmailTyped(val email: String) : AccountIntent
    data class CodeTyped(val code: String) : AccountIntent

    /** Sends the code the first time, and signs in once it is typed. */
    data object Continue : AccountIntent
    data object SendNewCode : AccountIntent
    data object CloseSignIn : AccountIntent
    data object SignOut : AccountIntent
}

sealed interface AccountEffect {
    /** Open this page in the person's browser. */
    data class OpenPage(val url: String) : AccountEffect

    /** The payment arrived: bring the window back to the front. */
    data object Paid : AccountEffect
}
