package dev.fileagent.app.account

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
