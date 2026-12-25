package dev.fileagent.app.chat

import dev.fileagent.agent.BIN_FOLDER
import dev.fileagent.agent.JunkFile
import dev.fileagent.agent.JunkFinder
import dev.fileagent.agent.JunkKind
import dev.fileagent.agent.Plan
import dev.fileagent.agent.PlannedAction
import dev.fileagent.fs.FileEntry
import java.io.InputStream
import java.security.MessageDigest

/** The three things Free up space looks for. [key] is saved in plan reasons, so keep it. */
enum class SpaceKind(val key: String) {
    /** Extra copies of a file: same size and same bytes inside. */
    Copies("copy"),

    /** 100 MB or more, not changed for 6 months. */
    BigOld("big"),

    /** App installers (.apk and friends). */
    Installers("apk"),
    ;

    companion object {
        fun from(key: String) = entries.firstOrNull { it.key == key }
    }
}

/** One set of identical files: [keep] stays, [extras] can go. */
data class CopySet(val keep: FileEntry, val extras: List<FileEntry>)

/** What Free up space found in [place]. */
data class FreeSpaceFind(
    val place: String,
    /** Files looked at. */
    val scanned: Int,
    val copies: List<CopySet> = emptyList(),
    val bigOld: List<FileEntry> = emptyList(),
    val installers: List<FileEntry> = emptyList(),
) {
    val isEmpty get() = copies.isEmpty() && bigOld.isEmpty() && installers.isEmpty()

    /** Every file to the bin, copies first. Each reason carries what the card needs (see [SpaceItem]). */
    fun toPlan(): Plan {
        val actions = copies.flatMap { set -> set.extras.map { del(it, SpaceKind.Copies, set.keep.path) } } +
            bigOld.map { del(it, SpaceKind.BigOld, it.modifiedMillis.toString()) } +
            installers.map { del(it, SpaceKind.Installers, "") }
        val n = actions.size
        return Plan(REQUEST, "$n ${if (n == 1) "file" else "files"} to the bin from ${place.substringAfterLast('/')}", actions)
    }

    private fun del(f: FileEntry, kind: SpaceKind, extra: String) =
        PlannedAction.Delete(f.path, "$PREFIX|${kind.key}|${f.sizeBytes}|$extra")

    companion object {
        const val REQUEST = "Free up space"
        internal const val PREFIX = "space"
    }
}

/**
 * One file on a Free up space plan, read back from its action. [keep] is the copy that stays
 * (copies only), [modified] when it last changed (big old files only).
 */
data class SpaceItem(val path: String, val kind: SpaceKind, val size: Long, val keep: String?, val modified: Long?) {
    companion object {
        fun of(a: PlannedAction): SpaceItem? {
            if (a !is PlannedAction.Delete) return null
            val parts = a.reason.split('|', limit = 4)
            if (parts.size < 4 || parts[0] != FreeSpaceFind.PREFIX) return null
            val kind = SpaceKind.from(parts[1]) ?: return null
            return SpaceItem(
                a.path,
                kind,
                parts[2].toLongOrNull() ?: 0L,
                parts[3].takeIf { kind == SpaceKind.Copies && it.isNotEmpty() },
                parts[3].toLongOrNull().takeIf { kind == SpaceKind.BigOld },
            )
        }

        /** True for a plan made by Free up space. */
        fun isSpacePlan(plan: Plan?) = plan != null && plan.actions.isNotEmpty() && plan.actions.all { of(it) != null }
    }
}

/** How far a check has got, for the Checking card. */
data class SpaceProgress(
    /** Files looked at so far. */
    val files: Int = 0,
    /** The walk is done; now reading look-alike files. */
    val listed: Boolean = false,
    /** Files with the same size as another, which must be read to tell. */
    val lookAlikes: Int = 0,
    /** Look-alikes read so far. */
    val compared: Int = 0,
)

/**
 * Finds what can go to free space, with no AI. Walks [place] and every folder in it (not the
 * bin or hidden files). Copies are found by reading files: only files sharing a size are read,
 * first their start, then all of them, so photo.jpg and photo (1).jpg only count if they match.
 */
class FreeSpaceScanner(
    private val list: (String) -> List<FileEntry>,
    private val open: (String) -> InputStream,
    private val now: Long = System.currentTimeMillis(),
    private val maxFiles: Int = MAX_FILES,
    private val installerTypes: Set<String> = INSTALLERS,
) {
    fun scan(place: String, kinds: Set<SpaceKind> = SpaceKind.entries.toSet(), onProgress: (SpaceProgress) -> Unit = {}): FreeSpaceFind {
        val files = walk(place, onProgress)
        // Every installer can go, so its copies are not a set where one stays.
        val (installers, others) = files.partition { SpaceKind.Installers in kinds && it.extension in installerTypes }
        val copies = if (SpaceKind.Copies in kinds) copies(others, files.size, onProgress) else emptyList()
        // Neither the extras nor the copy that stays: the card says that one is kept.
        val inCopies = copies.flatMap { s -> s.extras + s.keep }.map { it.path }.toSet()
        val bigOld = if (SpaceKind.BigOld in kinds) {
            others.filter {
                it.path !in inCopies &&
                    it.extension !in installerTypes &&
                    it.sizeBytes >= BIG &&
                    now - it.modifiedMillis >= OLD_MILLIS
            }
                .sortedByDescending { it.sizeBytes }
        } else {
            emptyList()
        }
        return FreeSpaceFind(place, files.size, copies, bigOld, installers.sortedByDescending { it.sizeBytes })
    }

    private fun walk(place: String, onProgress: (SpaceProgress) -> Unit): List<FileEntry> {
        val out = mutableListOf<FileEntry>()
        val todo = ArrayDeque(listOf(place))
        while (todo.isNotEmpty() && out.size < maxFiles) {
            val dir = todo.removeFirst()
            val entries = runCatching { list(dir) }.getOrDefault(emptyList())
            for (e in entries) {
                if (e.name.startsWith(".")) continue
                if (e.isDir) {
                    if (e.name != BIN_FOLDER) todo += e.path
                } else {
                    out += e
                }
            }
            onProgress(SpaceProgress(files = out.size))
        }
        return out.take(maxFiles)
    }

    /** [scanned] is how many files the whole check looked at, for the progress line. */
    private fun copies(files: List<FileEntry>, scanned: Int, onProgress: (SpaceProgress) -> Unit): List<CopySet> {
        val sameSize = files.filter { it.sizeBytes > 0 }.groupBy { it.sizeBytes }.values.filter { it.size > 1 }
        val total = sameSize.sumOf { it.size }
        var done = 0
        onProgress(SpaceProgress(scanned, listed = true, lookAlikes = total))
        val sets = mutableListOf<CopySet>()
        for (group in sameSize) {
            // The start first: most look-alikes differ there, so big files are rarely read in full.
            val byStart = group.groupBy { digest(it.path, START_BYTES) }
            for ((start, alike) in byStart) {
                if (start == null || alike.size < 2) continue
                val whole = alike.first().sizeBytes <= START_BYTES
                val byAll = if (whole) {
                    mapOf(start to alike)
                } else {
                    alike.groupBy { digest(it.path, Long.MAX_VALUE) }
                }
                for ((all, same) in byAll) {
                    if (all == null || same.size < 2) continue
                    // Keep the oldest: that is usually the original, with the plain name.
                    val ordered = same.sortedWith(compareBy<FileEntry>({ it.modifiedMillis }, { it.name.length }, { it.path }))
                    sets += CopySet(ordered.first(), ordered.drop(1))
                }
            }
            done += group.size
            onProgress(SpaceProgress(scanned, listed = true, lookAlikes = total, compared = done))
        }
        return sets.sortedByDescending { s -> s.extras.sumOf { it.sizeBytes } }
    }

    /** SHA-256 of the first [limit] bytes, or null when the file can't be read. */
    private fun digest(path: String, limit: Long): String? = runCatching {
        val md = MessageDigest.getInstance("SHA-256")
        open(path).use { input ->
            val buf = ByteArray(64 * 1024)
            var left = limit
            while (left > 0) {
                val n = input.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                if (n < 0) break
                md.update(buf, 0, n)
                left -= n
            }
        }
        md.digest().joinToString("") { "%02x".format(it) }
    }.getOrNull()

    companion object {
        const val BIG = 100L * 1024 * 1024
        const val OLD_MILLIS = 182L * 24 * 60 * 60 * 1000
        const val START_BYTES = 64L * 1024
        const val MAX_FILES = 20_000
        val INSTALLERS = setOf("apk", "apks", "xapk")
    }
}

/**
 * Lets the AI's clean-up use the same check as Free up space, for extra copies and installers.
 * Big old files are left out: they are not junk. [slow] places (a NAS) are not read for copies.
 */
class SpaceJunkFinder(private val scanner: () -> FreeSpaceScanner, private val slow: (place: String) -> Boolean = { false }) : JunkFinder {
    override suspend fun find(folder: String, kinds: Set<JunkKind>): List<JunkFile> {
        val wanted = buildSet {
            if (JunkKind.Copy in kinds && !slow(folder.substringBefore('/'))) add(SpaceKind.Copies)
            if (JunkKind.Installer in kinds) add(SpaceKind.Installers)
        }
        if (wanted.isEmpty()) return emptyList()
        val found = scanner().scan(folder, wanted)
        return found.copies.flatMap { set -> set.extras.map { JunkFile(it.path, JunkKind.Copy, it.sizeBytes, set.keep.path) } } +
            found.installers.map { JunkFile(it.path, JunkKind.Installer, it.sizeBytes) }
    }
}

/** "2.4 GB", "820 MB", "12 KB": sizes on the Free up space card and its result. */
fun spaceSize(bytes: Long): String = when {
    bytes >= 1L shl 30 -> "%.1f GB".format(bytes / (1L shl 30).toDouble())
    bytes >= 1L shl 20 -> "%.0f MB".format(bytes / (1L shl 20).toDouble())
    bytes >= 1L shl 10 -> "%.0f KB".format(bytes / 1024.0)
    else -> "$bytes B"
}
