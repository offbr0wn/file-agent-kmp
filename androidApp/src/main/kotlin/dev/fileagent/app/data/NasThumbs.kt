package dev.fileagent.app.data

import android.graphics.Bitmap
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.media.ThumbnailUtils
import android.util.Size
import dev.fileagent.app.MediaKind
import dev.fileagent.app.fileKind
import dev.fileagent.fs.PlacesFileSystem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.util.Collections

/**
 * Small pictures of photos and videos on a NAS, for file tiles. Making one means reading the file
 * over the Wi-Fi, so each is kept in [dir] (up to [maxBytes] in all) and only made again when the
 * file changes. Only asked for tiles on screen: scrolling past one cancels its download.
 */
class NasThumbs(
    private val fs: () -> PlacesFileSystem,
    private val isNas: (String) -> Boolean,
    private val dir: File,
    private val maxBytes: Long = 64L * 1024 * 1024,
    private val shrink: (File) -> Bitmap? = { ThumbnailUtils.createImageThumbnail(it, Size(PX, PX), null) },
) {
    /** Few at a time, so opening a folder or playing a video from the same NAS stays quick. */
    private val gate = Semaphore(3)

    /** Files that turned out to have no picture, so they aren't downloaded again on every scroll. */
    private val blank: MutableSet<String> = Collections.synchronizedSet(mutableSetOf())

    @Volatile
    private var bytesKept = -1L

    /** The small picture for the NAS file at [path]. Null for other files, or when it can't be read now. */
    suspend fun fileFor(path: String): File? {
        val kind = fileKind(path)
        if (kind != MediaKind.Image && kind != MediaKind.Video || !isNas(path)) return null
        return withContext(Dispatchers.IO) {
            try {
                gate.withPermit { find(path, kind) }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                null // NAS away, or the file went: the tile keeps its type icon
            }
        }
    }

    private suspend fun find(path: String, kind: MediaKind): File? {
        val fs = fs()
        val entry = fs.info(path)?.takeIf { !it.isDir && it.sizeBytes > 0 } ?: return null
        val key = hash("$path|${entry.sizeBytes}|${entry.modifiedMillis}")
        val kept = File(dir, key)
        if (kept.isFile) {
            kept.setLastModified(System.currentTimeMillis()) // the ones seen longest ago go first
            return kept
        }
        if (key in blank || kind == MediaKind.Image && entry.sizeBytes > MAX_PHOTO_BYTES) return null
        delay(SETTLE_MS) // a row flung past is cancelled here, before anything is downloaded
        val picture = if (kind == MediaKind.Video) frame(fs, path) else photo(fs, path)
        if (picture == null) {
            // A NAS that dropped out halfway also gives no picture: only give up on files it still has.
            if (fs.info(path) != null) blank += key
            return null
        }
        return keep(picture, kept)
    }

    private suspend fun photo(fs: PlacesFileSystem, path: String): Bitmap? {
        dir.mkdirs()
        // The ending stays: it tells Android how to read HEIC and camera raw files.
        val copy = File.createTempFile(TEMP, "." + path.substringAfterLast('.').lowercase(), dir)
        try {
            var early: Bitmap? = null
            fs.openIn(path).use { input ->
                copy.outputStream().use { out ->
                    val buf = ByteArray(256 * 1024)
                    var done = 0L
                    var checked = false
                    while (early == null) {
                        currentCoroutineContext().ensureActive()
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        if (!checked && done >= HEAD_BYTES) {
                            checked = true
                            early = cameraPreview(copy)
                        }
                    }
                }
            }
            return early ?: runCatching { shrink(copy) }.getOrNull()
        } finally {
            copy.delete()
        }
    }

    /** Camera photos carry a small preview at the start, so [head] can be enough without the rest. */
    private fun cameraPreview(head: File): Bitmap? = runCatching {
        if (head.extension in JPEG && ExifInterface(head.path).hasThumbnail()) shrink(head) else null
    }.getOrNull()

    /** A frame near the start of a video, reading only the parts it needs. */
    private fun frame(fs: PlacesFileSystem, path: String): Bitmap? {
        val source = fs.openRandom(path)?.let(::NasMediaSource) ?: return null
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(source)
            retriever.getScaledFrameAtTime(-1, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, PX, PX)
        } catch (e: RuntimeException) {
            null
        } finally {
            runCatching { retriever.release() }
            source.close()
        }
    }

    private fun keep(picture: Bitmap, to: File): File? {
        dir.mkdirs()
        val part = File.createTempFile(TEMP, null, dir)
        try {
            // JPEG turns see-through parts black.
            val format = if (picture.hasAlpha()) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
            part.outputStream().use { picture.compress(format, 85, it) }
            if (!part.renameTo(to)) return null
        } finally {
            part.delete()
        }
        tidy(to)
        return to
    }

    /** Drops the pictures seen longest ago once they take up more than [maxBytes]. */
    @Synchronized
    private fun tidy(added: File) {
        bytesKept = if (bytesKept < 0) dir.listFiles().orEmpty().sumOf { it.length() } else bytesKept + added.length()
        if (bytesKept <= maxBytes) return
        val oldFirst = dir.listFiles().orEmpty().filter { !it.name.startsWith(TEMP) && it != added }
            .map { it to it.lastModified() }.sortedBy { it.second }
        bytesKept = added.length() + oldFirst.sumOf { it.first.length() }
        for ((file, _) in oldFirst) {
            if (bytesKept <= maxBytes * 3 / 4) break
            val size = file.length()
            if (file.delete()) bytesKept -= size
        }
    }

    private fun hash(text: String) = MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

    private companion object {
        /** Sharp enough for the biggest tile (two or three across), small enough to keep thousands. */
        const val PX = 512
        const val HEAD_BYTES = 256 * 1024
        const val MAX_PHOTO_BYTES = 40L * 1024 * 1024
        const val SETTLE_MS = 150L
        const val TEMP = "part"
        val JPEG = setOf("jpg", "jpeg")
    }
}
