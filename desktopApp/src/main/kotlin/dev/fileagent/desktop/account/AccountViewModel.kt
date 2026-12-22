package dev.fileagent.desktop.account

import androidx.lifecycle.viewModelScope
import dev.fileagent.app.account.AccountRepository
import dev.fileagent.app.account.HostedState
import dev.fileagent.app.account.Product
import dev.fileagent.app.mvi.MviViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The File Agent AI account: messages left, paying by card in the browser, and signing in by email. */
class AccountViewModel(private val account: AccountRepository) : MviViewModel<AccountState, AccountIntent, AccountEffect>(AccountState()) {
    private var waiting: Job? = null

    init {
        viewModelScope.launch { account.hosted.collect { setState { copy(hosted = it) } } }
        viewModelScope.launch { account.refresh() }
    }

    override fun onIntent(intent: AccountIntent) {
        when (intent) {
            AccountIntent.Refresh -> viewModelScope.launch { account.refresh() }
            is AccountIntent.Buy -> buy(intent.product)
            AccountIntent.OpenPageAgain -> current.paying?.let { sendEffect(AccountEffect.OpenPage(it.page)) }
            AccountIntent.StopWaiting -> {
                waiting?.cancel()
                setState { copy(paying = null) }
            }
            AccountIntent.ManagePlus -> open { account.api.stripePortal() }
            AccountIntent.SignIn -> setState { copy(signIn = SignIn()) }
            is AccountIntent.EmailTyped -> signIn { copy(email = intent.email, problem = null) }
            is AccountIntent.CodeTyped -> {
                signIn { copy(code = intent.code.filter(Char::isDigit).take(SignIn.CODE_LENGTH), problem = null) }
                if (current.signIn?.canSignIn == true) verify()
            }
            AccountIntent.Continue -> if (current.signIn?.sentTo == null) sendCode() else verify()
            AccountIntent.SendNewCode -> sendCode()
            AccountIntent.CloseSignIn -> if (current.signIn?.working != true) setState { copy(signIn = null) }
            AccountIntent.SignOut -> viewModelScope.launch {
                account.api.signOut()
                account.reset()
            }
        }
    }

    private fun signIn(change: SignIn.() -> SignIn) = setState { copy(signIn = signIn?.takeUnless { it.working }?.change() ?: signIn) }

    private fun sendCode() {
        val box = current.signIn?.takeIf { it.canSend } ?: return
        val email = box.email.trim()
        setState { copy(signIn = box.copy(working = true, problem = null)) }
        viewModelScope.launch {
            val sent = works { account.api.emailStart(email) }
            setState {
                copy(
                    signIn = box.copy(
                        sentTo = if (sent) email else box.sentTo,
                        code = "",
                        working = false,
                        problem = if (sent) null else SignInProblem.CouldNotSend,
                    ),
                )
            }
        }
    }

    private fun verify() {
        val box = current.signIn?.takeIf { it.canSignIn } ?: return
        setState { copy(signIn = box.copy(working = true, problem = null)) }
        viewModelScope.launch {
            if (!works { account.api.emailVerify(box.sentTo.orEmpty(), box.code) }) {
                setState { copy(signIn = box.copy(code = "", working = false, problem = SignInProblem.WrongCode)) }
                return@launch
            }
            account.refresh()
            setState { copy(signIn = null) }
            // They may have signed in to a Plus they already pay for, and must not pay twice.
            box.then?.takeUnless { it == Product.Plus && current.plus }?.let(::buy)
        }
    }

    private fun buy(product: Product) {
        if (current.opening || current.paying != null) return
        setState { copy(opening = true, payProblem = false) }
        viewModelScope.launch {
            // The payment page belongs to an account, so it is asked for fresh and only after signing in.
            val now = account.fresh() ?: account.hosted.value
            when {
                !now.signedIn -> setState { copy(opening = false, signIn = SignIn(then = product)) }
                product == Product.Plus && current.plus -> setState { copy(opening = false) }
                else -> pay(product, now)
            }
        }
    }

    private fun pay(product: Product, now: HostedState) {
        val page = if (product == Product.Plus) now.planLink else now.packLink
        if (!page.startsWith("https://")) return setState { copy(opening = false, payProblem = true) }
        setState { copy(opening = false, paying = Paying(product, page)) }
        sendEffect(AccountEffect.OpenPage(page))
        waiting?.cancel()
        waiting = viewModelScope.launch {
            repeat(CHECKS) {
                delay(CHECK_EVERY)
                val fresh = account.fresh() ?: return@repeat
                if (if (product == Product.Plus) fresh.plan != now.plan else fresh.packLeft > now.packLeft) {
                    setState { copy(paying = null) }
                    sendEffect(AccountEffect.Paid)
                    return@launch
                }
            }
            setState { copy(paying = null) }
        }
    }

    private fun open(page: suspend () -> String) {
        if (current.opening) return
        setState { copy(opening = true, payProblem = false) }
        viewModelScope.launch {
            var url = ""
            works { url = page() }
            val good = url.startsWith("https://")
            setState { copy(opening = false, payProblem = !good) }
            if (good) sendEffect(AccountEffect.OpenPage(url))
        }
    }

    private suspend fun works(call: suspend () -> Unit): Boolean = try {
        call()
        true
    } catch (stopped: CancellationException) {
        throw stopped
    } catch (_: Exception) {
        false
    }

    private companion object {
        /** Looks for the payment for half an hour, the time a card page may take someone. */
        const val CHECK_EVERY = 4_000L
        const val CHECKS = 450
    }
}
