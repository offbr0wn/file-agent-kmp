package dev.fileagent.desktop.ai

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import dev.fileagent.app.data.SavedValues
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/** The big download against a real server on this computer that can lose the connection. */
class DownloadedModelTest {
    @get:Rule val tmp = TemporaryFolder()

    private class Values : SavedValues {
        val all = ConcurrentHashMap<String, String>()
        override fun get(name: String): String? = all[name]
        override fun put(vararg values: Pair<String, String?>) =
            values.forEach { (name, value) -> if (value == null) all.remove(name) else all[name] = value }
    }

    private val model = Random(1).nextBytes(3_000_000)
    private val asked = CopyOnWriteArrayList<String>()
    private val saved = Values()
    private val http = HttpClient(OkHttp) { install(HttpTimeout) }
    private val threads = Executors.newCachedThreadPool()
    private lateinit var server: HttpServer

    /** What the server does with each request, in order. Then it answers properly. */
    private val trouble = ArrayDeque<(HttpExchange) -> Unit>()

    @Before
    fun setUp() {
        server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        server.executor = threads
        server.createContext("/") { call ->
            asked += call.requestHeaders.getFirst("Range").orEmpty()
            val bad = synchronized(trouble) { trouble.removeFirstOrNull() }
            if (bad != null) bad(call) else call.use { send(it) }
        }
        server.start()
    }

    @After
    fun tearDown() {
        server.stop(0)
        threads.shutdownNow()
        http.close()
    }

    private fun send(call: HttpExchange, upTo: Int = model.size) {
        val from = call.requestHeaders.getFirst("Range")?.removePrefix("bytes=")?.removeSuffix("-")?.toInt() ?: 0
        call.responseHeaders["ETag"] = "\"one\""
        call.sendResponseHeaders(if (from > 0) 206 else 200, (model.size - from).toLong())
        call.responseBody.write(model, from, upTo - from)
        call.responseBody.flush()
    }

    /** Sends a third of the file and hangs up. */
    private fun lose(call: HttpExchange) {
        send(call, model.size / 3)
        runCatching { call.close() }
    }

    private fun download(fits: Boolean = true) = DownloadedModel(
        http,
        File(tmp.root, "ai"),
        saved,
        fits,
        Dispatchers.IO,
        "http://127.0.0.1:${server.address.port}/model.litertlm",
        pauseMs = 5,
    )

    private fun DownloadedModel.waitFor(done: (LocalModelState) -> Boolean) = runBlocking { withTimeout(10_000) { state.first(done) } }

    @Test
    fun comesOnceAndIsStillThereNextTime() {
        val first = download()
        assertFalse(first.state.value.ready)
        first.start()
        first.waitFor { it.ready }
        assertArrayEquals(model, first.file.readBytes())
        assertEquals(listOf(first.file.name), first.file.parentFile.list()!!.toList())
        assertTrue(download().state.value.ready)
        assertEquals(1, asked.size)
    }

    @Test
    fun goesOnFromWhereTheConnectionWasLost() {
        trouble += ::lose
        val coming = download().apply { start() }
        coming.waitFor { it.ready }
        assertArrayEquals(model, coming.file.readBytes())
        assertEquals("", asked.first())
        assertTrue("asked for the rest: $asked", asked.last().startsWith("bytes="))
    }

    @Test
    fun goesOnByItselfAfterTheAppWasClosed() {
        val part = File(tmp.root, "ai/model.litertlm.part")
        part.parentFile.mkdirs()
        part.writeBytes(model.copyOf(1000))
        saved.put("local_model_wanted" to "yes", "local_model_tag" to "\"one\"")
        val coming = download()
        coming.waitFor { it.ready }
        assertArrayEquals(model, coming.file.readBytes())
        assertEquals(listOf("bytes=1000-"), asked.toList())
    }

    @Test
    fun stopLeavesNothingBehind() {
        val waiting = CountDownLatch(1)
        trouble += { call ->
            send(call, model.size / 3)
            waiting.await(10, TimeUnit.SECONDS)
        }
        val coming = download().apply { start() }
        coming.waitFor { it.done > 0 }
        runBlocking { withTimeout(5_000) { coming.stop() } }
        waiting.countDown()
        assertEquals(LocalModelState(), coming.state.value)
        assertTrue(coming.file.parentFile.list()!!.isEmpty())
        assertFalse(download().state.value.downloading)
    }

    @Test
    fun saysSoWhenTheServerNeverAnswers() {
        repeat(40) { trouble += { call -> call.sendResponseHeaders(503, -1).also { call.close() } } }
        val coming = download().apply { start() }
        assertEquals(LocalProblem.Stopped, coming.waitFor { it.problem != null }.problem)
        synchronized(trouble) { trouble.clear() }
        coming.start()
        coming.waitFor { it.ready }
    }

    @Test
    fun neverStartsWhereItCannotRun() {
        val coming = download(fits = false).apply { start() }
        assertEquals(LocalModelState(), coming.state.value)
        assertTrue(asked.isEmpty())
    }
}
