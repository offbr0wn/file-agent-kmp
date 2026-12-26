package dev.fileagent.desktop.ai

import dev.fileagent.app.data.SavedValues
import io.ktor.client.HttpClient
import io.ktor.client.plugins.timeout
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentLength
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Why the AI for this computer isn't here. */
enum class LocalProblem { NoRoom, Stopped }

/** How far the AI for this computer is. */
data class LocalModelState(
    val ready: Boolean = false,
    val downloading: Boolean = false,
    val done: Long = 0,
    val total: Long = USUAL_SIZE,
    val problem: LocalProblem? = null,
) {
    val part: Float get() = if (total > 0) done.toFloat() / total else 0f
    val percent: Int get() = (part * 100).toInt()

    companion object {
        private const val USUAL_SIZE = 2_481_831_936

        /** Room to leave free: the AI also keeps a few hundred MB of prepared files. */
        const val SPARE = 1_000_000_000L
    }
}

/** The free AI that runs on this computer: getting it, and whether it is there. */
interface LocalModel {
    /** False on a computer it doesn't run on, such as a Mac with an Intel chip. */
    val fits: Boolean
    val state: StateFlow<LocalModelState>

    fun start()

    /** Stops the download and clears away what came in. */
    suspend fun stop()
}

/**
 * Downloads Google's Gemma once, about 2.5 GB. It carries on where it was after a lost connection,
 * and after the app was closed.
 */
class DownloadedModel(
    private val http: HttpClient,
    private val folder: File,
    private val saved: SavedValues,
    override val fits: Boolean,
    io: CoroutineDispatcher,
    private val address: String = ADDRESS,
    private val pauseMs: Long = 5_000,
) : LocalModel {
    val file = File(folder, address.substringAfterLast('/'))
    private val coming = File(folder, "${file.name}.part")
    private val scope = CoroutineScope(SupervisorJob() + io)
    private var job: Job? = null

    private val _state = MutableStateFlow(LocalModelState(ready = isWhole()))
    override val state: StateFlow<LocalModelState> = _state.asStateFlow()

    init {
        if (fits && !state.value.ready && saved.get(WANTED) != null) start()
    }

    private fun isWhole() = file.isFile && file.length() == saved.get(SIZE)?.toLongOrNull()

    @Synchronized
    override fun start() {
        // Not job.isActive: a try that gave up is still ending when the state says so, and asking again then did nothing.
        if (!fits || state.value.ready || state.value.downloading) return
        saved.put(WANTED to "yes")
        _state.update { LocalModelState(downloading = true, done = coming.length(), total = maxOf(it.total, coming.length())) }
        job = scope.launch { download() }
    }

    override suspend fun stop() {
        job?.cancelAndJoin()
        if (state.value.ready) return
        saved.put(WANTED to null, TAG to null)
        coming.delete()
        _state.value = LocalModelState()
    }

    private suspend fun download() {
        folder.mkdirs()
        var left = TRIES
        var before = coming.length()
        while (true) {
            val problem = try {
                fetch()
                return finish()
            } catch (_: NoRoom) {
                LocalProblem.NoRoom
            } catch (_: IOException) {
                // Anything that came in since the last try means the connection is fine again.
                if (coming.length() > before) left = TRIES
                before = coming.length()
                if (left-- > 0) null else LocalProblem.Stopped
            }
            if (problem != null) {
                // Asked for again by hand: it then goes on from here.
                saved.put(WANTED to null)
                _state.update { it.copy(downloading = false, problem = problem) }
                return
            }
            delay(pauseMs)
        }
    }

    private suspend fun fetch() {
        val have = coming.length()
        // All here, but it couldn't be put in place last time: a virus scanner had it open, or the app closed.
        if (have > 0 && have == saved.get(SIZE)?.toLongOrNull()) return
        http.prepareGet(address) {
            // The app's usual limit is for a chat answer. This takes as long as it takes, unless it goes quiet.
            timeout {
                requestTimeoutMillis = Long.MAX_VALUE
                socketTimeoutMillis = QUIET_MS
            }
            if (have > 0) {
                header(HttpHeaders.Range, "bytes=$have-")
                // If the file changed since, it comes whole instead of as the rest of the old one.
                saved.get(TAG)?.let { header(HttpHeaders.IfRange, it) }
            }
        }.execute { answer ->
            when (answer.status) {
                HttpStatusCode.OK -> write(answer, 0)
                HttpStatusCode.PartialContent -> write(answer, have)
                else -> {
                    // More came in than there is: what's here is no good.
                    if (answer.status == HttpStatusCode.RequestedRangeNotSatisfiable) coming.delete()
                    throw IOException("The download answered ${answer.status.value}")
                }
            }
        }
    }

    private suspend fun write(answer: HttpResponse, from: Long) {
        val total = from + (answer.contentLength() ?: throw IOException("The download has no size"))
        if (folder.usableSpace < total - from + LocalModelState.SPARE) throw NoRoom()
        saved.put(TAG to answer.headers[HttpHeaders.ETag]?.takeUnless { it.startsWith("W/") }, SIZE to total.toString())
        var done = from
        _state.update { it.copy(done = done, total = total) }
        FileOutputStream(coming, from > 0).use { out ->
            val body = answer.bodyAsChannel()
            val buffer = ByteArray(1 shl 17)
            while (true) {
                val read = body.readAvailable(buffer)
                if (read < 0) break
                out.write(buffer, 0, read)
                // The bar moves by a thousandth at a time, not for every piece.
                val shown = done * STEPS / total
                done += read
                if (done * STEPS / total != shown) _state.update { it.copy(done = done) }
            }
        }
        if (done != total) throw IOException("The download ended early")
    }

    private fun finish() {
        Files.move(coming.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        saved.put(WANTED to null, TAG to null)
        _state.update { LocalModelState(ready = true, done = it.total, total = it.total) }
    }

    private class NoRoom : Exception()

    private companion object {
        const val ADDRESS = "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it.litertlm"

        /** The person asked for it and it isn't all here yet. */
        const val WANTED = "local_model_wanted"
        const val SIZE = "local_model_size"
        const val TAG = "local_model_tag"
        const val TRIES = 24
        const val QUIET_MS = 60_000L
        const val STEPS = 1000
    }
}
