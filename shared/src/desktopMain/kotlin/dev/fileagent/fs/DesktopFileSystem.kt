package dev.fileagent.fs

import dev.fileagent.rules.RuleSorter
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path

/** The system said no to looking inside a folder (macOS asks once per folder, and people can say no). */
class FolderAccessException(path: String) : IOException("No access to $path")

/**
 * A folder on a Mac or a Windows PC. The same rules as the phone, plus what only computers have:
 * hidden system files (desktop.ini), links that lead out of the folder, downloads still
 * running, and the Photos library, which looks like a folder but must never be sorted.
 */
class DesktopFileSystem private constructor(private val rootDir: File, private val links: LinkGuard, private val disk: AndroidFileSystem) :
    RootBackend by disk {

    private constructor(rootDir: File, systemFolders: Set<String>, links: LinkGuard) :
        this(rootDir, links, AndroidFileSystem(rootDir, systemFolders, links::staysInside))

    constructor(rootDir: File, systemFolders: Set<String> = emptySet()) : this(rootDir, systemFolders, LinkGuard(rootDir))

    override fun list(path: String): List<FileEntry> {
        // Asking the disk first refuses paths that lead outside the folder.
        val entry = disk.info(path)
        val dir = if (path.isBlank()) rootDir else File(rootDir, path.trim('/'))
        if (entry == null || !entry.isDir) return emptyList()
        // An empty list here would look like an empty folder, so a refusal has to be loud.
        val files = dir.listFiles() ?: throw FolderAccessException(path.ifBlank { rootDir.name })
        val base = path.trim('/')
        return files.filterNot { leaveAlone(it, base.isEmpty()) }.map {
            val isDir = it.isDirectory
            FileEntry(join(base, it.name), it.name, isDir, if (isDir) 0 else it.length(), it.lastModified())
        }
    }

    private fun leaveAlone(f: File, atTop: Boolean): Boolean = f.name.startsWith(".") ||
        f.isHidden ||
        f.extension.lowercase() in NEVER_TOUCH ||
        (atTop && disk.isSystemFolder(f.name)) ||
        Files.isSymbolicLink(f.toPath()) ||
        (f.isDirectory && !links.staysInside(f))

    /**
     * Windows won't move a file another app has open. The phone's fallback would then copy it and
     * fail to remove the first one, leaving two; this one fails before anything is written.
     */
    override fun move(from: String, to: String) {
        val src = disk.resolve(from)
        val dst = disk.resolve(to)
        if (src.path.equals(dst.path, ignoreCase = true)) return disk.move(from, to)
        if (!src.exists()) throw IOException("Missing $from")
        if (dst.toPath().startsWith(src.toPath())) throw IOException("Cannot move a folder into itself")
        dst.parentFile?.mkdirs()
        Files.move(src.toPath(), dst.toPath()) // refuses to replace a file that is already there
    }

    /**
     * Finder and Explorer leave a small hidden file in any folder you look at. A folder with only
     * that in it is empty to a person, so Undo can still take it away.
     */
    override fun removeEmptyFolder(path: String): Boolean {
        val dir = File(rootDir, path.trim('/'))
        val inside = if (disk.info(path)?.isDir == true) dir.listFiles() else null
        if (!inside.isNullOrEmpty() && inside.all { it.isFile && it.name in LEFT_BY_THE_SYSTEM }) inside.forEach { it.delete() }
        return disk.removeEmptyFolder(path)
    }

    private companion object {
        /** Libraries that are really one app's data, and downloads that haven't finished. */
        val NEVER_TOUCH = setOf("photoslibrary", "musiclibrary", "tvlibrary") + RuleSorter.UNFINISHED_TYPES
        val LEFT_BY_THE_SYSTEM = setOf(".DS_Store", "Thumbs.db")
    }
}

/**
 * Finds where a path really ends up. On Windows, java.io doesn't follow links or junctions when it
 * works out a file's full path, so a link inside [root] could lead out of it unnoticed.
 */
private class LinkGuard(root: File) {
    /** Null when the system can't say (some network drives). The plain path check still applies then. */
    private val realRoot: Path? = runCatching { root.toPath().toRealPath() }.getOrNull()

    fun staysInside(file: File): Boolean {
        val top = realRoot ?: return true
        // A file about to be made isn't there yet, so its nearest folder that is there has to do.
        val there = generateSequence(file) { it.parentFile }.firstOrNull { it.exists() } ?: return false
        return runCatching { there.toPath().toRealPath().startsWith(top) }.getOrDefault(false)
    }
}
