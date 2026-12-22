package dev.fileagent.desktop.chat

import dev.fileagent.agent.PictureHash
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Color
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface

/** A picture file, read with the library that draws the app: JPEG, PNG, WebP, GIF and BMP. */
class Picture private constructor(private val image: Image) {
    val width: Int get() = image.width
    val height: Int get() = image.height

    /** Shrunk so its longest side is at most [longest], to send it fast. */
    fun jpeg(longest: Int): ByteArray {
        val scale = minOf(1f, longest.toFloat() / maxOf(width, height))
        val small = drawn((width * scale).toInt().coerceAtLeast(1), (height * scale).toInt().coerceAtLeast(1))
        return small.encodeToData(EncodedImageFormat.JPEG, 85)!!.bytes
    }

    /** What it looks like, as a short number, to find other copies of it. */
    fun look(): Long {
        val bits = Bitmap.makeFromImage(drawn(PictureHash.W, PictureHash.H))
        val gray = IntArray(PictureHash.W * PictureHash.H) { i ->
            val color = bits.getColor(i % PictureHash.W, i / PictureHash.W)
            (Color.getR(color) * 299 + Color.getG(color) * 587 + Color.getB(color) * 114) / 1000
        }
        return PictureHash.dHash(gray)
    }

    private fun drawn(w: Int, h: Int): Image {
        val surface = Surface.makeRaster(ImageInfo.makeN32Premul(w, h))
        // See-through parts would turn black in a JPEG.
        surface.canvas.clear(Color.WHITE)
        val smooth = FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR)
        surface.canvas.drawImageRect(
            image,
            Rect.makeWH(width.toFloat(), height.toFloat()),
            Rect.makeWH(w.toFloat(), h.toFloat()),
            smooth,
            null,
            true,
        )
        return surface.makeImageSnapshot()
    }

    companion object {
        fun read(bytes: ByteArray): Picture? = runCatching { Picture(Image.makeFromEncoded(bytes)) }.getOrNull()
    }
}
