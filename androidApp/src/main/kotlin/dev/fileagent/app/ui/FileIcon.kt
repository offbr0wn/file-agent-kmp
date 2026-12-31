package dev.fileagent.app.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.media.ThumbnailUtils
import android.util.LruCache
import android.util.Size
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material.icons.outlined.VideoFile
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * In-memory thumbnails, so a list does not re-read the same file on every scroll. Sized by
 * memory (an eighth of what the app may use, at most 48 MB) and dropping the least recently
 * seen first, instead of throwing every picture away at once when it fills up.
 * Keyed by path and size; [Thumb.modified] says which version of the file it shows.
 */
private val thumbCache = object : LruCache<String, Thumb>(
    (minOf(Runtime.getRuntime().maxMemory() / 8, 48L * 1024 * 1024) / 1024).toInt(),
) {
    override fun sizeOf(key: String, value: Thumb): Int = ((value.image?.let { it.width * it.height * 4 } ?: 0) / 1024).coerceAtLeast(1)
}

/** A cached answer. [image] is null when the file has no picture. */
private class Thumb(val image: ImageBitmap?, val modified: Long)

/**
 * The picture last made for [file] at [px], straight from memory (no disk access), so a row
 * scrolled back into view shows it at once instead of flashing the type icon first.
 */
fun peekFileThumb(file: File?, px: Int): ImageBitmap? = file?.let { thumbCache.get("${it.path}:$px")?.image }

/** Only a few thumbnails are made at once, so big videos can't use up the memory. */
private val thumbGate = kotlinx.coroutines.sync.Semaphore(3)

private val IMAGE_EXT = setOf("jpg", "jpeg", "png", "webp", "gif", "heic", "bmp", "arw", "dng")
private val VIDEO_EXT = setOf("mp4", "mkv", "mov", "webm", "avi", "3gp", "m4v")
private val AUDIO_EXT = setOf("mp3", "m4a", "flac", "wav", "ogg", "aac", "opus")
private val ARCHIVE_EXT = setOf("zip", "rar", "7z", "tar", "gz")
private val DOC_EXT = setOf("doc", "docx", "txt", "md", "rtf", "odt", "pptx", "ppt")
private val SHEET_EXT = setOf("xls", "xlsx", "csv", "ods")

/** Vector icon for a file type (used when there is no real picture to show). */
fun iconForExtension(ext: String): ImageVector = when (ext.lowercase()) {
    "apk" -> Icons.Outlined.Android
    "pdf" -> Icons.Outlined.PictureAsPdf
    in IMAGE_EXT -> Icons.Outlined.Image
    in VIDEO_EXT -> Icons.Outlined.VideoFile
    in AUDIO_EXT -> Icons.Outlined.AudioFile
    in ARCHIVE_EXT -> Icons.Outlined.Archive
    in DOC_EXT -> Icons.Outlined.Description
    in SHEET_EXT -> Icons.Outlined.TableChart
    "" -> Icons.Outlined.Folder
    else -> Icons.Outlined.InsertDriveFile
}

/**
 * The real picture for a file on the phone: the app logo inside an APK,
 * or a thumbnail of a photo or video. Null when there is none (documents).
 */
suspend fun loadFileThumb(context: Context, file: File, px: Int): ImageBitmap? = withContext(Dispatchers.IO) {
    val key = "${file.path}:$px"
    val modified = file.lastModified()
    thumbCache.get(key)?.takeIf { it.modified == modified }?.let { return@withContext it.image }
    val ext = file.extension.lowercase()
    if (ext != "apk" && ext !in IMAGE_EXT && ext !in VIDEO_EXT) return@withContext null
    thumbGate.acquire()
    val img = try {
        when (ext) {
            "apk" -> {
                val pm = context.packageManager
                val info = pm.getPackageArchiveInfo(file.path, 0)
                info?.applicationInfo?.apply {
                    sourceDir = file.path
                    publicSourceDir = file.path
                }
                info?.applicationInfo?.loadIcon(pm)?.let { toBitmap(it, px) }
            }
            in IMAGE_EXT -> ThumbnailUtils.createImageThumbnail(file, Size(px, px), null)
            else -> ThumbnailUtils.createVideoThumbnail(file, Size(px, px), null)
        }?.asImageBitmap()
    } catch (t: Throwable) {
        null // unreadable, half-downloaded or too big: fall back to the type icon
    } finally {
        thumbGate.release()
    }
    thumbCache.put(key, Thumb(img, modified))
    img
}

/** Finds the small picture of a photo or video on a NAS, given its place path. Null when there is none. */
val LocalNasThumbs = staticCompositionLocalOf<suspend (String) -> File?> { { null } }

/**
 * The small picture [find] gives for the NAS file at [placePath], shrunk to about [px].
 * Keeps showing the last one while the NAS can't be reached.
 */
private suspend fun loadNasThumb(placePath: String, px: Int, find: suspend (String) -> File?): ImageBitmap? {
    val key = nasKey(placePath, px)
    val file = find(placePath) ?: return thumbCache.get(key)?.image
    return withContext(Dispatchers.IO) {
        val modified = file.name.hashCode().toLong() // named after the version of the file it shows
        thumbCache.get(key)?.takeIf { it.modified == modified }?.let { return@withContext it.image }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        var sample = 1
        while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= px) sample *= 2
        val img = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
        img?.also { thumbCache.put(key, Thumb(it, modified)) }
    }
}

private fun nasKey(placePath: String, px: Int) = "nas:$placePath:$px"

/** The picture for a file at about [px]: from the phone when [localPath] is set, else from the NAS at [placePath]. */
@Composable
internal fun rememberFileThumb(localPath: File?, placePath: String?, px: Int): ImageBitmap? {
    val ctx = LocalContext.current
    val nas = LocalNasThumbs.current
    var thumb by remember(localPath, placePath, px) {
        mutableStateOf(peekFileThumb(localPath, px) ?: placePath?.let { thumbCache.get(nasKey(it, px))?.image })
    }
    LaunchedEffect(localPath, placePath, px) {
        thumb = when {
            localPath != null -> loadFileThumb(ctx, localPath, px)
            placePath != null -> loadNasThumb(placePath, px, nas)
            else -> null
        }
    }
    return thumb
}

private fun toBitmap(d: Drawable, px: Int): Bitmap {
    if (d is BitmapDrawable && d.bitmap != null) return Bitmap.createScaledBitmap(d.bitmap, px, px, true)
    val b = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
    val c = Canvas(b)
    d.setBounds(0, 0, px, px)
    d.draw(c)
    return b
}

/**
 * A 40dp tile showing the file's real logo or thumbnail when there is one, otherwise a type icon
 * on a soft tile. [localPath] is null for NAS files: their picture is found by [placePath].
 */
@Composable
fun FileTile(name: String, localPath: File?, placePath: String? = null, size: Dp = 40.dp) {
    val c = LocalSui.current
    val ext = name.substringAfterLast('.', "")
    val px = with(androidx.compose.ui.platform.LocalDensity.current) { size.roundToPx() }
    val t = rememberFileThumb(localPath, placePath, px)
    Box(
        Modifier.size(size).clip(RoundedCornerShape(12.dp)).background(c.tile),
        contentAlignment = Alignment.Center,
    ) {
        if (t != null) {
            Image(t, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Icon(iconForExtension(ext), contentDescription = null, tint = c.textSub, modifier = Modifier.size(size * 0.5f))
        }
    }
}
