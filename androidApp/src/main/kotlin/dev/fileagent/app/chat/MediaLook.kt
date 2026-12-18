package dev.fileagent.app.chat

import dev.fileagent.app.MediaKind
import dev.fileagent.app.fileKind
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.util.Base64
import dev.fileagent.agent.FileAgent
import dev.fileagent.agent.MediaInspector
import dev.fileagent.agent.PictureFinder
import dev.fileagent.agent.PicturePrint
import dev.fileagent.app.data.NasMediaSource
import dev.fileagent.fs.PlacesFileSystem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.max

/**
 * Lets the AI look inside photos, videos and music, on the phone or a NAS.
 * Pictures are shrunk (longest side [PX]) before they're sent, to keep it fast and cheap.
 */
class MediaLook(private val fs: () -> PlacesFileSystem, private val localFile: (String) -> File?) :
    MediaInspector,
    PictureFinder {

    override suspend fun details(path: String): String? = withContext(Dispatchers.IO) {
        when (fileKind(path)) {
            MediaKind.Video, MediaKind.Audio -> withRetriever(path) { r -> mediaDetails(r, fileKind(path) == MediaKind.Video) }
            MediaKind.Image -> imageDetails(path)
            else -> null
        }
    }

    override suspend fun look(path: String): List<FileAgent.ImageInput> = withContext(Dispatchers.IO) {
        when (fileKind(path)) {
            MediaKind.Image -> listOfNotNull(photo(path))
            MediaKind.Video -> withRetriever(path) { r -> frames(r) }.orEmpty()
            MediaKind.Audio -> withRetriever(path) { r -> listOfNotNull(r.embeddedPicture?.let { decodeScaled(it) }?.let(::jpeg)) }.orEmpty()
            else -> emptyList()
        }
    }

    /** Size and look hash of a picture file, decoded tiny so thousands can be compared quickly. */
    override suspend fun print(path: String): PicturePrint? = withContext(Dispatchers.IO) {
        runCatching {
            val local = localFile(path)
            val bytes = if (local == null) readBytes(path) ?: return@runCatching null else null
            fun decode(o: BitmapFactory.Options): Bitmap? =
                if (local != null) BitmapFactory.decodeFile(local.path, o) else BitmapFactory.decodeByteArray(bytes, 0, bytes!!.size, o)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            decode(bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
            var sample = 1
            while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= PRINT_PX) sample *= 2
            val b = decode(BitmapFactory.Options().apply { inSampleSize = sample }) ?: return@runCatching null
            val exif = runCatching { if (local != null) ExifInterface(local.path) else ExifInterface(bytes!!.inputStream()) }.getOrNull()
            val degrees = when (exif?.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
            val upright = if (degrees == 0f) b else Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(degrees) }, true)
            val hash = pictureHash(upright)
            if (upright !== b) upright.recycle()
            b.recycle()
            val turned = degrees == 90f || degrees == 270f
            PicturePrint(
                if (turned) bounds.outHeight else bounds.outWidth,
                if (turned) bounds.outWidth else bounds.outHeight,
                hash,
            )
        }.getOrNull()
    }

    // ---- videos and music -----------------------------------------------------------------

    private fun <T> withRetriever(path: String, block: (MediaMetadataRetriever) -> T): T? {
        val r = MediaMetadataRetriever()
        return try {
            val local = localFile(path)
            if (local != null) {
                r.setDataSource(local.path)
            } else {
                r.setDataSource(fs().openRandom(path)?.let { NasMediaSource(it) } ?: return null)
            }
            block(r)
        } catch (t: Throwable) {
            null
        } finally {
            runCatching { r.release() }
        }
    }

    /** [FRAMES] frames spread from start to end (10%, 35%, 60%, 85%). */
    private fun frames(r: MediaMetadataRetriever): List<FileAgent.ImageInput> {
        val durMs = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        val points = if (durMs <= 0) listOf(0L) else listOf(0.10, 0.35, 0.60, 0.85).map { (durMs * it).toLong() }
        return points.mapNotNull { ms ->
            runCatching {
                r.getScaledFrameAtTime(ms * 1000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, PX, PX)
            }.getOrNull()?.let(::jpeg)
        }
    }

    private fun mediaDetails(r: MediaMetadataRetriever, video: Boolean): String {
        fun key(k: Int) = r.extractMetadata(k)?.takeIf { it.isNotBlank() }
        val lines = mutableListOf<String>()
        key(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.let { lines += "length: ${duration(it)}" }
        if (video) {
            val w = key(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()
            val h = key(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()
            val rot = key(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            if (w != null && h != null) {
                val (vw, vh) = if (rot == 90 || rot == 270) h to w else w to h
                lines +=
                    "size in pixels: $vw x $vh (${quality(vw, vh)}, ${if (vh > vw) {
                        "portrait"
                    } else if (vw > vh) {
                        "landscape"
                    } else {
                        "square"
                    }})"
            }
            val frames = key(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)?.toLongOrNull()
            val durMs = key(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
            val fps = key(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE)?.toFloatOrNull()
                ?: if (frames != null && durMs != null && durMs > 0) frames * 1000f / durMs else null
            fps?.let { lines += "frame rate: ${"%.0f".format(it)} fps" }
            lines += "has sound: ${if (key(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes") "yes" else "no"}"
        } else {
            key(MediaMetadataRetriever.METADATA_KEY_TITLE)?.let { lines += "title: $it" }
            key(MediaMetadataRetriever.METADATA_KEY_ARTIST)?.let { lines += "artist: $it" }
            key(MediaMetadataRetriever.METADATA_KEY_ALBUM)?.let { lines += "album: $it" }
        }
        key(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)?.let { lines += "format: $it" }
        key(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull()?.let { lines += "bitrate: ${it / 1000} kbps" }
        key(MediaMetadataRetriever.METADATA_KEY_DATE)?.let { lines += "recorded: $it" }
        return lines.joinToString("\n")
    }

    // ---- photos ---------------------------------------------------------------------------

    private fun readBytes(path: String): ByteArray? {
        localFile(path)?.let { f -> return if (f.length() <= MAX_PHOTO_BYTES) f.readBytes() else null }
        return fs().openIn(path).use { input ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(64 * 1024)
            var total = 0L
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                total += n
                if (total > MAX_PHOTO_BYTES) return null
                out.write(buf, 0, n)
            }
            out.toByteArray()
        }
    }

    private fun photo(path: String): FileAgent.ImageInput? = readBytes(path)?.let { decodeScaled(it) }?.let(::jpeg)

    private fun imageDetails(path: String): String? {
        val bytes = readBytes(path) ?: return null
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
        val lines = mutableListOf<String>()
        val exif = runCatching { ExifInterface(bytes.inputStream()) }.getOrNull()
        val orientation = exif?.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        val rotated = orientation == ExifInterface.ORIENTATION_ROTATE_90 ||
            orientation == ExifInterface.ORIENTATION_ROTATE_270 ||
            orientation == ExifInterface.ORIENTATION_TRANSPOSE ||
            orientation == ExifInterface.ORIENTATION_TRANSVERSE
        if (o.outWidth > 0) {
            val (w, h) = if (rotated) o.outHeight to o.outWidth else o.outWidth to o.outHeight
            lines +=
                "size in pixels: $w x $h (${"%.1f".format(w * h / 1_000_000f)} megapixels, ${if (h > w) {
                    "portrait"
                } else if (w > h) {
                    "landscape"
                } else {
                    "square"
                }})"
        }
        o.outMimeType?.let { lines += "format: $it" }
        exif?.let { e ->
            val camera = listOfNotNull(
                e.getAttribute(ExifInterface.TAG_MAKE),
                e.getAttribute(ExifInterface.TAG_MODEL),
            ).joinToString(" ").trim()
            if (camera.isNotBlank()) lines += "camera: $camera"
            // EXIF writes "2026:11:30 15:20:05" in the camera's local time.
            e.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)?.let { t ->
                val p = t.split(' ', ':')
                if (p.size >= 5) lines += "taken: ${p[2]}/${p[1]}/${p[0]} ${p[3]}:${p[4]}" else lines += "taken: $t"
            }
        }
        return lines.joinToString("\n")
    }

    // ---- pictures to send -----------------------------------------------------------------

    private fun decodeScaled(bytes: ByteArray): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
        var sample = 1
        while (max(o.outWidth, o.outHeight) / (sample * 2) >= PX) sample *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    private fun jpeg(b: Bitmap): FileAgent.ImageInput {
        val scale = PX.toFloat() / max(b.width, b.height)
        val small = if (scale <
            1f
        ) {
            Bitmap.createScaledBitmap(b, (b.width * scale).toInt().coerceAtLeast(1), (b.height * scale).toInt().coerceAtLeast(1), true)
        } else {
            b
        }
        val out = ByteArrayOutputStream()
        small.compress(Bitmap.CompressFormat.JPEG, 75, out)
        if (small !== b) small.recycle()
        return FileAgent.ImageInput("image/jpeg", Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP))
    }

    private fun duration(ms: Long): String {
        val s = ms / 1000
        return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s % 3600 / 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
    }

    private fun quality(w: Int, h: Int): String = when (minOf(w, h)) {
        in 2160..Int.MAX_VALUE -> "4K"
        in 1440..2159 -> "1440p"
        in 1080..1439 -> "1080p HD"
        in 720..1079 -> "720p HD"
        else -> "${minOf(w, h)}p"
    }

    companion object {
        private const val PX = 768
        private const val PRINT_PX = 64
        private const val MAX_PHOTO_BYTES = 40L * 1024 * 1024
    }
}
