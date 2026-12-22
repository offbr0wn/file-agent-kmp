package dev.fileagent.app.account

import dev.fileagent.app.data.Vault
import android.content.SharedPreferences
import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.content.TextContent
import io.ktor.http.ContentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** The hosted AI plan. [key] is what the server sends; anything else counts as free. */
enum class HostedPlan(val key: String) {
    Free("free"),
    Plus("plus"),
    ;

    companion object {
        fun from(key: String?) = entries.firstOrNull { it.key == key } ?: Free
    }
}

/** What the File Agent AI server says about this person's account. */
data class HostedState(
    val signedUp: Boolean = false,
    /** Signed in with Google: needed for Plus, top-ups and cloud backup. */
    val signedIn: Boolean = false,
    /** The Google email, kept on this phone only to show who is signed in. */
    val email: String = "",
    val loading: Boolean = false,
    val plan: HostedPlan = HostedPlan.Free,
    val planUntil: Long = 0,
    val monthlyLeft: Int = 0,
    val packLeft: Int = 0,
    val planMessages: Int = 1000,
    val packMessages: Int = 500,
    val planLink: String = "",
    val packLink: String = "",
    /** The server can take payments inside the app (Stripe payment sheet). */
    val inAppPay: Boolean = false,
    /** A Stripe subscription exists, so "Manage Plus" can open Stripe's page to change card or cancel. */
    val canManage: Boolean = false,
    val error: String? = null,
) {
    val left: Int get() = monthlyLeft + packLeft
}

/**
 * The paid File Agent AI. Each install gets a private account on our server (no email).
 * The account key is kept locked on the phone and can be copied out as a backup.
 */
class HostedAccount(private val http: HttpClient, private val prefs: SharedPreferences) {

    val token: String get() = Vault.open(prefs.getString(KEY, "") ?: "").ifBlank { sessionToken }

    /**
     * The account key when this phone couldn't lock it for saving. It is never written to disk
     * as plain text: it lasts until the app closes, and paid plans come back by signing in again.
     */
    @Volatile private var sessionToken = ""

    @Synchronized
    fun setToken(t: String) {
        val plain = t.trim()
        // Another account's key: the email shown and the last purchase belong to the old one.
        if (plain != token) prefs.edit().remove(EMAIL_KEY).remove(PLAY_KEY).apply()
        val sealed = Vault.seal(plain)
        sessionToken = if (sealed == null) plain else ""
        if (sealed == null) prefs.edit().remove(KEY).apply() else prefs.edit().putString(KEY, sealed).apply()
    }

    /** Makes the private account the first time it is needed. */
    suspend fun ensure(): String = withContext(Dispatchers.IO) {
        token.takeIf { it.isNotBlank() }?.let { return@withContext it }
        val res = http.post("$SERVER/v1/register")
        val text = res.bodyAsText()
        if (!res.status.isSuccess()) error(message(text) ?: "Couldn't set up File Agent AI. Try again.")
        JSONObject(text).getString("token").also { setToken(it) }
    }

    suspend fun refresh(): HostedState = refresh(retry = true)

    private suspend fun refresh(retry: Boolean): HostedState = withContext(Dispatchers.IO) {
        val t = token
        if (t.isBlank()) return@withContext HostedState()
        val res = http.get("$SERVER/v1/account") { header("authorization", "Bearer $t") }
        val text = res.bodyAsText()
        if (res.status.value == 401) {
            // The server no longer knows this key (deleted on the web page, or a stale key).
            // Keeping it would make every sign-in fail with "Sign in again", so start afresh.
            // Unless signing in swapped the key while this was being asked: the new key is good.
            val forgot = forgetKey(t)
            if (!retry) return@withContext HostedState()
            if (forgot) ensure()
            return@withContext refresh(retry = false)
        }
        if (!res.status.isSuccess()) error(message(text) ?: "Can't reach File Agent AI")
        val o = JSONObject(text)
        HostedState(
            signedUp = true,
            signedIn = o.optBoolean("signed_in"),
            email = prefs.getString(EMAIL_KEY, "") ?: "",
            plan = HostedPlan.from(o.optString("plan")),
            planUntil = o.optLong("plan_until"),
            monthlyLeft = o.optInt("monthly_left"),
            packLeft = o.optInt("pack_left"),
            planMessages = o.optInt("plan_messages", 1000),
            packMessages = o.optInt("pack_messages", 500),
            planLink = o.optString("plan_link"),
            packLink = o.optString("pack_link"),
            inAppPay = o.optBoolean("in_app_pay"),
            canManage = o.optBoolean("can_manage"),
        )
    }

    /**
     * Links this phone to a Google account (or switches to the one already linked on another
     * phone). The server keeps only a hash of the Google ID; the email stays on this phone.
     */
    suspend fun signInWithGoogle(idToken: String, email: String) = withContext(Dispatchers.IO) {
        val t = ensure()
        val res = http.post("$SERVER/v1/auth/google") {
            header("authorization", "Bearer $t")
            setBody(TextContent(JSONObject().put("id_token", idToken).toString(), ContentType.Application.Json))
        }
        val text = res.bodyAsText()
        if (!res.status.isSuccess()) error(message(text) ?: "Google sign-in didn't work. Try again.")
        JSONObject(text).optString("token").takeIf { it.startsWith("fa_") }?.let { setToken(it) }
        prefs.edit().putString(EMAIL_KEY, email).apply()
    }

    /** Emails a 6-digit sign-in code (GitHub version). The server keeps only a hash of the email. */
    suspend fun emailStart(email: String) = withContext(Dispatchers.IO) {
        val res = http.post("$SERVER/v1/auth/email/start") {
            setBody(TextContent(JSONObject().put("email", email.trim()).toString(), ContentType.Application.Json))
        }
        if (!res.status.isSuccess()) error(message(res.bodyAsText()) ?: "Couldn't send a code. Try again.")
    }

    /** Signs in with the emailed code. */
    suspend fun emailVerify(email: String, code: String) = withContext(Dispatchers.IO) {
        val t = ensure()
        val res = http.post("$SERVER/v1/auth/email/verify") {
            header("authorization", "Bearer $t")
            setBody(TextContent(JSONObject().put("email", email.trim()).put("code", code.trim()).toString(), ContentType.Application.Json))
        }
        val text = res.bodyAsText()
        if (!res.status.isSuccess()) error(message(text) ?: "That code didn't work. Try again.")
        JSONObject(text).optString("token").takeIf { it.startsWith("fa_") }?.let { setToken(it) }
        prefs.edit().putString(EMAIL_KEY, email.trim().lowercase()).apply()
    }

    /** Checks that the server knows [key], before it takes the place of the one in use. Throws if not. */
    suspend fun checkKey(key: String) = withContext(Dispatchers.IO) {
        val res = http.get("$SERVER/v1/account") { header("authorization", "Bearer ${key.trim()}") }
        if (res.status.value == 401) error("That account key doesn't work any more.")
        if (!res.status.isSuccess()) error(message(res.bodyAsText()) ?: "Can't reach File Agent AI")
    }

    /**
     * Drops [refused], a key the server no longer accepts, so a fresh private account can be made.
     * False when another key is in use by now, which stays.
     */
    @Synchronized
    private fun forgetKey(refused: String): Boolean {
        if (token != refused) return false
        sessionToken = ""
        prefs.edit().remove(KEY).remove(EMAIL_KEY).remove(PLAY_KEY).apply()
        return true
    }

    /** Signs this phone out. The account, Plus and backup stay for when you sign in again. */
    suspend fun signOut() = withContext(Dispatchers.IO) {
        val t = token
        if (t.isNotBlank()) runCatching { http.post("$SERVER/v1/auth/signout") { header("authorization", "Bearer $t") } }
        sessionToken = ""
        prefs.edit().remove(KEY).remove(EMAIL_KEY).remove(PLAY_KEY).apply()
    }

    /** "Delete my data": removes the account, messages left and cloud backup from the server. */
    suspend fun deleteEverything() = withContext(Dispatchers.IO) {
        val t = token
        if (t.isNotBlank()) {
            val res = http.delete("$SERVER/v1/account") { header("authorization", "Bearer $t") }
            if (!res.status.isSuccess() && res.status.value != 401) error("Couldn't delete. Check your connection.")
        }
        sessionToken = ""
        prefs.edit().remove(KEY).remove(PLAY_KEY).remove(EMAIL_KEY).apply()
    }

    /**
     * A tag for this account that Google Play keeps with each purchase. It is the same hash our
     * server stores, so the key itself never leaves the phone.
     */
    fun accountTag(): String {
        val d = java.security.MessageDigest.getInstance("SHA-256").digest(token.toByteArray())
        return d.joinToString("") { "%02x".format(it) }
    }

    /** The Plus purchase this phone last had confirmed, so it isn't checked again on every start. */
    var lastPlayToken: String
        get() = prefs.getString(PLAY_KEY, "") ?: ""
        set(v) = prefs.edit().putString(PLAY_KEY, v).apply()

    /** Sends a Google Play purchase to our server, which checks it with Google and adds the messages. */
    suspend fun verifyPlay(purchaseToken: String, productId: String, kind: String) = withContext(Dispatchers.IO) {
        val t = ensure()
        val body = JSONObject().put("token", purchaseToken).put("product", productId).put("kind", kind).toString()
        val res = http.post("$SERVER/v1/play/verify") {
            header("authorization", "Bearer $t")
            setBody(TextContent(body, ContentType.Application.Json))
        }
        val text = res.bodyAsText()
        if (!res.status.isSuccess()) error(message(text) ?: "Couldn't confirm the purchase")
    }

    /** Starts an in-app Stripe payment. Returns the one-time client secret and Stripe's public key. */
    suspend fun stripePay(product: String): Pair<String, String> = withContext(Dispatchers.IO) {
        val t = ensure()
        val res = http.post("$SERVER/v1/stripe/pay") {
            header("authorization", "Bearer $t")
            setBody(TextContent(JSONObject().put("product", product).toString(), ContentType.Application.Json))
        }
        val text = res.bodyAsText()
        if (!res.status.isSuccess()) error(message(text) ?: "Couldn't start the payment. Try again.")
        val o = JSONObject(text)
        o.getString("client_secret") to o.getString("publishable_key")
    }

    /** Reports a bad AI reply (Play's AI content rule). No account needed. */
    suspend fun report(reply: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            http.post("$SERVER/v1/report") {
                setBody(TextContent(JSONObject().put("reply", reply.take(4000)).toString(), ContentType.Application.Json))
            }.status.isSuccess()
        }.getOrDefault(false)
    }

    /** A Stripe page to change card or cancel Plus. */
    suspend fun stripePortal(): String = withContext(Dispatchers.IO) {
        val res = http.post("$SERVER/v1/stripe/portal") { header("authorization", "Bearer $token") }
        val text = res.bodyAsText()
        if (!res.status.isSuccess()) error(message(text) ?: "Couldn't open the subscription page.")
        JSONObject(text).getString("url")
    }

    private fun message(text: String): String? = runCatching { JSONObject(text).getJSONObject("error").getString("message") }.getOrNull()

    companion object {
        /** The File Agent AI server (Cloudflare Worker). */
        const val SERVER = "https://file-agent.shashank201011.workers.dev"
        private const val KEY = "hosted_token"
        private const val PLAY_KEY = "play_plus_token"
        private const val EMAIL_KEY = "google_email"
    }
}
