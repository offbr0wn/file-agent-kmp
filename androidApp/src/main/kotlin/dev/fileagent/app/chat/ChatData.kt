package dev.fileagent.app.chat

import dev.fileagent.app.ChatStatus
import android.app.Application
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.provider.OpenableColumns
import dev.fileagent.agent.ExecutionResult
import dev.fileagent.agent.PictureClue
import dev.fileagent.agent.Plan
import dev.fileagent.agent.PlanExecutor
import dev.fileagent.agent.UndoBatch
import dev.fileagent.app.AgentRunner
import dev.fileagent.app.AppGraph
import dev.fileagent.app.PictureClues
import dev.fileagent.app.PlaceConfig
import dev.fileagent.app.RunState
import dev.fileagent.app.pictureHash
import dev.fileagent.fs.FileEntry
import dev.fileagent.rules.RuleSorter
import dev.fileagent.rules.TidyCheck
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

/** The open chat, run in the background so it survives leaving the screen. */
interface ChatSession {
    val state: StateFlow<RunState>

    /** Folders the AI asked to open in the Files tab ("" is the Files home). */
    val folderRequests: Flow<String>

    fun newChat()

    fun openChat(id: String)

    fun deleteChat(id: String)

    fun renameChat(title: String)

    fun setPlaces(names: List<String>)

    /** [shared]: place paths of files another app shared, shown with the message and told to the AI. */
    fun send(text: String, images: List<String>, shared: List<String> = emptyList())

    /** [outcome] is [ChatStatus.Applied] or [ChatStatus.Discarded]. [undoAt] goes on the result note, so its change can be undone from it. */
    fun planDone(outcome: ChatStatus, note: String, undoAt: Long? = null, made: List<String> = emptyList())

    fun setPicked(index: Int, picked: List<String>)

    /** [tidy] is the reply shown when the plan moves nothing, saying why the folder is already tidy. */
    fun showQuickPlan(request: String, plan: Plan, tidy: String? = null)

    fun addNote(note: String)
}

class RunnerSession(private val runner: AgentRunner) : ChatSession {
    override val state get() = runner.state

    override val folderRequests get() = runner.folderRequests

    override fun newChat() = runner.newChat()

    override fun openChat(id: String) = runner.openChat(id)

    override fun deleteChat(id: String) = runner.deleteChat(id)

    override fun renameChat(title: String) = runner.renameChat(title)

    override fun setPlaces(names: List<String>) = runner.setPlaces(names)

    override fun send(text: String, images: List<String>, shared: List<String>) {
        runner.send(text, images, shared)
    }

    override fun planDone(outcome: ChatStatus, note: String, undoAt: Long?, made: List<String>) = runner.planDone(outcome, note, undoAt, made)

    override fun setPicked(index: Int, picked: List<String>) = runner.setPicked(index, picked)

    override fun showQuickPlan(request: String, plan: Plan, tidy: String?) = runner.showQuickPlan(request, plan, tidy)

    override fun addNote(note: String) = runner.addNote(note)
}

/** File work the chat does on the saved places. All calls block: run them off the main thread. */
interface ChatFiles {
    /** Folders at the top of the phone's storage, for the first-run guide. */
    fun phoneFolders(): List<String>

    /** For file tiles: the real file on the phone, if the path is a phone path. */
    fun localFileFor(placePath: String): File?

    /** A sort-by-type plan for [place], or null when it can't be read. */

    /** [place] is a place name or a folder inside one ("Downloads/Old"). */
    fun quickSortPlan(place: String): Plan?

    /** What [place] holds, to explain why Quick sort found nothing to move. */
    fun tidyCheck(place: String): TidyCheck?

    /** Counts for the home screen, from the files right inside [place]. Null when it can't be read. */
    fun homeStats(place: String): HomeStats?

    /** Looks for copies, big old files and installers in [place] and its folders. Null when it can't be read. */
    fun freeSpace(place: String, kinds: Set<SpaceKind>, onProgress: (SpaceProgress) -> Unit): FreeSpaceFind?

    /** [onBytes] gets (done, total) bytes while a zip or unzip runs, and may throw to stop it. */
    fun apply(plan: Plan, onProgress: (Int) -> Unit, onBytes: (Long, Long) -> Unit = { _, _ -> }): ExecutionResult

    /** Puts a batch back. Returns what couldn't be undone. */
    fun undo(batch: UndoBatch): List<String>

    /** Copies a picked picture into the app, shrunk for the AI. Returns its path, or null. */
    fun savePicture(uri: Uri): String?

    /** Connects to [place] and says what it found. */
    fun testPlace(place: PlaceConfig): String
}

class GraphChatFiles(private val app: Application, private val graph: AppGraph) : ChatFiles {
    override fun phoneFolders() = graph.phoneFolders()

    override fun localFileFor(placePath: String) = graph.localFileFor(placePath)

    override fun quickSortPlan(place: String) = runCatching {
        RuleSorter(graph.placesFs(listOf(place.substringBefore('/'))), minAgeMillis = 0).plan(place, System.currentTimeMillis())
    }.getOrNull()

    override fun tidyCheck(place: String) = runCatching {
        RuleSorter(graph.placesFs(listOf(place.substringBefore('/'))), minAgeMillis = 0).tidyCheck(place)
    }.getOrNull()

    override fun homeStats(place: String) = runCatching {
        HomeStats.of(graph.placesFs(listOf(place.substringBefore('/'))).list(place))
    }.getOrNull()

    override fun freeSpace(place: String, kinds: Set<SpaceKind>, onProgress: (SpaceProgress) -> Unit) = runCatching {
        val fs = graph.placesFs(listOf(place.substringBefore('/')))
        FreeSpaceScanner(fs::list, fs::openIn).scan(place, kinds, onProgress)
    }.getOrNull()

    override fun apply(plan: Plan, onProgress: (Int) -> Unit, onBytes: (Long, Long) -> Unit) =
        PlanExecutor(graph.placesFs()).apply(plan, System.currentTimeMillis(), { i, _ -> onProgress(i) }, onBytes)

    override fun undo(batch: UndoBatch) = PlanExecutor(graph.placesFs()).undo(batch, System.currentTimeMillis())

    /**
     * Shrunk to 1568 px on the long side (the size the AI reads best) and saved as JPEG. The original's
     * name, size and look are kept beside it, so the AI can find where the picture is saved.
     */
    override fun savePicture(uri: Uri): String? = runCatching {
        val src = ImageDecoder.createSource(app.contentResolver, uri)
        var fullW = 0
        var fullH = 0
        val bmp = ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
            val w = info.size.width
            val h = info.size.height
            fullW = w
            fullH = h
            val scale = minOf(1f, 1568f / maxOf(w, h))
            if (scale < 1f) decoder.setTargetSize((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1))
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        val dir = File(app.filesDir, "chat-images").apply { mkdirs() }
        val file = File(dir, "${System.currentTimeMillis()}-${(1000..9999).random()}.jpg")
        file.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        val (name, size) = originalNameAndSize(uri)
        PictureClues.save(file, PictureClue(name, size, fullW.takeIf { it > 0 }, fullH.takeIf { it > 0 }, runCatching { pictureHash(bmp) }.getOrNull()))
        bmp.recycle()
        file.absolutePath
    }.getOrNull()

    private fun originalNameAndSize(uri: Uri): Pair<String?, Long?> = runCatching {
        app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (!c.moveToFirst()) return@use null to null
            val n = c.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 }?.let { c.getString(it) }
            val sz = c.getColumnIndex(OpenableColumns.SIZE).takeIf { it >= 0 && !c.isNull(it) }?.let { c.getLong(it) }
            n to sz
        }
    }.getOrNull() ?: (null to null)

    override fun testPlace(place: PlaceConfig) = runCatching {
        val n = graph.backendFor(place).list("").size
        "${place.name}: connected, $n items found."
    }.getOrElse { "${place.name}: failed (${it.message ?: it::class.simpleName})" }
}

/** Facts the AI keeps across chats. */
interface MemoryStore {
    fun load(): List<String>

    fun add(fact: String)

    fun remove(fact: String)
}

class GraphMemory(private val graph: AppGraph) : MemoryStore {
    override fun load() = graph.loadMemory()

    override fun add(fact: String) = graph.addMemory(fact)

    override fun remove(fact: String) = graph.removeMemory(fact)
}

/** What the home screen counts in a folder. Only files right inside it, like Quick sort. */
data class HomeStats(
    /** Files Quick sort would move. */
    val toSort: Int,
    /** App installers (.apk and friends). */
    val installers: Int,
    /** Extra copies: files with the same size and name, ignoring a " (1)" style suffix. */
    val duplicates: Int,
    /** Files of 100 MB or more not changed for 6 months, as Free up space finds them. */
    val bigFiles: Int,
) {
    companion object {
        const val BIG_FILE = 100L * 1024 * 1024
        private val INSTALLERS = setOf("apk", "apks", "xapk")
        private val COPY_SUFFIX = Regex("""\s*[(\[]\d+[)\]]$""")

        fun of(entries: List<FileEntry>, now: Long = System.currentTimeMillis()): HomeStats {
            val files = entries.filter { !it.isDir && !it.name.startsWith(".") }
            val duplicates = files.filter { it.sizeBytes > 0 }
                .groupBy { it.sizeBytes to baseName(it.name) }
                .values.sumOf { it.size - 1 }
            return HomeStats(
                toSort = files.size,
                installers = files.count { it.extension in INSTALLERS },
                duplicates = duplicates,
                bigFiles = files.count { it.sizeBytes >= BIG_FILE && now - it.modifiedMillis >= FreeSpaceScanner.OLD_MILLIS },
            )
        }

        /** "photo (1).jpg" and "photo.jpg" share "photo.jpg". */
        private fun baseName(name: String): String {
            val dot = name.lastIndexOf('.')
            val stem = if (dot > 0) name.substring(0, dot) else name
            val ext = if (dot > 0) name.substring(dot) else ""
            return (stem.replace(COPY_SUFFIX, "") + ext).lowercase()
        }
    }
}
