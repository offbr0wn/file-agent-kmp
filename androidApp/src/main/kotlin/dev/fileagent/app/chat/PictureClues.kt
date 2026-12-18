package dev.fileagent.app.chat

import android.graphics.Bitmap
import android.graphics.Color
import dev.fileagent.agent.PictureClue
import dev.fileagent.agent.PictureHash
import org.json.JSONObject
import java.io.File

/** The look hash of a picture ([PictureHash.dHash]), from any size of bitmap. */
fun pictureHash(b: Bitmap): Long {
    val small = Bitmap.createScaledBitmap(b, PictureHash.W, PictureHash.H, true)
    val gray = IntArray(PictureHash.W * PictureHash.H) { i ->
        val c = small.getPixel(i % PictureHash.W, i / PictureHash.W)
        (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000
    }
    if (small !== b) small.recycle()
    return PictureHash.dHash(gray)
}

/**
 * What's known about an attached picture's original, kept next to the shrunk copy in chat-images
 * (`<picture>.clue.json`), so the AI can find where the original is saved.
 */
object PictureClues {
    private fun fileFor(picture: File) = File(picture.path + ".clue.json")

    fun save(picture: File, clue: PictureClue) = runCatching {
        val o = JSONObject()
        clue.name?.let { o.put("name", it) }
        clue.sizeBytes?.let { o.put("size", it) }
        clue.width?.let { o.put("w", it) }
        clue.height?.let { o.put("h", it) }
        clue.hash?.let { o.put("hash", it) }
        fileFor(picture).writeText(o.toString())
    }

    fun load(picture: File): PictureClue? = runCatching {
        val f = fileFor(picture)
        if (!f.isFile) return null
        val o = JSONObject(f.readText())
        PictureClue(
            name = o.optString("name").takeIf { it.isNotBlank() },
            sizeBytes = if (o.has("size")) o.getLong("size") else null,
            width = if (o.has("w")) o.getInt("w") else null,
            height = if (o.has("h")) o.getInt("h") else null,
            hash = if (o.has("hash")) o.getLong("hash") else null,
        )
    }.getOrNull()
}
