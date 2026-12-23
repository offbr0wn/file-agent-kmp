package dev.fileagent.fs

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/**
 * Storage access via java.io. On Android 11+ it needs MANAGE_EXTERNAL_STORAGE
 * ("All files access"). On a computer it sits behind DesktopFileSystem.
 *
 * [systemFolders] are folders at the top of [rootDir] that belong to the system: never listed, never touched.
 * [staysInside] is one more check that a path doesn't lead out of [rootDir], for systems where the usual one isn't enough.
 */
class AndroidFileSystem(
    private val rootDir: File,
    private val systemFolders: Set<String> = setOf("Android"),
    private val staysInside: (File) -> Boolean = { true },
) : RootBackend {

    override val root: String = rootDir.absolutePath
    override val onDisk: AndroidFileSystem get() = this
    private val rootCanonical = rootDir.canonicalFile

    internal fun isSystemFolder(name: String): Boolean = name in systemFolders

    internal fun resolve(path: String): File {
        val f = File(rootDir, path.trim('/')).canonicalFile
        // Compared as paths, not text: a whole drive ("D:\\") already ends with a separator.
        if (!f.toPath().startsWith(rootCanonical.toPath()) || !staysInside(f)) {
            throw SecurityException("Path escapes storage root: $path")
        }
        val rel = f.relativeTo(rootCanonical).invariantSeparatorsPath
        if (rel.split('/').any { it.startsWith(".") } || rel.substringBefore('/') in systemFolders) {
            throw SecurityException("Protected path: $path")
        }
        return f
    }

    private fun File.toEntry() = FileEntry(
        path = relativeTo(rootCanonical).invariantSeparatorsPath,
        name = name,
        isDir = isDirectory,
        sizeBytes = if (isDirectory) 0 else length(),
        modifiedMillis = lastModified(),
    )

    override fun list(path: String): List<FileEntry> = resolve(path).listFiles()
        ?.filterNot { it.name.startsWith(".") || (path.isBlank() && it.name in systemFolders) }
        ?.map { it.canonicalFile.toEntry() }
        .orEmpty()

    override fun hiddenIn(path: String): List<String> = resolve(path).list().orEmpty()
        .filter { (it.startsWith(".") || (path.isBlank() && it in systemFolders)) && !isSystemLeftover(it) }

    override fun info(path: String): FileEntry? = resolve(path).takeIf { it.exists() }?.toEntry()

    override fun exists(path: String): Boolean = resolve(path).exists()

    override fun freeBytes(path: String): Long? = rootDir.usableSpace.takeIf { it > 0 }

    override fun mkdirs(path: String) {
        val dir = resolve(path)
        if (!dir.exists() && !dir.mkdirs()) throw IOException("Could not create $path")
    }

    override fun move(from: String, to: String) {
        val src = resolve(from)
        val dst = resolve(to)
        if (!src.exists()) throw IOException("Missing $from")
        if (dst.exists()) {
            // Phone storage ignores case, so "photo.jpg" -> "Photo.jpg" finds the file itself there.
            if (isCaseOnlyRename(src, dst)) return renameCase(src, dst, from)
            throw IOException("Already exists: $to")
        }
        if (src.isDirectory && dst.path.startsWith(src.path + File.separator)) {
            throw IOException("Cannot move a folder into itself")
        }
        dst.parentFile?.mkdirs()
        if (!src.renameTo(dst)) {
            // Different volume (e.g. SD card): copy then delete the original.
            if (src.isDirectory) src.copyRecursively(dst) else src.copyTo(dst)
            if (!src.deleteRecursively()) throw IOException("Copied but could not remove $from")
        }
    }

    /** Moves [from] to [to] in [other], another folder on this device's disks. */
    fun moveTo(from: String, other: AndroidFileSystem, to: String) {
        val src = resolve(from)
        val dst = other.resolve(to)
        if (!src.exists()) throw IOException("Missing $from")
        moveWhole(src, dst)
    }

    /** [dst] is [src] under a name that differs only in upper and lower case. */
    private fun isCaseOnlyRename(src: File, dst: File): Boolean = src.path != dst.path &&
        src.path.equals(dst.path, ignoreCase = true) &&
        runCatching { java.nio.file.Files.isSameFile(src.toPath(), dst.toPath()) }.getOrDefault(false)

    /**
     * A rename that only changes case, through a temporary name in the same folder, since some
     * storage treats the new name as the file that is already there and won't rename onto it.
     */
    private fun renameCase(src: File, dst: File, from: String) {
        val tmp = File(src.parentFile, ".fileagent-rename-${System.nanoTime()}")
        if (!src.renameTo(tmp)) throw IOException("Could not rename $from")
        if (!tmp.renameTo(dst)) {
            tmp.renameTo(src)
            throw IOException("Could not rename $from")
        }
        // Where both names still lead to the one file, the last step changed nothing: drop the extra name.
        if (tmp.exists() && runCatching { java.nio.file.Files.isSameFile(tmp.toPath(), dst.toPath()) }.getOrDefault(false)) tmp.delete()
    }

    /** [File.delete] only removes a folder with nothing in it, hidden files included. */
    override fun removeEmptyFolder(path: String): Boolean {
        val f = resolve(path)
        return f != rootCanonical && f.isDirectory && f.delete()
    }

    override fun openIn(path: String): InputStream = resolve(path).inputStream()

    override fun openOut(path: String): OutputStream {
        val f = resolve(path)
        if (f.exists()) throw IOException("Already exists: $path")
        f.parentFile?.mkdirs()
        return f.outputStream()
    }

    override fun delete(path: String) {
        val f = resolve(path)
        if (f == rootCanonical) throw SecurityException("Refusing to delete the place itself")
        if (!f.deleteRecursively()) throw IOException("Could not remove $path")
    }
}
