package dev.fileagent.app

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.fileagent.agent.BIN_FOLDER
import dev.fileagent.agent.Plan
import dev.fileagent.agent.PlanExecutor
import dev.fileagent.agent.PlannedAction
import dev.fileagent.agent.UndoBatch
import dev.fileagent.rules.RuleSorter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

fun fileKind(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
    "jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif" -> "image"
    "mp4", "mkv", "mov", "webm", "3gp", "avi", "m4v" -> "video"
    "mp3", "m4a", "wav", "ogg", "flac", "aac", "opus" -> "audio"
    "pdf" -> "pdf"
    "txt", "md", "json", "csv", "log", "xml", "yml", "yaml", "kt", "kts", "java", "py", "js", "ts", "html", "css",
    "ini", "conf", "srt", "sh", "toml", "gradle", "properties",
    -> "text"
    else -> "other"
}

data class UiState(
    /** The active AI, mirrored from the AI settings. */
    val provider: Provider = Provider.Claude,
    val hasApiKey: Boolean = false,
    /** Model id sent to the selected provider, its short name, and whether it can see pictures (null: unknown). */
    val model: String = "",
    val modelName: String = "",
    val modelVision: Boolean? = null,
    val busy: Boolean = false,
    // ---- open chat
    val chatId: String? = null,
    val title: String = "New chat",
    val items: List<ChatItem> = emptyList(),
    val plan: Plan? = null,
    /** Indexes of plan actions the user has ticked. */
    val selected: Set<Int> = emptySet(),
    val chats: List<ChatMeta> = emptyList(),
    /** Folders the open chat may use (place names). */
    val chatPlaces: List<String> = emptyList(),
    // ---- settings
    val showSettings: Boolean = false,
    val undo: List<UndoBatch> = emptyList(),
    val places: List<PlaceConfig> = emptyList(),
    val placeTest: String? = null,
    val memory: List<String> = emptyList(),
    /** The file manager is open. Its own state lives in FilesViewModel. */
    val showFiles: Boolean = false,
    /** Progress while a plan is being applied, e.g. "Moving 3 of 10". Null when idle. */
    val applying: String? = null,
)

class AgentViewModel(app: Application) : AndroidViewModel(app) {
    private val graph = AppGraph.get(app)
    private val runner = graph.runner
    private val account = graph.accountRepository
    private val ai = graph.aiRepository

    /** Executes plans on the saved places (same paths the AI used). */
    private fun executor() = PlanExecutor(graph.placesFs())

    private val _state = MutableStateFlow(
        UiState(
            provider = ai.active.value.provider,
            hasApiKey = ai.active.value.hasKey,
            model = ai.active.value.model,
            modelName = ai.active.value.modelName,
            modelVision = ai.active.value.modelVision,
            undo = graph.undoHistory.batches.value,
            places = graph.placesRepository.places.value,
            memory = graph.loadMemory(),
        ),
    )
    val state: StateFlow<UiState> = _state

    init {
        // The active AI is picked in the AI settings.
        viewModelScope.launch {
            ai.active.collect { a ->
                _state.update {
                    it.copy(
                        provider = a.provider,
                        hasApiKey = a.hasKey,
                        model = a.model,
                        modelName = a.modelName,
                        modelVision = a.modelVision,
                    )
                }
            }
        }
        // Places are shared with the file manager and NAS.
        viewModelScope.launch { graph.placesRepository.places.collect { p -> _state.update { it.copy(places = p) } } }
        // Undo is shared with the file manager.
        viewModelScope.launch { graph.undoHistory.batches.collect { b -> _state.update { it.copy(undo = b) } } }
        // Mirror the background chat into the screen state.
        viewModelScope.launch {
            runner.state.collect { r ->
                // A File Agent AI reply just finished: reload messages left so the count is right.
                if (_state.value.busy && !r.busy && _state.value.provider == Provider.Hosted) refreshHosted()
                _state.update { cur ->
                    val newPlan = r.plan
                    cur.copy(
                        busy = r.busy,
                        chatId = r.chatId,
                        title = r.title,
                        items = r.items,
                        chats = r.chats,
                        chatPlaces = r.places,
                        plan = newPlan,
                        selected = when {
                            newPlan == null -> emptySet()
                            newPlan == cur.plan -> cur.selected
                            r.chatId != cur.chatId -> newPlan.actions.indices.toSet()
                            else -> keepTicks(cur.plan, cur.selected, newPlan)
                        },
                        // The AI may have saved something with the remember tool.
                        memory = if (r.busy != cur.busy) graph.loadMemory() else cur.memory,
                    )
                }
            }
        }
    }

    // ---- chats -------------------------------------------------------------

    /** Sends a message. Runs in a foreground service so it keeps going when you switch apps. */
    fun send(text: String, images: List<android.net.Uri> = emptyList()) {
        if ((text.isBlank() && images.isEmpty()) || _state.value.busy) return
        val h = account.hosted.value
        if (_state.value.provider == Provider.Hosted && h.signedUp && h.left <= 0) {
            // Out of File Agent AI messages: check once more (maybe just paid), else show how to get more.
            viewModelScope.launch {
                val fresh = account.fresh()
                if (fresh != null && fresh.left > 0) {
                    sendNow(text, images)
                } else {
                    account.openUsage("You've used all your messages. Get Plus or a top-up to keep chatting.")
                }
            }
            return
        }
        sendNow(text, images)
    }

    private fun sendNow(text: String, images: List<android.net.Uri>) {
        if (images.isEmpty()) {
            runner.send(text, emptyList())
            return
        }
        viewModelScope.launch {
            val paths = withContext(Dispatchers.IO) { images.mapNotNull { savePicture(it) } }
            runner.send(text, paths)
        }
    }

    /**
     * Copies a picked picture into the app, shrunk to 1568 px on the long side (the size
     * the AI reads best) and saved as JPEG. Returns the file path, or null if it can't be read.
     */
    private fun savePicture(uri: android.net.Uri): String? = runCatching {
        val app = getApplication<Application>()
        val src = android.graphics.ImageDecoder.createSource(app.contentResolver, uri)
        val bmp = android.graphics.ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
            val w = info.size.width
            val h = info.size.height
            val scale = minOf(1f, 1568f / maxOf(w, h))
            if (scale < 1f) decoder.setTargetSize((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1))
            decoder.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
        }
        val dir = java.io.File(app.filesDir, "chat-images").apply { mkdirs() }
        val file = java.io.File(dir, "${System.currentTimeMillis()}-${(1000..9999).random()}.jpg")
        file.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, it) }
        bmp.recycle()
        file.absolutePath
    }.getOrNull()

    fun newChat() = runner.newChat()

    /**
     * Free sort with no AI: files in the chat's first folder go into Sorted/<type>.
     * Returns false when the chat has no folder yet.
     */
    fun quickSort(): Boolean {
        val place = _state.value.chatPlaces.firstOrNull() ?: return false
        viewModelScope.launch {
            val plan = withContext(Dispatchers.IO) {
                runCatching {
                    RuleSorter(graph.placesFs(listOf(place)), minAgeMillis = 0).plan(place, System.currentTimeMillis())
                }.getOrNull()
            } ?: return@launch
            runner.showQuickPlan("Quick sort $place", plan.copy(summary = "Sorted by type, no AI"))
        }
        return true
    }

    // ---- File Agent AI (paid): the account itself lives in AccountViewModel ----------

    /** Reloads messages left, e.g. after a File Agent AI reply. */
    private fun refreshHosted(create: Boolean = false) {
        viewModelScope.launch { account.refresh(create) }
    }

    /** Sends a bad AI reply to be checked. Calls back with true when it was sent. */
    fun reportReply(text: String, done: (Boolean) -> Unit) {
        viewModelScope.launch { done(account.api.report(text)) }
    }

    /** Ticks or unticks a phone folder in the first-run guide. */
    fun togglePhoneFolder(folder: String) {
        val existing = _state.value.places.firstOrNull { it.type == "local" && it.localPath == folder }
        if (existing != null) {
            removePlace(existing.name)
        } else {
            addPlace(PlaceConfig(name = folder.substringAfterLast('/'), type = "local", localPath = folder))
        }
    }

    fun openChat(id: String) = runner.openChat(id)

    fun deleteChat(id: String) = runner.deleteChat(id)

    /** Turns a folder on or off for the open chat. */
    fun toggleChatPlace(name: String) {
        val cur = _state.value.chatPlaces
        runner.setPlaces(if (name in cur) cur - name else cur + name)
    }

    /** After a follow-up edits the plan, keep the user's unticks; tick anything new. */
    private fun keepTicks(old: Plan?, selected: Set<Int>, new: Plan): Set<Int> {
        if (old == null) return new.actions.indices.toSet()
        val unticked = old.actions.filterIndexed { i, _ -> i !in selected }.toSet()
        return new.actions.indices.filter { new.actions[it] !in unticked }.toSet()
    }

    fun toggle(index: Int) = _state.update {
        it.copy(selected = if (index in it.selected) it.selected - index else it.selected + index)
    }

    /** Ticks or unticks a whole folder group of the plan at once. */
    fun toggleGroup(indices: List<Int>) = _state.update {
        val allOn = indices.all { i -> i in it.selected }
        it.copy(selected = if (allOn) it.selected - indices.toSet() else it.selected + indices)
    }

    fun applyPlan() {
        val s = _state.value
        val plan = s.plan ?: return
        if (s.applying != null) return // already running: ignore extra taps
        // Keep a ticked move's folder even if the user unticked the mkdir.
        val chosen = plan.actions.filterIndexed { i, a -> i in s.selected || a is PlannedAction.Mkdir }
        val files = chosen.count { it !is PlannedAction.Mkdir }
        val crossPlace = chosen.any { it is PlannedAction.Move && it.from.substringBefore('/') != it.to.substringBefore('/') }
        val verb = if (crossPlace) "Copying" else "Moving"
        _state.update { it.copy(applying = "$verb 1 of $files") }
        fileJob("$verb $files files…") {
            val result = withContext(Dispatchers.IO) {
                var step = 0
                executor().apply(plan.copy(actions = chosen), System.currentTimeMillis()) { i, _ ->
                    if (chosen[i] !is PlannedAction.Mkdir) {
                        step++
                        _state.update { it.copy(applying = "$verb $step of $files") }
                    }
                }
            }
            graph.undoHistory.add(result.batch)
            val binned = result.batch.done.count { it is PlannedAction.Move && "$BIN_FOLDER/" in it.to }
            val moved = result.batch.done.count { it !is PlannedAction.Mkdir } - binned
            val why = result.failures.firstOrNull()?.second?.take(90)
            val msg = buildString {
                append(if (moved > 0 || binned == 0) "Moved $moved" else "")
                if (binned > 0) append(if (isEmpty()) "$binned in bin" else ", $binned in bin")
                if (result.failures.isNotEmpty()) append(", ${result.failures.size} failed: $why")
            }
            runner.planDone("applied", msg)
            _state.update { it.copy(applying = null) }
            msg
        }
    }

    fun discardPlan() = runner.planDone("discarded", "Discarded")

    /** Runs file work held open by the foreground service, so closing the screen can't cut it off. */
    private fun fileJob(label: String, block: suspend () -> String) =
        graph.fileWork.run(label, onFailure = { _state.update { it.copy(applying = null) } }, block)

    fun undoLast() {
        val last = graph.undoHistory.last ?: return
        fileJob("Putting files back…") {
            val problems = withContext(Dispatchers.IO) { executor().undo(last) }
            graph.undoHistory.dropLast()
            val note = if (problems.isEmpty()) "Undid it" else "Undid it, ${problems.size} stuck"
            runner.addNote(note)
            note
        }
    }

    // ---- settings ----------------------------------------------------------

    fun showSettings(open: Boolean) {
        _state.update { it.copy(showSettings = open, placeTest = null, memory = graph.loadMemory()) }
    }

    // ---- file manager --------------------------------------------------------------

    /** Opens or closes the file manager. What it shows lives in FilesViewModel. */
    fun showFiles(open: Boolean) {
        _state.update { it.copy(showFiles = open) }
    }

    // ---- files shown in the chat -----------------------------------------------

    /** Remembers ticks in a picture grid; the AI is told about them with the next message. */
    fun setPicked(index: Int, picked: List<String>) = runner.setPicked(index, picked)

    /** Turns files ticked in a picture grid into a plan to move them to the bin. */
    fun binPicked(paths: List<String>) {
        if (paths.isEmpty() || _state.value.busy) return
        val n = paths.size
        val plan = Plan(
            "Move $n picked ${if (n == 1) "file" else "files"} to the bin",
            "$n picked ${if (n == 1) "file" else "files"} to the bin",
            paths.map { PlannedAction.Delete(it, "You picked it") },
        )
        runner.showQuickPlan(plan.request, plan)
    }

    fun removeMemory(fact: String) {
        graph.removeMemory(fact)
        _state.update { it.copy(memory = graph.loadMemory()) }
    }

    fun addMemory(fact: String) {
        graph.addMemory(fact)
        _state.update { it.copy(memory = graph.loadMemory()) }
    }

    fun phoneFolders(): List<String> = graph.phoneFolders()

    /** For file tiles: the real file on the phone, if the path is a phone path. */
    fun localFileFor(placePath: String) = graph.localFileFor(placePath)

    private fun savePlaces(list: List<PlaceConfig>) {
        graph.placesRepository.set(list)
        _state.update { it.copy(places = list) }
    }

    fun removePlace(name: String) {
        savePlaces(_state.value.places.filterNot { it.name == name })
        if (name in _state.value.chatPlaces) runner.setPlaces(_state.value.chatPlaces - name)
    }

    /** Saves a place and turns it on for the open chat. Names start every path, so keep them simple. */
    fun addPlace(place: PlaceConfig): String? {
        val name = place.name.trim()
        if (name.isEmpty() || name.contains('/')) return "Give it a short name without /"
        savePlaces(_state.value.places.filterNot { it.name == name } + place.copy(name = name))
        if (name !in _state.value.chatPlaces) runner.setPlaces(_state.value.chatPlaces + name)
        return null
    }

    fun testPlace(place: PlaceConfig) {
        _state.update { it.copy(placeTest = "Testing ${place.name}…") }
        viewModelScope.launch {
            val msg = withContext(Dispatchers.IO) {
                runCatching {
                    val n = graph.backendFor(place).list("").size
                    "${place.name}: connected, $n items found."
                }.getOrElse { "${place.name}: failed (${it.message ?: it::class.simpleName})" }
            }
            _state.update { it.copy(placeTest = msg) }
        }
    }
}

fun PlannedAction.label() = when (this) {
    is PlannedAction.Mkdir -> "New folder $path"
    is PlannedAction.Move -> "$from → $to"
    is PlannedAction.Delete -> "Delete $path"
}
