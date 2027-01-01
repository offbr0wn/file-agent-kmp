package dev.fileagent.fs

import kotlinx.serialization.Serializable

/** One file or folder. Paths are always relative to the gateway root, using "/". */
@Serializable
data class FileEntry(val path: String, val name: String, val isDir: Boolean, val sizeBytes: Long, val modifiedMillis: Long) {
    val extension: String
        get() = if (isDir) "" else name.substringAfterLast('.', "").lowercase()
}

/**
 * The only way the agent touches storage. Android implements it with java.io
 * over shared storage. Implementations must refuse any path that escapes [root].
 */
interface FileSystemGateway {
    val root: String
    fun list(path: String): List<FileEntry>
    fun info(path: String): FileEntry?
    fun exists(path: String): Boolean

    /**
     * Like [exists], but fails when the answer can't be had (a NAS that is off), where [exists] says false.
     * For anything that would delete, overwrite or forget something because nothing is there.
     */
    fun existsOrThrow(path: String): Boolean = exists(path)
    fun mkdirs(path: String)

    /** Moves or renames. Must fail if [to] already exists. */
    fun move(from: String, to: String)

    /**
     * Removes the folder at [path] only if it is truly empty (hidden files count).
     * Returns true if it was removed. Used by Undo to take away folders a change made.
     */
    fun removeEmptyFolder(path: String): Boolean = false

    /**
     * Packs [sources] (files or folders) into a new zip file at [to]. Must fail if [to] exists,
     * and leave nothing behind if it fails. [onBytes] gets the bytes read so far and may throw to stop.
     */
    fun zip(sources: List<String>, to: String, onBytes: (Long) -> Unit = {}): Unit =
        throw UnsupportedOperationException("Zipping isn't supported here")

    /**
     * Unpacks the zip at [from] into the new folder [toDir], which must not exist yet, and leaves
     * nothing behind if it fails. [onBytes] gets the zip bytes read so far and may throw to stop.
     * Returns how many files came out.
     */
    fun unzip(from: String, toDir: String, onBytes: (Long) -> Unit = {}): Int =
        throw UnsupportedOperationException("Unzipping isn't supported here")

    /**
     * Copies one file to [to], making its folder if needed. Must fail if [to] exists, check the
     * copy is whole, and leave nothing behind if it fails. [onBytes] gets the bytes copied so far
     * and may throw to stop.
     */
    fun copyFile(from: String, to: String, onBytes: (Long) -> Unit = {}): Unit =
        throw UnsupportedOperationException("Copying isn't supported here")

    /** Bytes free where [path] lives, or null when it can't be told (some NAS). */
    fun freeBytes(path: String): Long? = null
}

fun parentOf(path: String): String = path.trimEnd('/').substringBeforeLast('/', "")
fun join(dir: String, name: String): String = if (dir.isBlank()) name else "${dir.trimEnd('/')}/$name"
