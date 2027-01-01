package dev.fileagent.app.bin

import dev.fileagent.agent.BIN_FOLDER
import dev.fileagent.app.AppGraph
import dev.fileagent.fs.RootBackend
import dev.fileagent.fs.join
import dev.fileagent.fs.parentOf

/**
 * One file waiting in a bin. Paths are relative to its [place]:
 * [binPath] is "FileAgent Bin/<deletedAtMillis>/<originalPath>".
 */
data class BinItem(
    val place: String,
    val binPath: String,
    val originalPath: String,
    val sizeBytes: Long,
    val deletedAtMillis: Long,
) {
    val name: String get() = originalPath.substringAfterLast('/')

    /** Where the file came from, as the user sees it: "Download" or "NAS › Photos". */
    val fromFolder: String get() = listOf(place, parentOf(originalPath)).filter { it.isNotEmpty() }.joinToString(" › ") { it.replace("/", " › ") }

    /** The bin path as the plan executor and undo history write it: "<place>/FileAgent Bin/...". */
    val placePath: String get() = join(place, binPath)
}

/** What happened to the files given to [BinStore.putBack]. */
data class PutBackResult(
    /** Place paths the files are back at, e.g. "Download/a.jpg" or "Download/a (2).jpg". */
    val restored: List<String>,
    val failed: List<Pair<BinItem, String>>,
)

/** The bins of every saved place: list, put back, delete for good. Calls block. */
interface BinStore {
    fun list(): List<BinItem>

    fun putBack(items: List<BinItem>): PutBackResult

    /** Returns the files that could not be removed. */
    fun deleteForGood(items: List<BinItem>): List<Pair<BinItem, String>>
}

/** Reads and changes the "FileAgent Bin" folder at the top of each place. */
class PlacesBinStore(private val places: () -> Map<String, RootBackend>) : BinStore {

    override fun list(): List<BinItem> = eachPlace(places().entries.toList()) { (place, b) ->
        if (!b.exists(BIN_FOLDER)) return@eachPlace emptyList()
        b.list(BIN_FOLDER).filter { it.isDir }.flatMap { batch ->
            val at = batch.name.toLongOrNull() ?: return@flatMap emptyList()
            val prefix = "$BIN_FOLDER/${batch.name}/"
            files(b, batch.path).map { f ->
                BinItem(place, f.path, f.path.removePrefix(prefix), f.sizeBytes, at)
            }
        }
    }.flatten().sortedWith(compareByDescending<BinItem> { it.deletedAtMillis }.thenBy { it.originalPath.lowercase() })

    private fun files(b: RootBackend, path: String): List<dev.fileagent.fs.FileEntry> = b.list(path).flatMap {
        if (it.isDir) files(b, it.path) else listOf(it)
    }

    override fun putBack(items: List<BinItem>): PutBackResult {
        val all = places()
        val restored = mutableListOf<String>()
        val failed = mutableListOf<Pair<BinItem, String>>()
        items.forEach { item ->
            runCatching {
                val b = all[item.place] ?: error("${item.place} is not a saved folder any more")
                val target = freePath(b, item.originalPath)
                val parent = parentOf(target)
                if (parent.isNotEmpty()) b.mkdirs(parent)
                b.move(item.binPath, target)
                tidy(b, parentOf(item.binPath))
                join(item.place, target)
            }.onSuccess { restored += it }.onFailure { failed += item to (it.message ?: "failed") }
        }
        return PutBackResult(restored, failed)
    }

    override fun deleteForGood(items: List<BinItem>): List<Pair<BinItem, String>> {
        val all = places()
        val failed = mutableListOf<Pair<BinItem, String>>()
        items.forEach { item ->
            runCatching {
                val b = all[item.place] ?: error("${item.place} is not a saved folder any more")
                b.delete(item.binPath)
                tidy(b, parentOf(item.binPath))
            }.onFailure { failed += item to (it.message ?: "failed") }
        }
        return failed
    }

    /** Removes now-empty folders inside the bin, up to the bin itself (kept). */
    private fun tidy(b: RootBackend, from: String) {
        var p = from
        while (p.startsWith("$BIN_FOLDER/") && b.removeEmptyFolder(p)) p = parentOf(p)
    }

    companion object {
        /** [path], or "name (2).ext", "name (3).ext"… when a file already has that name. */
        fun freePath(b: RootBackend, path: String): String {
            if (!b.exists(path)) return path
            val dir = parentOf(path)
            val name = path.substringAfterLast('/')
            val dot = name.lastIndexOf('.').takeIf { it > 0 }
            val stem = if (dot == null) name else name.substring(0, dot)
            val ext = if (dot == null) "" else name.substring(dot)
            var n = 2
            while (true) {
                val candidate = join(dir, "$stem ($n)$ext")
                if (!b.exists(candidate)) return candidate
                n++
            }
        }

        fun forGraph(graph: AppGraph) = PlacesBinStore { graph.loadPlaces().associate { it.name to graph.backendFor(it) } }
    }
}

/** The bins of the saved places, where deleted files wait for 7 days. Calls block. */
interface Bin {
    /** How many files are in the bins, and their size. */
    fun count(): Pair<Int, Long>

    /**
     * Empties every place's bin. Returns the places whose bin is now empty; a place that failed
     * or was still going at the limit (a NAS that is off) is left out, its files still binned.
     */
    fun empty(): List<String>

    /**
     * Removes bin batches (named by the time they were binned) older than [maxAgeMillis].
     * Returns the batch folders it removed, as place paths ("Download/FileAgent Bin/<time>").
     */
    fun purgeOlderThan(maxAgeMillis: Long, nowMillis: Long): List<String>
}

class PlacesBin(private val places: () -> Map<String, RootBackend>) : Bin {
    override fun count(): Pair<Int, Long> {
        fun walk(b: RootBackend, path: String): Pair<Int, Long> = b.list(path).fold(0 to 0L) { (n, size), e ->
            if (e.isDir) walk(b, e.path).let { (n2, s2) -> n + n2 to size + s2 } else n + 1 to size + e.sizeBytes
        }
        val counts = eachPlace(places().values.toList()) { b ->
            if (b.exists(BIN_FOLDER)) listOf(walk(b, BIN_FOLDER)) else emptyList()
        }.flatten()
        return counts.sumOf { it.first } to counts.sumOf { it.second }
    }

    /** All bins at once, so one slow NAS doesn't make the phone's bins wait. */
    override fun empty(): List<String> = eachPlace(places().entries.toList(), limitMs = EMPTY_LIMIT_MS, stopLate = false) { (place, b) ->
        // A NAS that is off must not pass for one with no bin: its files are still there, and can be undone.
        if (b.existsOrThrow(BIN_FOLDER)) b.delete(BIN_FOLDER)
        listOf(place)
    }.flatten()

    override fun purgeOlderThan(maxAgeMillis: Long, nowMillis: Long): List<String> {
        val cutoff = nowMillis - maxAgeMillis
        val removed = mutableListOf<String>()
        places().forEach { (place, b) ->
            runCatching {
                if (!b.exists(BIN_FOLDER)) return@runCatching
                b.list(BIN_FOLDER).filter { it.isDir && (it.name.toLongOrNull() ?: Long.MAX_VALUE) < cutoff }
                    .forEach { batch -> runCatching { b.delete(batch.path) }.onSuccess { removed += join(place, batch.path) } }
            }
        }
        return removed
    }

    companion object {
        fun forGraph(graph: AppGraph) = PlacesBin { graph.loadPlaces().associate { it.name to graph.backendFor(it) } }
    }
}

/** How long the bin waits for one saved folder (a NAS that is off or slow) before showing the rest. */
internal const val PLACE_LIMIT_MS = 8_000L

/** Emptying waits longer: a big bin on a NAS takes a while, and it keeps going in the background after. */
private const val EMPTY_LIMIT_MS = 60_000L

private val placeReaders = java.util.concurrent.Executors.newCachedThreadPool { r ->
    Thread(r, "bin-reader").apply { isDaemon = true }
}

/**
 * Runs [read] for every place at the same time and returns what came back within [limitMs].
 * A place that fails, or is still going at the limit (a NAS that is off), counts as empty,
 * so one slow folder never keeps the phone's own bins from showing.
 */
internal fun <P, T> eachPlace(
    places: List<P>,
    limitMs: Long = PLACE_LIMIT_MS,
    /** Stop a place still going at the limit (reads); false lets it finish in the background (deletes). */
    stopLate: Boolean = true,
    read: (P) -> List<T>,
): List<List<T>> {
    val jobs = places.map { p -> placeReaders.submit(java.util.concurrent.Callable { read(p) }) }
    val deadline = System.nanoTime() + limitMs * 1_000_000
    return jobs.map { job ->
        try {
            job.get((deadline - System.nanoTime()).coerceAtLeast(0), java.util.concurrent.TimeUnit.NANOSECONDS)
        } catch (e: Exception) {
            if (stopLate) job.cancel(true)
            emptyList()
        }
    }
}
