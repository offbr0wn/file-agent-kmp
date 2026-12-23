package dev.fileagent.fs

import java.io.File
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes

/**
 * Moves [src] to [dst] on this device's own disks with everything in it: hidden files, dates, and links as links.
 * On one disk it is a rename. To another disk it is a copy, and the original only goes once the copy is whole.
 */
internal fun moveWhole(src: File, dst: File) {
    if (dst.exists()) throw IOException("Already exists: ${dst.name}")
    if (dst.toPath().startsWith(src.toPath())) throw IOException("Cannot move a folder into itself")
    dst.parentFile?.mkdirs()
    if (src.renameTo(dst)) return
    // The same disk, yet it said no: the file is open in another app. A copy would only leave two of it.
    if (sameDisk(src, dst.parentFile)) throw IOException("Could not move ${src.name}. It may be open in another app.")
    moveByCopy(src, dst)
}

/** False when the system won't say, as on Android. */
private fun sameDisk(a: File, b: File): Boolean =
    runCatching { Files.getFileStore(a.toPath()) == Files.getFileStore(b.toPath()) }.getOrDefault(false)

internal fun moveByCopy(src: File, dst: File) {
    try {
        copyTree(src.toPath(), dst.toPath())
    } catch (e: Exception) {
        // A half-made copy is never left behind.
        runCatching { deleteTree(dst.toPath()) }
        throw e
    }
    deleteTree(src.toPath())
}

private fun copyTree(from: Path, to: Path) {
    fun target(path: Path): Path = to.resolve(from.relativize(path).toString())
    Files.walkFileTree(
        from,
        object : SimpleFileVisitor<Path>() {
            override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult {
                Files.createDirectory(target(dir))
                return FileVisitResult.CONTINUE
            }

            override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                val copy = target(file)
                Files.copy(file, copy, LinkOption.NOFOLLOW_LINKS)
                if (attrs.isRegularFile) {
                    if (Files.size(copy) != attrs.size()) throw IOException("Copy check failed for ${file.fileName}. Original kept.")
                    keepDate(copy, attrs)
                }
                return FileVisitResult.CONTINUE
            }

            override fun postVisitDirectory(dir: Path, problem: IOException?): FileVisitResult {
                if (problem != null) throw problem
                keepDate(target(dir), Files.readAttributes(dir, BasicFileAttributes::class.java))
                return FileVisitResult.CONTINUE
            }
        },
    )
}

/** Some memory cards can't take a date. The file itself is still whole. */
private fun keepDate(copy: Path, original: BasicFileAttributes) {
    runCatching { Files.setLastModifiedTime(copy, original.lastModifiedTime()) }
}

/** Deletes [top] and what is in it. A link goes, but never what it points to. */
internal fun deleteTree(top: Path) {
    Files.walkFileTree(
        top,
        object : SimpleFileVisitor<Path>() {
            override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                Files.delete(file)
                return FileVisitResult.CONTINUE
            }

            override fun postVisitDirectory(dir: Path, problem: IOException?): FileVisitResult {
                if (problem != null) throw problem
                Files.delete(dir)
                return FileVisitResult.CONTINUE
            }
        },
    )
}
