package dev.fileagent.app.chat

import android.app.Application
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import dev.fileagent.agent.ExecutionResult
import dev.fileagent.agent.Plan
import dev.fileagent.agent.PlanExecutor
import dev.fileagent.agent.UndoBatch
import dev.fileagent.app.AgentRunner
import dev.fileagent.app.AppGraph
import dev.fileagent.app.PlaceConfig
import dev.fileagent.app.RunState
import dev.fileagent.rules.RuleSorter
import kotlinx.coroutines.flow.StateFlow
import java.io.File

/** The open chat, run in the background so it survives leaving the screen. */
interface ChatSession {
    val state: StateFlow<RunState>

    fun newChat()

    fun openChat(id: String)

    fun deleteChat(id: String)

    fun setPlaces(names: List<String>)

    fun send(text: String, images: List<String>)

    fun planDone(outcome: String, note: String)

    fun setPicked(index: Int, picked: List<String>)

    fun showQuickPlan(request: String, plan: Plan)

    fun addNote(note: String)
}

class RunnerSession(private val runner: AgentRunner) : ChatSession {
    override val state get() = runner.state

    override fun newChat() = runner.newChat()

    override fun openChat(id: String) = runner.openChat(id)

    override fun deleteChat(id: String) = runner.deleteChat(id)

    override fun setPlaces(names: List<String>) = runner.setPlaces(names)

    override fun send(text: String, images: List<String>) {
        runner.send(text, images)
    }

    override fun planDone(outcome: String, note: String) = runner.planDone(outcome, note)

    override fun setPicked(index: Int, picked: List<String>) = runner.setPicked(index, picked)

    override fun showQuickPlan(request: String, plan: Plan) = runner.showQuickPlan(request, plan)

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

    fun apply(plan: Plan, onProgress: (Int) -> Unit): ExecutionResult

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

    override fun apply(plan: Plan, onProgress: (Int) -> Unit) =
        PlanExecutor(graph.placesFs()).apply(plan, System.currentTimeMillis()) { i, _ -> onProgress(i) }

    override fun undo(batch: UndoBatch) = PlanExecutor(graph.placesFs()).undo(batch)

    /** Shrunk to 1568 px on the long side (the size the AI reads best) and saved as JPEG. */
    override fun savePicture(uri: Uri): String? = runCatching {
        val src = ImageDecoder.createSource(app.contentResolver, uri)
        val bmp = ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
            val w = info.size.width
            val h = info.size.height
            val scale = minOf(1f, 1568f / maxOf(w, h))
            if (scale < 1f) decoder.setTargetSize((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1))
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        val dir = File(app.filesDir, "chat-images").apply { mkdirs() }
        val file = File(dir, "${System.currentTimeMillis()}-${(1000..9999).random()}.jpg")
        file.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        bmp.recycle()
        file.absolutePath
    }.getOrNull()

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
