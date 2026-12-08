package dev.fileagent.app.account

import dev.fileagent.app.HostedState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Account-wide notices any screen can raise: the plan and messages sheet, and a payment note. */
data class AccountNotices(
    /** The plan and messages sheet is open (Get Plus, top up). */
    val usageSheet: Boolean = false,
    /** A short message about a payment (pending, failed, thank you). */
    val payNote: String? = null,
)

/**
 * The File Agent AI account as the app sees it: plan and messages left, shared by the chat
 * (to stop when messages run out) and the account screens.
 */
class AccountRepository(val api: AccountApi) {
    private val _hosted = MutableStateFlow(HostedState())
    val hosted: StateFlow<HostedState> = _hosted.asStateFlow()

    private val _notices = MutableStateFlow(AccountNotices())
    val notices: StateFlow<AccountNotices> = _notices.asStateFlow()

    private val loads = Mutex()

    /**
     * Makes the private account if needed ([create]), then loads messages left. A refresh asked
     * for while one is running waits its turn instead of being dropped, so the state after
     * signing in is never overwritten by an older, signed-out answer.
     */
    suspend fun refresh(create: Boolean = false) = loads.withLock {
        if (!create && api.token.isBlank()) return@withLock
        _hosted.update { it.copy(loading = true, error = null) }
        val r = runCatching {
            if (create) api.ensure()
            api.load()
        }
        _hosted.update { h -> r.getOrElse { e -> h.copy(loading = false, error = e.message ?: "Can't reach File Agent AI") } }
    }

    /** Loads the account now. Null when it can't be reached. */
    suspend fun fresh(): HostedState? = runCatching { api.load() }.getOrNull()?.also { _hosted.value = it }

    /** Forgets the loaded account (after signing out or deleting it). */
    fun reset() {
        _hosted.value = HostedState()
    }

    fun openUsage(payNote: String? = null) = _notices.update { it.copy(usageSheet = true, payNote = payNote ?: it.payNote) }

    fun closeUsage() = _notices.update { it.copy(usageSheet = false) }

    fun setPayNote(note: String?) = _notices.update { it.copy(payNote = note) }
}
