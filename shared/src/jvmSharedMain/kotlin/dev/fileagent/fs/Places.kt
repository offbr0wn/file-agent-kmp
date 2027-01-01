package dev.fileagent.fs

import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.msfscc.FileAttributes
import com.hierynomus.msfscc.fileinformation.FileIdBothDirectoryInformation
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2CreateOptions
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.security.bc.BCSecurityProvider
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.SmbConfig
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.share.DiskShare
import dev.fileagent.agent.freeName
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.FilterInputStream
import java.io.FilterOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.Charset
import java.util.EnumSet
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** One allowed "place" (a phone folder or a NAS share). Paths are relative to the place. */
interface RootBackend : FileSystemGateway {
    fun openIn(path: String): InputStream

    /** Must fail if [path] already exists. */
    fun openOut(path: String): OutputStream
    fun delete(path: String)

    /** The place as a folder on this device's own disks. Null for a NAS. */
    val onDisk: AndroidFileSystem? get() = null

    /**
     * Names in the folder [path] that [list] leaves out, so a move that can't take them can say so.
     * Not the small files systems make by themselves, such as .DS_Store.
     */
    fun hiddenIn(path: String): List<String> = emptyList()
}

/** Files systems leave in folders by themselves. Nobody misses them. */
internal fun isSystemLeftover(name: String): Boolean =
    name.startsWith("._") || name.lowercase() in setOf(".ds_store", "thumbs.db", "desktop.ini", ".nomedia", ".thumbnails")

/** Reads any part of a file, for playing video straight from a NAS. */
interface RandomReader : java.io.Closeable {
    val size: Long

    /** Returns bytes read, or -1 at the end. */
    fun readAt(position: Long, buffer: ByteArray, offset: Int, length: Int): Int
}

/**
 * The only file system the AI sees. Every path starts with a place name
 * ("Download/cv.pdf", "NAS/Photos"). Anything outside the places is refused.
 * Moves to or from a NAS copy, verify the size, then remove the original.
 */
class PlacesFileSystem(private val places: Map<String, RootBackend>) : FileSystemGateway {

    override val root: String = "places"

    /** Opens a file for reading, on the phone or a NAS. */
    fun openIn(path: String): InputStream {
        val (name, rest) = split(path)
        return backend(name).openIn(rest)
    }

    /** Random access to a NAS file. Null for phone files (use the file itself). */
    fun openRandom(path: String): RandomReader? {
        val (name, rest) = split(path)
        return (backend(name) as? SmbFileSystem)?.openRandom(rest)
    }

    val placeNames: Set<String> get() = places.keys

    private fun split(path: String): Pair<String, String> {
        val p = path.trim('/')
        val name = p.substringBefore('/')
        val rest = p.substringAfter('/', "")
        if (name !in places) {
            throw SecurityException("\"$name\" is not an allowed place. Allowed: ${places.keys.joinToString()}")
        }
        return name to rest
    }

    private fun backend(name: String) = places.getValue(name)

    override fun list(path: String): List<FileEntry> {
        if (path.trim('/').isEmpty()) return places.keys.map { FileEntry(it, it, true, 0, 0) }
        val (name, rest) = split(path)
        return backend(name).list(rest).map { it.copy(path = join(name, it.path)) }
    }

    override fun info(path: String): FileEntry? {
        val (name, rest) = split(path)
        if (rest.isEmpty()) return FileEntry(name, name, true, 0, 0)
        return backend(name).info(rest)?.let { it.copy(path = join(name, it.path)) }
    }

    override fun exists(path: String): Boolean {
        if (path.trim('/').isEmpty()) return true
        val (name, rest) = split(path)
        return rest.isEmpty() || backend(name).exists(rest)
    }

    override fun existsOrThrow(path: String): Boolean {
        if (path.trim('/').isEmpty()) return true
        val (name, rest) = split(path)
        return rest.isEmpty() || backend(name).existsOrThrow(rest)
    }

    override fun mkdirs(path: String) {
        val (name, rest) = split(path)
        if (rest.isNotEmpty()) backend(name).mkdirs(rest)
    }

    override fun removeEmptyFolder(path: String): Boolean {
        val (name, rest) = split(path)
        return rest.isNotEmpty() && backend(name).removeEmptyFolder(rest)
    }

    override fun move(from: String, to: String) {
        val (fromName, fromRest) = split(from)
        val (toName, toRest) = split(to)
        if (fromRest.isEmpty() || toRest.isEmpty()) throw SecurityException("Cannot move a whole place")
        if (fromName == toName) {
            backend(fromName).move(fromRest, toRest)
        } else {
            val src = backend(fromName)
            val dst = backend(toName)
            val (fromDisk, toDisk) = src.onDisk to dst.onDisk
            if (fromDisk != null && toDisk != null) return fromDisk.moveTo(fromRest, toDisk, toRest)
            // Only what list shows gets copied, and the original goes afterwards: anything else would be lost.
            firstHidden(src, fromRest)?.let { throw IOException("$from has a hidden file ($it) that can't go along. Nothing was moved.") }
            crossMove(src, fromRest, dst, toRest)
        }
    }

    /** The first hidden file in the folder [path], or in a folder inside it. */
    private fun firstHidden(src: RootBackend, path: String): String? {
        if (src.info(path)?.isDir != true) return null
        return src.hiddenIn(path).firstOrNull() ?: src.list(path).filter { it.isDir }.firstNotNullOfOrNull { firstHidden(src, it.path) }
    }

    override fun copyFile(from: String, to: String, onBytes: (Long) -> Unit) {
        val (fromName, fromRest) = split(from)
        val (toName, toRest) = split(to)
        if (fromRest.isEmpty() || toRest.isEmpty()) throw SecurityException("Cannot copy a whole place")
        val src = backend(fromName)
        val dst = backend(toName)
        val entry = src.info(fromRest) ?: throw IOException("Missing $from")
        if (entry.isDir) throw IOException("$from is a folder")
        if (dst.existsOrThrow(toRest)) throw IOException("Already exists: $to")
        val parent = parentOf(toRest)
        if (parent.isNotEmpty()) dst.mkdirs(parent)
        val buffer = ByteArray(256 * 1024)
        var started = false
        try {
            var count = 0L
            src.openIn(fromRest).use { input ->
                dst.openOut(toRest).use { output ->
                    started = true
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        output.write(buffer, 0, n)
                        count += n
                        onBytes(count)
                    }
                }
            }
            val copied = dst.info(toRest)?.sizeBytes
            if (copied != entry.sizeBytes) {
                throw IOException("Copy check failed for $from ($copied of ${entry.sizeBytes} bytes)")
            }
        } catch (e: Throwable) {
            // A half-written copy is never left behind. One that never started isn't ours to delete.
            if (started) runCatching { if (dst.exists(toRest)) dst.delete(toRest) }
            throw e
        }
    }

    override fun freeBytes(path: String): Long? {
        val (name, rest) = split(path)
        return backend(name).freeBytes(rest)
    }

    override fun zip(sources: List<String>, to: String, onBytes: (Long) -> Unit) {
        require(sources.isNotEmpty()) { "Nothing to zip" }
        val (toName, toRest) = split(to)
        val dst = backend(toName)
        if (dst.existsOrThrow(toRest)) throw IOException("Already exists: $to")
        var read = 0L
        val buffer = ByteArray(256 * 1024)
        val out = dst.openOut(toRest) // outside the try: a file it can't make isn't ours to delete
        try {
            ZipOutputStream(BufferedOutputStream(out, 256 * 1024)).use { zip ->
                fun add(path: String, entryName: String) {
                    // Never pack the zip into itself (zipping the folder it is being written to).
                    if (path.trim('/') == to.trim('/')) return
                    val entry = info(path) ?: throw IOException("Missing $path")
                    if (entry.isDir) {
                        val children = list(path)
                        if (children.isEmpty()) {
                            zip.putNextEntry(ZipEntry("$entryName/").apply { time = entry.modifiedMillis })
                            zip.closeEntry()
                        }
                        children.forEach { add(it.path, "$entryName/${it.name}") }
                    } else {
                        zip.putNextEntry(ZipEntry(entryName).apply { if (entry.modifiedMillis > 0) time = entry.modifiedMillis })
                        openIn(path).use { input ->
                            while (true) {
                                val n = input.read(buffer)
                                if (n < 0) break
                                zip.write(buffer, 0, n)
                                read += n
                                onBytes(read)
                            }
                        }
                        zip.closeEntry()
                    }
                }
                val used = mutableSetOf<String>()
                sources.forEach { src ->
                    val clean = src.trim('/')
                    // Two picked items with the same name get (2), so neither is lost.
                    val top = freeName(clean.substringAfterLast('/')) { it in used }.also { used += it }
                    add(clean, top)
                }
            }
        } catch (e: Throwable) {
            runCatching { if (dst.exists(toRest)) dst.delete(toRest) }
            throw e
        }
    }

    override fun unzip(from: String, toDir: String, onBytes: (Long) -> Unit): Int = try {
        unzip(from, toDir, Charsets.UTF_8, onBytes)
    } catch (e: OldZipNames) {
        // Older Windows tools write names in the DOS letters, and an "é" there isn't valid UTF-8.
        unzip(from, toDir, dosLetters, onBytes)
    }

    /** Names in a zip that aren't in the letters it was read with. */
    private class OldZipNames(cause: Exception) : IOException("This zip has names that can't be read", cause)

    private val dosLetters: Charset by lazy { runCatching { Charset.forName("IBM437") }.getOrDefault(Charsets.ISO_8859_1) }

    private fun ZipInputStream.next(): ZipEntry? = try {
        nextEntry
    } catch (e: IllegalArgumentException) {
        throw OldZipNames(e)
    } catch (e: ZipException) {
        // Newer Java and Android say the same thing this way.
        if ("bad entry name" in e.message.orEmpty()) throw OldZipNames(e) else throw e
    }

    private fun unzip(from: String, toDir: String, letters: Charset, onBytes: (Long) -> Unit): Int {
        val (toName, toRest) = split(toDir)
        val dst = backend(toName)
        if (toRest.isEmpty()) throw SecurityException("Cannot unzip over a whole place")
        if (dst.existsOrThrow(toRest)) throw IOException("Already exists: $toDir")
        var files = 0
        val counter = CountingInput(openIn(from), onBytes)
        val buffer = ByteArray(256 * 1024)
        dst.mkdirs(toRest)
        try {
            ZipInputStream(BufferedInputStream(counter, 256 * 1024), letters).use { zip ->
                val made = mutableSetOf<String>()
                while (true) {
                    val entry = zip.next() ?: break
                    val rel = safeEntryPath(entry.name) ?: continue
                    if (entry.isDirectory) {
                        dst.mkdirs(join(toRest, rel))
                        continue
                    }
                    val parent = parentOf(rel)
                    if (parent.isNotEmpty()) dst.mkdirs(join(toRest, parent))
                    // Zips can hold the same name twice: keep both.
                    val target = freeName(join(toRest, rel)) { it in made || dst.exists(it) }
                    made += target
                    dst.openOut(target).use { out ->
                        while (true) {
                            val n = zip.read(buffer)
                            if (n < 0) break
                            out.write(buffer, 0, n)
                        }
                    }
                    files++
                }
            }
        } catch (e: ZipException) {
            runCatching { dst.delete(toRest) }
            val msg = e.message.orEmpty()
            throw IOException(
                if ("encrypt" in
                    msg.lowercase()
                ) {
                    "This zip has a password. File Agent can't open those yet."
                } else {
                    "This zip looks broken: $msg"
                },
            )
        } catch (e: Throwable) {
            runCatching { dst.delete(toRest) }
            throw e
        }
        return files
    }

    /** A zip entry's path made safe: no "..", no leading "/", "\" read as "/". Null to skip it. */
    private fun safeEntryPath(name: String): String? {
        val parts = name.replace('\\', '/').split('/').filter { it.isNotEmpty() && it != "." }
        if (parts.isEmpty() || parts.any { it == ".." } || name.startsWith("/")) return null
        return parts.joinToString("/")
    }

    private class CountingInput(input: InputStream, private val onBytes: (Long) -> Unit) : FilterInputStream(input) {
        private var count = 0L

        override fun read(): Int = super.read().also { if (it >= 0) step(1) }

        override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also { if (it > 0) step(it.toLong()) }

        private fun step(n: Long) {
            count += n
            onBytes(count)
        }
    }

    /**
     * Copies everything first and only then removes the originals, so a NAS that fills up or goes
     * away halfway leaves the original whole and no half-made copy in the way of another try.
     */
    private fun crossMove(src: RootBackend, from: String, dst: RootBackend, to: String) {
        if (src.info(from) == null) throw IOException("Missing $from")
        if (dst.existsOrThrow(to)) throw IOException("Already exists: $to")
        val copy = CrossCopy(src, dst)
        try {
            copy.run(from, to)
        } catch (e: Throwable) {
            copy.takeBack()
            throw e
        }
        copy.removeOriginals()
    }

    /** One copy from [src] to [dst] that remembers what it read and made, so nothing else is ever deleted. */
    private class CrossCopy(private val src: RootBackend, private val dst: RootBackend) {
        private val files = mutableListOf<String>()
        private val folders = mutableListOf<String>()
        private val madeFiles = mutableListOf<String>()
        private val madeFolders = mutableListOf<String>()

        fun run(from: String, to: String) {
            val entry = src.info(from) ?: throw IOException("Missing $from")
            if (entry.isDir) {
                dst.mkdirs(to)
                madeFolders += to
                folders += from
                src.list(from).forEach { run(it.path, join(to, it.name)) }
                return
            }
            val parent = parentOf(to)
            if (parent.isNotEmpty()) dst.mkdirs(parent)
            src.openIn(from).use { input ->
                dst.openOut(to).use { output ->
                    madeFiles += to
                    input.copyTo(output, 256 * 1024)
                }
            }
            val copied = dst.info(to)?.sizeBytes
            if (copied != entry.sizeBytes) {
                throw IOException("Copy check failed for $from ($copied of ${entry.sizeBytes} bytes). Original kept.")
            }
            files += from
        }

        fun takeBack() {
            madeFiles.forEach { runCatching { dst.delete(it) } }
            madeFolders.asReversed().forEach { runCatching { dst.removeEmptyFolder(it) } }
        }

        /** A folder that got something new while it was being copied (a photo just taken) stays, with that in it. */
        fun removeOriginals() {
            files.forEach { src.delete(it) }
            folders.asReversed().forEach { if (src.list(it).isEmpty() && src.hiddenIn(it).isEmpty()) src.delete(it) }
        }
    }
}

/**
 * SMB helpers shared by the NAS place and the NAS sign-in screen.
 *
 * Android's built-in crypto has no MD4, which NTLM sign-in needs, so the default
 * smbj setup fails every login. BouncyCastle (bundled with smbj) has it.
 */
object Smb {
    private val config: SmbConfig = SmbConfig.builder()
        .withSecurityProvider(BCSecurityProvider())
        .withTimeout(20, java.util.concurrent.TimeUnit.SECONDS)
        .withSoTimeout(20, java.util.concurrent.TimeUnit.SECONDS)
        .build()

    fun client(): SMBClient = SMBClient(config)

    /** A NAS on the network answers in well under a second; one that is off or out of reach never does. */
    private const val PROBE_MS = 3_000

    /** After a failed probe, every call to that NAS fails straight away for this long. */
    private const val DOWN_MS = 30_000L

    /** Host -> when it last failed to answer. */
    private val down = java.util.concurrent.ConcurrentHashMap<String, Long>()

    /**
     * Throws quickly when [host] can't be reached, instead of letting smbj wait 20 seconds per try.
     * A NAS that is off would otherwise hold up every screen that reads the saved folders.
     */
    fun checkReachable(host: String, now: Long = System.currentTimeMillis()) {
        down[host]?.let { at ->
            if (now - at < DOWN_MS) throw IOException("$host is not answering")
            down.remove(host, at)
        }
        try {
            java.net.Socket().use { it.connect(java.net.InetSocketAddress(host, 445), PROBE_MS) }
        } catch (e: IOException) {
            down[host] = now
            throw IOException("$host is not answering", e)
        }
    }

    /** The NAS answered (or was signed in to again): stop treating it as down. */
    fun markUp(host: String) {
        down.remove(host)
    }

    /**
     * Login details. A blank user signs in as guest.
     * "WORKGROUP\\name" and "name@domain" set the domain.
     */
    fun auth(user: String, password: String, domain: String? = null): AuthenticationContext {
        val u = user.trim()
        if (u.isEmpty()) return AuthenticationContext.guest()
        return when {
            '\\' in u -> AuthenticationContext(u.substringAfter('\\'), password.toCharArray(), u.substringBefore('\\'))
            '@' in u && domain == null -> AuthenticationContext(u.substringBefore('@'), password.toCharArray(), u.substringAfter('@'))
            else -> AuthenticationContext(u, password.toCharArray(), domain)
        }
    }
}

/** One line of a NAS folder. A file's date is when its contents last changed: a NAS's "change time" also moves on a rename. */
internal fun nasEntry(base: String, f: FileIdBothDirectoryInformation): FileEntry {
    val isDir = (f.fileAttributes and FileAttributes.FILE_ATTRIBUTE_DIRECTORY.value) != 0L
    return FileEntry(
        path = join(base, f.fileName),
        name = f.fileName,
        isDir = isDir,
        sizeBytes = if (isDir) 0 else f.endOfFile,
        modifiedMillis = f.lastWriteTime.toEpochMillis(),
    )
}

/** A folder on an SMB share (e.g. a UGREEN or Synology NAS). */
class SmbFileSystem(
    private val host: String,
    private val shareName: String,
    private val user: String,
    private val password: String,
    private val basePath: String = "",
    private val domain: String? = null,
) : RootBackend {

    override val root: String = "smb://$host/$shareName/${basePath.trim('/')}"

    private val client = Smb.client()
    private var share: DiskShare? = null

    @Synchronized
    private fun share(): DiskShare {
        // A NAS drops idle connections; only reuse one that is still really open.
        share?.takeIf { runCatching { it.isConnected && it.treeConnect.session.connection.isConnected }.getOrDefault(false) }
            ?.let { return it }
        share = null
        Smb.checkReachable(host)
        val connection = client.connect(host)
        val session = connection.authenticate(Smb.auth(user, password, domain))
        return (session.connectShare(shareName) as DiskShare).also { share = it }
    }

    /** Runs [block]; if the connection broke (not a "no" from the NAS), reconnects once and tries again. */
    private fun <T> retrying(block: () -> T): T = try {
        block()
    } catch (e: com.hierynomus.mssmb2.SMBApiException) {
        throw e
    } catch (e: Exception) {
        synchronized(this) { share = null }
        block()
    }

    /** Place-relative path to a share path ("a/b" -> "base\a\b"). Refuses "..". */
    private fun p(path: String): String {
        val clean = path.trim('/')
        if (clean.split('/').any { it == ".." }) throw SecurityException("Bad path: $path")
        return listOf(basePath.trim('/'), clean).filter { it.isNotEmpty() }.joinToString("\\") { it.replace('/', '\\') }
    }

    private fun isFile(sp: String) = runCatching { share().fileExists(sp) }.getOrDefault(false)
    private fun isFolder(sp: String) = runCatching { share().folderExists(sp) }.getOrDefault(false)

    override fun list(path: String): List<FileEntry> {
        val base = path.trim('/')
        return share().list(p(path))
            .filter { it.fileName != "." && it.fileName != ".." && !it.fileName.startsWith(".") }
            .map { nasEntry(base, it) }
    }

    override fun hiddenIn(path: String): List<String> = share().list(p(path)).map { it.fileName }
        .filter { it.startsWith(".") && it != "." && it != ".." && !isSystemLeftover(it) }

    override fun info(path: String): FileEntry? {
        val sp = p(path)
        if (!isFile(sp) && !isFolder(sp)) return null
        val fi = share().getFileInformation(sp)
        val isDir = fi.standardInformation.isDirectory
        return FileEntry(
            path = path.trim('/'),
            name = path.trim('/').substringAfterLast('/'),
            isDir = isDir,
            sizeBytes = if (isDir) 0 else fi.standardInformation.endOfFile,
            modifiedMillis = fi.basicInformation.lastWriteTime.toEpochMillis(),
        )
    }

    override fun exists(path: String): Boolean {
        val sp = p(path)
        return sp.isEmpty() || isFile(sp) || isFolder(sp)
    }

    override fun existsOrThrow(path: String): Boolean {
        val sp = p(path)
        return sp.isEmpty() || retrying { share().fileExists(sp) } || retrying { share().folderExists(sp) }
    }

    override fun mkdirs(path: String) = retrying { mkdirsOnce(path) }

    private fun mkdirsOnce(path: String) {
        var current = ""
        path.trim('/').split('/').filter { it.isNotEmpty() }.forEach { seg ->
            current = join(current, seg)
            val sp = p(current)
            if (!isFolder(sp)) share().mkdir(sp)
        }
    }

    override fun move(from: String, to: String) {
        // A NAS ignores case too: "photo.jpg" -> "Photo.jpg" finds the file itself. The rename
        // below never replaces anything, so a different file with that name still stops it.
        val caseOnly = from != to && from.equals(to, ignoreCase = true)
        if (!caseOnly && exists(to)) throw IOException("Already exists: $to")
        val parent = parentOf(to)
        if (parent.isNotEmpty()) mkdirs(parent)
        val src = p(from)
        val options = if (isFolder(src)) {
            EnumSet.of(SMB2CreateOptions.FILE_DIRECTORY_FILE)
        } else {
            EnumSet.of(SMB2CreateOptions.FILE_NON_DIRECTORY_FILE)
        }
        share().open(
            src,
            EnumSet.of(AccessMask.DELETE, AccessMask.GENERIC_READ),
            null,
            SMB2ShareAccess.ALL,
            SMB2CreateDisposition.FILE_OPEN,
            options,
        ).use { it.rename(p(to)) }
    }

    fun openRandom(path: String): RandomReader {
        val file = retrying {
            share().openFile(
                p(path),
                EnumSet.of(AccessMask.GENERIC_READ),
                null,
                SMB2ShareAccess.ALL,
                SMB2CreateDisposition.FILE_OPEN,
                null,
            )
        }
        val total = file.fileInformation.standardInformation.endOfFile
        return object : RandomReader {
            override val size: Long = total
            override fun readAt(position: Long, buffer: ByteArray, offset: Int, length: Int): Int =
                file.read(buffer, position, offset, length)
            override fun close() = file.close()
        }
    }

    override fun openIn(path: String): InputStream = retrying {
        val file = share().openFile(
            p(path),
            EnumSet.of(AccessMask.GENERIC_READ),
            null,
            SMB2ShareAccess.ALL,
            SMB2CreateDisposition.FILE_OPEN,
            null,
        )
        object : FilterInputStream(file.inputStream) {
            override fun close() {
                try {
                    super.close()
                } finally {
                    file.close()
                }
            }
        }
    }

    override fun openOut(path: String): OutputStream = retrying {
        val file = share().openFile(
            p(path),
            EnumSet.of(AccessMask.GENERIC_WRITE),
            null,
            SMB2ShareAccess.ALL,
            SMB2CreateDisposition.FILE_CREATE,
            null,
        )
        object : FilterOutputStream(file.outputStream) {
            override fun write(b: ByteArray, off: Int, len: Int) = out.write(b, off, len)
            override fun close() {
                try {
                    super.close()
                } finally {
                    file.close()
                }
            }
        }
    }

    override fun delete(path: String) {
        val sp = p(path)
        if (sp.isEmpty() || path.trim('/').isEmpty()) throw SecurityException("Refusing to delete the place itself")
        if (isFolder(sp)) share().rmdir(sp, true) else share().rm(sp)
    }

    override fun freeBytes(path: String): Long? = runCatching { share().shareInformation.freeSpace }.getOrNull()

    /** Not recursive, so the NAS refuses if anything (hidden files too) is inside. */
    override fun removeEmptyFolder(path: String): Boolean {
        val sp = p(path)
        if (path.trim('/').isEmpty() || !isFolder(sp)) return false
        return runCatching { share().rmdir(sp, false) }.isSuccess
    }

    /** Quick connection check for the settings screen. */
    fun test(): String = runCatching {
        val n = list("").size
        "Connected. $n items found."
    }.getOrElse { "Failed: ${it.message ?: it::class.simpleName}" }
}
