package dev.fileagent.agent

import kotlinx.serialization.Serializable

/**
 * What the app knows about a picture the user attached, so the AI can find the same picture
 * in their folders. Attached pictures are shrunk before they are sent, so the original
 * [name] and [sizeBytes] (from the photo picker) and a [hash] of what it looks like are kept.
 */
@Serializable
data class PictureClue(
    val name: String? = null,
    val sizeBytes: Long? = null,
    val width: Int? = null,
    val height: Int? = null,
    /** [PictureHash.dHash] of the picture, or null if it couldn't be read. */
    val hash: Long? = null,
)

/** A file's picture size and look, for comparing with an attached picture. */
data class PicturePrint(val width: Int, val height: Int, val hash: Long)

/** Reads what a picture file looks like. The app provides it (Android decodes the image). */
interface PictureFinder {
    /** The picture's size and look hash, or null if it isn't a picture it can read. */
    suspend fun print(path: String): PicturePrint?
}

/** A small "difference hash": robust to shrinking, recompressing and small colour changes. */
object PictureHash {
    const val W = 9
    const val H = 8

    /**
     * [gray] is a [W] x [H] grid of brightness values (row by row). Each bit says whether a
     * pixel is brighter than the one to its right.
     */
    fun dHash(gray: IntArray): Long {
        require(gray.size == W * H) { "Need a $W x $H grid" }
        var bits = 0L
        for (y in 0 until H) {
            for (x in 0 until W - 1) {
                bits = bits shl 1
                if (gray[y * W + x] > gray[y * W + x + 1]) bits = bits or 1L
            }
        }
        return bits
    }

    /** How many of the 64 bits differ: 0 is the same picture, under ~10 looks the same. */
    fun distance(a: Long, b: Long): Int = (a xor b).countOneBits()
}
