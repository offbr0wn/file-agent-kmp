package dev.fileagent.app.ai

import android.content.Context
import dev.fileagent.app.Provider
import dev.fileagent.app.data.PrefsValues
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class ModelCatalogTest {
    private val prefs = RuntimeEnvironment.getApplication().getSharedPreferences("models", Context.MODE_PRIVATE)

    /** The model ids the app offers when [p]'s server answers [body]. */
    private fun offered(p: Provider, body: String): List<String>? = runBlocking {
        val http = HttpClient(OkHttp) {
            engine {
                addInterceptor { chain ->
                    Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                        .body(body.toResponseBody("application/json".toMediaType())).build()
                }
            }
        }
        ModelCatalog(http, PrefsValues(prefs)) { "https://ai.example/v1" }.refresh(p, "a-key")?.map { it.id }
    }

    @Test fun `instruct models are chat models everywhere but OpenAI`() {
        val llama = "meta-llama/Llama-3.3-70B-Instruct-Turbo"
        val list = """{"data":[{"id":"$llama"},{"id":"BAAI/bge-large-embed"},{"id":"moonshotai/kimi-k2-instruct"}]}"""
        assertEquals(listOf(llama, "moonshotai/kimi-k2-instruct"), offered(Provider.Custom, list))
        assertEquals(listOf(llama, "moonshotai/kimi-k2-instruct"), offered(Provider.Groq, list))
        assertEquals(listOf("gpt-5.5"), offered(Provider.OpenAI, """{"data":[{"id":"gpt-3.5-turbo-instruct"},{"id":"gpt-5.5"}]}"""))
    }

    @Test fun `a server that sends a bare list works too`() {
        assertEquals(listOf("some/chat-model"), offered(Provider.Custom, """[{"id":"some/chat-model","type":"chat"}]"""))
    }
}
