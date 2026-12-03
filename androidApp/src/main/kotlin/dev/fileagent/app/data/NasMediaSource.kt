package dev.fileagent.app.data

import android.media.MediaDataSource
import dev.fileagent.fs.RandomReader

/** Plays a NAS file without copying it first. */
internal class NasMediaSource(private val reader: RandomReader) : MediaDataSource() {
    @Synchronized
    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
        if (position >= reader.size) return -1
        if (size == 0) return 0
        val n = reader.readAt(position, buffer, offset, size)
        return if (n <= 0) -1 else n
    }
    override fun getSize(): Long = reader.size

    @Synchronized
    override fun close() {
        runCatching { reader.close() }
    }
}
