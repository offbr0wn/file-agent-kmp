package dev.fileagent.app.chat

import android.graphics.Bitmap
import android.graphics.Color
import dev.fileagent.agent.PictureHash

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
