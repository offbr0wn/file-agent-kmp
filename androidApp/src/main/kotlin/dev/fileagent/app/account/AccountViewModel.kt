package dev.fileagent.app.account

import android.app.Activity
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.fileagent.app.AppGraph
import dev.fileagent.app.BuildConfig
import dev.fileagent.app.mvi.MviViewModel
import kotlinx.coroutines.launch

/** Sign-in, Plus and top-ups, "Delete my data", and cloud backup. */
class AccountViewModel(
    private val repo: AccountRepository,
    private val backup: ChatBackup,
    private val store: Store,
    private val google: GoogleAccounts,
    /** Chats came back from the cloud: reload the list. */
    private val onChatsRestored: () -> Unit,
    usesEmailSignIn: Boolean,
) : MviViewModel<AccountState, AccountIntent, AccountEffect>(
    AccountState(usesEmailSignIn = usesEmailSignIn, storeManagesPlus = store.manageUrl() != null),
) {
    private val api get() = repo.api

    /** What the person tapped before sign-in got in the way, so the payment carries on after. */
    private var pendingBuy: Product? = null

    init {
        viewModelScope.launch { repo.hosted.collect { h -> setState { copy(hosted = h) } } }
        viewModelScope.launch { repo.notices.collect { n -> setState { copy(usageSheet = n.usageSheet, payNote = n.payNote) } } }
        viewModelScope.launch { backup.state.collect { b -> setState { copy(backup = b) } } }
        viewModelScope.launch { store.prices.collect { p -> setState { copy(prices = p) } } }
        refresh()
    }

    override fun onIntent(intent: AccountIntent) {
        when (intent) {
            is AccountIntent.Refresh -> refresh(intent.create)
            AccountIntent.SyncStore -> syncStore()
            AccountIntent.OpenUsage -> repo.openUsage()
            AccountIntent.CloseUsage -> repo.closeUsage()
            is AccountIntent.AskSignIn -> askSignIn(intent.reason)
            AccountIntent.CloseSignIn -> closeSignIn()
            is AccountIntent.EmailStart -> emailStart(intent.email)
            is AccountIntent.EmailVerify -> emailVerify(intent.code)
            AccountIntent.SignInWithGoogle -> signInWithGoogle()
            AccountIntent.SignOut -> sendEffect(AccountEffect.WithActivity { signOut(it) })
            AccountIntent.DeleteMyData -> deleteMyData()
            is AccountIntent.Buy -> buy(intent.product)
            AccountIntent.ManageSubscription -> manageSubscription()
            AccountIntent.BackupOn ->
                if (!current.hosted.signedIn) askSignIn(SignInReason.Backup) else viewModelScope.launch { backup.turnOn() }
            AccountIntent.BackupNow -> viewModelScope.launch { backup.sync(manual = true) }
            is AccountIntent.BackupOff -> viewModelScope.launch { backup.turnOff(intent.deleteCloud) }
            AccountIntent.BackupRestore ->
                if (!current.hosted.signedIn) {
                    askSignIn(SignInReason.Restore)
                } else {
                    viewModelScope.launch { if (backup.restore() != null) onChatsRestored() }
                }
            AccountIntent.CopyAccountKey -> sendEffect(AccountEffect.CopyAccountKey(api.token))
            is AccountIntent.RestoreKey -> if (keyLooksRight(intent.key)) restoreKey(intent.key.trim())
        }
    }

    private fun refresh(create: Boolean = false) {
        viewModelScope.launch { repo.refresh(create) }
    }

    private fun syncStore() = store.sync { note ->
        if (note != null) repo.setPayNote(note)
        refresh()
    }

    private fun askSignIn(reason: SignInReason) = setState { copy(signInFor = reason, signInError = null) }

    private fun closeSignIn() {
        pendingBuy = null
        setState { copy(signInFor = null, signInError = null, codeSentTo = null) }
    }

    private fun emailStart(email: String) {
        if (current.signingIn) return
        setState { copy(signingIn = true, signInError = null) }
        viewModelScope.launch {
            val r = runCatching { api.emailStart(email) }
            setState {
                copy(
                    signingIn = false,
                    signInError = r.exceptionOrNull()?.message,
                    codeSentTo = if (r.isSuccess) email.trim() else codeSentTo,
                )
            }
        }
    }

    private fun emailVerify(code: String) {
        val email = current.codeSentTo ?: return
        if (current.signingIn) return
        setState { copy(signingIn = true, signInError = null) }
        viewModelScope.launch {
            val r = runCatching { api.emailVerify(email, code) }
            setState { copy(signingIn = false, signInError = r.exceptionOrNull()?.message) }
            if (r.isSuccess) afterSignIn(activity = null)
        }
    }

    private fun signInWithGoogle() {
        if (current.signingIn) return
        setState { copy(signingIn = true, signInError = null) }
        sendEffect(
            AccountEffect.WithActivity { activity ->
                val r = runCatching {
                    val picked = google.pick(activity) ?: return@runCatching false
                    api.signInWithGoogle(picked.first, picked.second)
                    true
                }
                setState { copy(signingIn = false, signInError = r.exceptionOrNull()?.message) }
                if (r.getOrNull() == true) afterSignIn(activity)
            },
        )
    }

    /**
     * After either kind of sign-in: reload the account, bring back a backup, finish purchases.
     * With an [activity] (Google sign-in), carries on with Get Plus or Top up.
     */
    private suspend fun afterSignIn(activity: Activity?) {
        val buying = pendingBuy
        closeSignIn()
        refresh()
        if (backup.restore(quiet = true) != null) onChatsRestored()
        syncStore()
        // Carry on with Get Plus or Top up, unless the account already has Plus.
        if (buying != null && activity != null) {
            val fresh = repo.fresh() ?: return
            if (fresh.signedIn && !(buying == Product.Plus && fresh.plan == HostedPlan.Plus)) buyWith(activity, buying)
        }
    }

    private suspend fun signOut(activity: Activity) {
        backup.turnOff(deleteCloud = false)
        backup.forget()
        api.signOut()
        google.forget(activity)
        repo.reset()
        repo.refresh(create = true)
    }

    private fun deleteMyData() {
        viewModelScope.launch {
            val r = runCatching { api.deleteEverything() }
            if (r.isSuccess) {
                backup.forget()
                runCatching { api.ensure() }
                repo.reset()
            }
            setState { copy(deleted = DeleteResult(r.isSuccess, r.exceptionOrNull()?.message)) }
        }
    }

    /**
     * Switches to the account [key] belongs to. A key that no longer works changes nothing, so a wrong
     * paste never costs the person the account they have.
     */
    private fun restoreKey(key: String) {
        if (key == api.token) return refresh()
        viewModelScope.launch {
            runCatching { api.checkKey(key) }.onFailure { e ->
                repo.setPayNote(e.message)
                return@launch
            }
            // This phone's backup settings (its encryption key, what's uploaded) belong to the old account.
            backup.turnOff(deleteCloud = false)
            backup.forget()
            api.setToken(key)
            repo.setPayNote(null)
            repo.refresh()
            if (backup.restore(quiet = true) != null) onChatsRestored()
        }
    }

    private fun buy(product: Product) {
        // Purchases belong to a Google-linked account, so they're never lost with a phone.
        if (!current.hosted.signedIn) {
            pendingBuy = product
            askSignIn(if (product == Product.Plus) SignInReason.Plus else SignInReason.TopUp)
            return
        }
        sendEffect(AccountEffect.WithActivity { buyWith(it, product) })
    }

    private suspend fun buyWith(activity: Activity, product: Product) {
        repo.setPayNote(store.buy(activity, product, current.hosted))
    }

    private fun manageSubscription() {
        // Plus bought in Google Play is changed or cancelled there, not on Stripe's page.
        if (!current.hosted.canManage) {
            store.manageUrl()?.let { sendEffect(AccountEffect.OpenUrl(it)) } ?: repo.openUsage()
            return
        }
        viewModelScope.launch {
            runCatching { api.stripePortal() }
                .onSuccess { url -> sendEffect(AccountEffect.OpenUrl(url)) }
                .onFailure { e -> repo.setPayNote(e.message) }
        }
    }

    companion object {
        /** Whether [key] looks like an account key (the screen says so when it doesn't). */
        fun keyLooksRight(key: String): Boolean {
            val k = key.trim()
            return k.startsWith("fa_") && k.length >= 40
        }

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val graph = AppGraph.get(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]!!)
                AccountViewModel(
                    graph.accountRepository,
                    CloudChatBackup(graph.backup),
                    graph.store,
                    CredentialGoogleAccounts,
                    onChatsRestored = { graph.runner.reloadChats() },
                    usesEmailSignIn = BuildConfig.STORE == "github",
                )
            }
        }
    }
}
