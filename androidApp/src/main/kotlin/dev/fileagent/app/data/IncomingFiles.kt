package dev.fileagent.app.data

import android.app.Application
import android.content.ContentUris
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import dev.fileagent.app.PlaceConfig
import dev.fileagent.app.PlaceType
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.InputStream

/**
 * A file another app handed to File Agent, from its "Open with" or "Share" menu.
 * The other app only lends it to read. [uri] is the link it sent.
 */
data class IncomingFile(
    val uri: String,
    val name: String,
    val size: Long? = null,
    /** Where it is in the saved places ("Pictures/IMG_1.jpg"), when one of them holds it. */
    val placePath: String? = null,
    /** Its folder on the phone, from the top of storage ("WhatsApp/Media"), when that can be told. */
    val folder: String? = null,
)

/** Files from other apps. All calls block or suspend: run them off the main thread. */
interface IncomingFiles {
    /** Names, sizes and where each file is. A file that can't be read still comes back, with what is known. */
    fun describe(uris: List<String>): List<IncomingFile>

    /** A copy in the app's cache for the viewer (the real file when it is on the phone). [onProgress] gets 0..100. */
    suspend fun viewCopy(file: IncomingFile, onProgress: (Int) -> Unit): File

    /**
     * Copies the files into Download/From other apps, and makes that folder a place if no place
     * holds it. Returns the copies, with their place paths. The originals aren't touched. If one
     * can't be copied it throws, and none are left behind.
     */
    fun saveCopies(files: List<IncomingFile>): List<IncomingFile>

    /**
     * Saves each file's folder as a place, unless a place holds it already. Returns the files
     * with their place paths; ones whose folder isn't known come back as they were.
     */
    fun addFolders(files: List<IncomingFile>): List<IncomingFile>

    companion object {
        /** Where copies of files from other apps go, from the top of storage. */
        const val COPIES_FOLDER = "Download/From other apps"

        /** The part of File Agent's own file links that points at shared storage (res/xml/file_paths.xml). */
        const val OWN_SHARED_ROOT = "storage"

        /** The viewer copies files up to this size; bigger ones can still be asked about or saved. */
        const val MAX_VIEW_BYTES = 300L * 1024 * 1024

        /** [rel] (from the top of storage) as a place path, using the place that holds it most closely. */
        fun placePathFor(rel: String, places: List<PlaceConfig>): String? {
            val path = rel.trim('/')
            val best = places.filter { it.type == PlaceType.Local }
                .filter { p ->
                    val lp = p.localPath.trim('/')
                    lp.isEmpty() || path == lp || path.startsWith("$lp/")
                }
                .maxByOrNull { it.localPath.trim('/').length } ?: return null
            val lp = best.localPath.trim('/')
            val rest = if (lp.isEmpty()) path else path.removePrefix(lp).trimStart('/')
            return if (rest.isEmpty()) best.name else "${best.name}/$rest"
        }

        /** A place name for [folder] that isn't taken: its last part, then "Name 2", "Name 3"... */
        fun newPlaceName(folder: String, taken: Collection<String>): String {
            val base = folder.trim('/').substringAfterLast('/').ifBlank { "Phone" }
            if (base !in taken) return base
            var n = 2
            while ("$base $n" in taken) n++
            return "$base $n"
        }

        /**
         * True when File Agent may read the link another app sent. A file link must point into
         * shared storage ([storageRoot]). A link to File Agent's own file provider must be one of
         * its shared storage files ("storage/..."): the provider can also reach the app's private
         * files (chats, account), and another app could otherwise send such a link to get them
         * saved to Download or sent to the AI.
         * [canonical] resolves "..", links and the like, so a path can't sneak out of storage.
         */
        fun mayRead(
            scheme: String?,
            authority: String?,
            path: String?,
            ownPackage: String,
            storageRoot: String,
            canonical: (String) -> String = { File(it).canonicalPath },
        ): Boolean = when (scheme) {
            "file" -> path != null &&
                runCatching { canonical(path).startsWith(canonical(storageRoot).trimEnd('/') + "/") }.getOrDefault(false)
            "content" -> {
                // Android drops a user number in front ("0@name"), so the name after it is the one that counts.
                val provider = authority.orEmpty().substringAfterLast('@')
                when {
                    provider.isBlank() -> false
                    provider == ownPackage || provider.startsWith("$ownPackage.") ->
                        path.orEmpty().trimStart('/').substringBefore('/') == OWN_SHARED_ROOT
                    else -> true
                }
            }
            else -> false
        }

        /** [name], or "name (2).ext", "name (3).ext"... whichever is free. */
        fun freeName(name: String, exists: (String) -> Boolean): String {
            if (!exists(name)) return name
            val dot = name.lastIndexOf('.').takeIf { it > 0 }
            val stem = if (dot == null) name else name.substring(0, dot)
            val ext = if (dot == null) "" else name.substring(dot)
            var n = 2
            while (exists("$stem ($n)$ext")) n++
            return "$stem ($n)$ext"
        }

        /** Adds a place for each folder no place holds yet. Returns the new list (the same one if nothing changed). */
        fun withFolders(folders: Collection<String>, places: List<PlaceConfig>): List<PlaceConfig> {
            var list = places
            folders.map { it.trim('/') }.filter { it.isNotEmpty() }.distinct().forEach { f ->
                if (placePathFor(f, list) == null) {
                    list = list + PlaceConfig(name = newPlaceName(f, list.map { it.name }), type = PlaceType.Local, localPath = f)
                }
            }
            return list
        }
    }
}

class GraphIncomingFiles(
    private val app: Application,
    private val places: PlacesRepository,
    private val storage: File = Environment.getExternalStorageDirectory(),
) : IncomingFiles {
    private val resolver get() = app.contentResolver

    override fun describe(uris: List<String>) = uris.map(::describeOne)

    private fun mayRead(uri: Uri) =
        IncomingFiles.mayRead(uri.scheme, uri.authority, uri.path, app.packageName, storage.absolutePath)

    private fun describeOne(link: String): IncomingFile {
        val uri = Uri.parse(link)
        // A link File Agent won't read: keep only the name it shows.
        if (!mayRead(uri)) return IncomingFile(link, uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { null } ?: "file")
        var name: String? = null
        var size: Long? = null
        if (uri.scheme == "file") {
            uri.path?.let { File(it) }?.let {
                name = it.name
                size = it.length().takeIf { _ -> it.isFile }
            }
        } else {
            runCatching {
                resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                    if (c.moveToFirst()) {
                        name = c.getString(0)
                        size = if (c.isNull(1)) null else c.getLong(1)
                    }
                }
            }
        }
        val real = runCatching { realFile(uri, name, size) }.getOrNull()
        val rel = real?.let { relative(it) }
        return IncomingFile(
            uri = link,
            name = name ?: real?.name ?: uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { null } ?: "file",
            size = size ?: real?.length(),
            placePath = rel?.let { IncomingFiles.placePathFor(it, places.places.value) },
            folder = rel?.substringBeforeLast('/', "")?.ifEmpty { null },
        )
    }

    /** The file on the phone behind [uri], when it can be told and it is in shared storage. */
    private fun realFile(uri: Uri, name: String?, size: Long?): File? {
        val candidates = buildList {
            if (uri.scheme == "file") uri.path?.let { add(File(it)) }
            if (uri.scheme == "content") {
                if (DocumentsContract.isDocumentUri(app, uri)) {
                    val id = DocumentsContract.getDocumentId(uri)
                    when (uri.authority) {
                        "com.android.externalstorage.documents" ->
                            if (id.startsWith("primary:")) add(File(storage, id.removePrefix("primary:")))
                        "com.android.providers.media.documents" -> {
                            val type = id.substringBefore(':')
                            val n = id.substringAfter(':').toLongOrNull()
                            val base = when (type) {
                                "image" -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                                "video" -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                                "audio" -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
                                else -> MediaStore.Files.getContentUri("external")
                            }
                            if (n != null) dataColumn(ContentUris.withAppendedId(base, n))?.let { add(File(it)) }
                        }
                        "com.android.providers.downloads.documents" ->
                            if (id.startsWith("raw:")) add(File(id.removePrefix("raw:")))
                    }
                }
                // Gallery and file manager links often carry the path.
                dataColumn(uri)?.let { add(File(it)) }
                val path = uri.path.orEmpty()
                val root = storage.absolutePath
                val at = path.indexOf(root)
                if (at >= 0) add(File(path.substring(at)))
                // Links like content://app.files/external/WhatsApp/Media/x.jpg: try the tail under storage.
                val parts = uri.pathSegments
                for (i in 1 until parts.size) add(File(storage, parts.drop(i).joinToString("/")))
            }
        }
        val root = storage.canonicalFile
        return candidates.firstOrNull { f ->
            runCatching {
                val c = f.canonicalFile
                c.isFile && c.path.startsWith(root.path + "/") &&
                    (size == null || c.length() == size) && (name == null || c.name == name)
            }.getOrDefault(false)
        }?.canonicalFile
    }

    private fun dataColumn(uri: Uri): String? = runCatching {
        @Suppress("DEPRECATION")
        val col = MediaStore.MediaColumns.DATA
        resolver.query(uri, arrayOf(col), null, null, null)?.use { c ->
            if (c.moveToFirst() && !c.isNull(0)) c.getString(0) else null
        }
    }.getOrNull()

    private fun relative(file: File): String? {
        val root = storage.canonicalFile.path
        return file.path.takeIf { it.startsWith("$root/") }?.removePrefix("$root/")
    }

    private fun open(file: IncomingFile): InputStream {
        val uri = Uri.parse(file.uri)
        if (!mayRead(uri)) throw SecurityException("Can't read it")
        return if (uri.scheme == "file") File(uri.path!!).inputStream() else resolver.openInputStream(uri) ?: error("Can't read it")
    }

    override suspend fun viewCopy(file: IncomingFile, onProgress: (Int) -> Unit): File {
        val total = file.size
        if (total != null && total > IncomingFiles.MAX_VIEW_BYTES) error("Too big to show here")
        // On the phone already: show the file itself, no copy.
        dataPathOf(file)?.let { return it }
        val dir = File(app.cacheDir, "incoming").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() } // one at a time
        val out = File(dir, file.name.replace('/', '_'))
        open(file).use { input ->
            out.outputStream().use { o ->
                val buf = ByteArray(256 * 1024)
                var done = 0L
                var shown = -1
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val n = input.read(buf)
                    if (n < 0) break
                    o.write(buf, 0, n)
                    done += n
                    if (done > IncomingFiles.MAX_VIEW_BYTES) error("Too big to show here")
                    val pct = if (total != null && total > 0) (done * 100 / total).toInt().coerceIn(0, 100) else 0
                    if (pct != shown) {
                        shown = pct
                        onProgress(pct)
                    }
                }
            }
        }
        return out
    }

    private fun dataPathOf(file: IncomingFile): File? = runCatching { realFile(Uri.parse(file.uri), file.name, file.size) }.getOrNull()

    override fun saveCopies(files: List<IncomingFile>): List<IncomingFile> {
        val dir = File(storage, IncomingFiles.COPIES_FOLDER).apply { mkdirs() }
        val made = mutableListOf<File>()
        try {
            files.forEach { f ->
                val out = File(dir, IncomingFiles.freeName(f.name.replace('/', '_')) { File(dir, it).exists() })
                open(f).use { input ->
                    made += out
                    out.outputStream().use { input.copyTo(it, 256 * 1024) }
                }
            }
        } catch (e: Exception) {
            // All or none: copies left from this try would be doubled ("a (2).jpg") by the next one.
            made.forEach { it.delete() }
            throw e
        }
        val list = IncomingFiles.withFolders(listOf(IncomingFiles.COPIES_FOLDER), places.places.value)
        if (list != places.places.value) places.set(list)
        return made.map { out ->
            val rel = "${IncomingFiles.COPIES_FOLDER}/${out.name}"
            IncomingFile(Uri.fromFile(out).toString(), out.name, out.length(), IncomingFiles.placePathFor(rel, list), IncomingFiles.COPIES_FOLDER)
        }
    }

    override fun addFolders(files: List<IncomingFile>): List<IncomingFile> {
        val folders = files.filter { it.placePath == null }.mapNotNull { it.folder }
        val list = IncomingFiles.withFolders(folders, places.places.value)
        if (list != places.places.value) places.set(list)
        return files.map { f ->
            if (f.placePath != null || f.folder == null) f else f.copy(placePath = IncomingFiles.placePathFor("${f.folder}/${f.name}", list))
        }
    }
}
