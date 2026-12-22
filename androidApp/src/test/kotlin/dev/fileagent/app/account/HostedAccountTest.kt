package dev.fileagent.app.account

import android.content.Context
import dev.fileagent.app.data.PrefsValues
import dev.fileagent.app.data.Vault
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class HostedAccountTest {
    private val prefs = RuntimeEnvironment.getApplication().getSharedPreferences("hosted", Context.MODE_PRIVATE)

    /** Answers each request with a status and a body. */
    private var server: (Request) -> Pair<Int, String> = { 500 to "" }

    private val hosted = HostedAccount(
        HttpClient(OkHttp) {
            engine {
                addInterceptor { chain ->
                    val (code, body) = server(chain.request())
                    Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("-")
                        .body(body.toResponseBody("application/json".toMediaType())).build()
                }
            }
        },
        PrefsValues(prefs),
        Vault,
    )

    private fun key(r: Request) = r.header("authorization")?.removePrefix("Bearer ")

    @Test fun `signing in while the balance loads keeps the new key`() = runBlocking {
        hosted.setToken("fa_old")
        val made = mutableListOf<String>()
        server = { r ->
            when {
                r.url.encodedPath == "/v1/register" -> 200 to """{"token":"fa_spare"}""".also { made += it }
                // Sign-in finishes while this waits: the server has dropped the old key by the time it answers.
                key(r) == "fa_old" -> {
                    hosted.setToken("fa_signed_in")
                    401 to "{}"
                }
                else -> 200 to """{"signed_in":${key(r) == "fa_signed_in"}}"""
            }
        }
        assertTrue(hosted.refresh().signedIn)
        assertEquals("fa_signed_in", hosted.token)
        assertEquals(emptyList<String>(), made)
    }

    @Test fun `a key the server forgot is still replaced by a fresh account`() = runBlocking {
        hosted.setToken("fa_old")
        server = { r ->
            when {
                r.url.encodedPath == "/v1/register" -> 200 to """{"token":"fa_fresh"}"""
                key(r) == "fa_old" -> 401 to "{}"
                else -> 200 to "{}"
            }
        }
        assertTrue(hosted.refresh().signedUp)
        assertEquals("fa_fresh", hosted.token)
    }

    @Test fun `switching to another account's key drops the old email`() = runBlocking {
        hosted.setToken("fa_a")
        server = { 200 to """{"signed_in":true}""" }
        hosted.signInWithGoogle("id", "a@example.com")
        assertEquals("a@example.com", hosted.refresh().email)
        hosted.setToken("fa_b")
        assertEquals("", hosted.refresh().email)
    }

    @Test fun `a key the server doesn't know is refused`() = runBlocking {
        server = { 401 to "{}" }
        assertTrue(runCatching { hosted.checkKey("fa_gone") }.isFailure)
        server = { 200 to "{}" }
        assertTrue(runCatching { hosted.checkKey("fa_good") }.isSuccess)
    }
}
