package dev.fileagent.app.viewer

import android.media.MediaDataSource
import dev.fileagent.app.data.NasMediaSource
import dev.fileagent.fs.PlacesFileSystem
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File

/** Where the viewer gets files from. Calls block: run them off the main thread. */
interface ViewerRepository {
    /** The file itself when it is on the phone, else null (a NAS file). */
    fun localFile(path: String): File?

    /**
     * Copies a NAS file into the cache (one at a time) and returns the copy.
     * [onProgress] gets 0..100 as it loads. Stops when the caller is cancelled.
     */
    suspend fun download(path: String, onProgress: (Int) -> Unit): File

    /** A stream for playing a NAS file without copying it. */
    fun mediaSource(path: String): MediaDataSource?
}

class PlacesViewerRepository(
    private val fs: () -> PlacesFileSystem,
    private val localFileFor: (String) -> File?,
    private val cacheDir: File,
) : ViewerRepository {
    override fun localFile(path: String): File? = localFileFor(path)?.takeIf { it.isFile }

    override suspend fun download(path: String, onProgress: (Int) -> Unit): File {
        val fs = fs()
        val total = fs.info(path)?.sizeBytes ?: error("File not found")
        require(total <= MAX_BYTES) { "Too big to show here" }
        val dir = File(cacheDir, "view").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() } // one cached file at a time
        val out = File(dir, path.substringAfterLast('/'))
        fs.openIn(path).use { input ->
            out.outputStream().use { o ->
                val buf = ByteArray(256 * 1024)
                var done = 0L
                var shown = -1
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val n = input.read(buf)
                    if (n < 0) break
                    o.write(buf, 0, n)
                    done += n
                    val pct = if (total > 0) (done * 100 / total).toInt() else 0
                    if (pct != shown) {
                        shown = pct
                        onProgress(pct)
                    }
                }
            }
        }
        return out
    }

    override fun mediaSource(path: String): MediaDataSource? = fs().openRandom(path)?.let { NasMediaSource(it) }

    private companion object {
        const val MAX_BYTES = 300L * 1024 * 1024
    }
}
