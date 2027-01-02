package dev.fileagent.app.chat

import dev.fileagent.app.PlaceType
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.fileagent.agent.BIN_FOLDER
import dev.fileagent.agent.Plan
import dev.fileagent.agent.PlannedAction
import dev.fileagent.agent.StoppedException
import dev.fileagent.agent.isPacking
import dev.fileagent.agent.isRename
import dev.fileagent.agent.keeping
import dev.fileagent.app.AppGraph
import dev.fileagent.app.PlaceConfig
import dev.fileagent.app.Provider
import dev.fileagent.app.account.AccountRepository
import dev.fileagent.app.ai.AiRepository
import dev.fileagent.app.data.FileWorkRunner
import dev.fileagent.app.data.PlacesRepository
import dev.fileagent.app.data.UndoHistory
import dev.fileagent.app.data.IncomingFile
import dev.fileagent.app.data.IncomingFiles
import dev.fileagent.app.mvi.MviViewModel
import dev.fileagent.app.review.GoodTidies
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The chat: messages, plans and their undo, the chat's folders, and the AI's memory. */
class ChatViewModel(
    private val session: ChatSession,
    private val files: ChatFiles,
    private val memoryStore: MemoryStore,
    private val places: PlacesRepository,
    private val undoHistory: UndoHistory,
    private val fileWork: FileWorkRunner,
    private val account: AccountRepository,
    private val ai: AiRepository,
    private val incoming: IncomingFiles,
    private val text: ChatText,
    private val goodTidies: GoodTidies,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : MviViewModel<ChatState, ChatIntent, Nothing>(
    ChatState(
        provider = ai.active.value.provider,
        hasApiKey = ai.active.value.hasKey,
        model = ai.active.value.model,
        modelName = ai.active.value.modelName,
        modelVision = ai.active.value.modelVision,
        undo = undoHistory.batches.value,
        places = places.places.value,
        memory = memoryStore.load(),
    ),
) {
    init {
        // The active AI is picked in the AI settings.
        viewModelScope.launch {
            ai.active.collect { a ->
                setState {
                    copy(provider = a.provider, hasApiKey = a.hasKey, model = a.model, modelName = a.modelName, modelVision = a.modelVision)
                }
            }
        }
        // Places are shared with the file manager and NAS.
        viewModelScope.launch { places.places.collect { p -> setState { copy(places = p) } } }
        // Undo is shared with the file manager.
        viewModelScope.launch { undoHistory.batches.collect { b -> setState { copy(undo = b) } } }
        // The AI asked to take the user to a folder: switch to the Files tab there.
        viewModelScope.launch {
            session.folderRequests.collect { path -> onIntent(ChatIntent.ShowFiles(true, path)) }
        }
        // Mirror the background chat into the screen state.
        viewModelScope.launch {
            session.state.collect { r ->
                // A File Agent AI reply just finished: reload messages left so the count is right.
                if (current.busy && !r.busy && current.provider == Provider.Hosted) viewModelScope.launch { account.refresh() }
                setState {
                    val newPlan = r.plan
                    copy(
                        busy = r.busy,
                        chatId = r.chatId,
                        title = r.title,
                        items = r.items,
                        // A finished Free up space check gives way to its result in this same update, so the
                        // chat never shows both, or neither for a frame (which flashed Home and left the
                        // checking card drawn over the reply).
                        spaceCheck = if (spaceCheck?.done == true && r.items.size > items.size) null else spaceCheck,
                        chats = r.chats,
                        chatPlaces = r.places,
                        plan = newPlan,
                        selected = when {
                            newPlan == null -> emptySet()
                            newPlan == plan -> selected
                            r.chatId != chatId -> newPlan.actions.indices.toSet()
                            else -> keepTicks(plan, selected, newPlan)
                        },
                        // The AI may have saved something with the remember tool.
                        memory = if (r.busy != busy) memoryStore.load() else memory,
                    )
                }
            }
        }
    }

    override fun onIntent(intent: ChatIntent) {
        when (intent) {
            is ChatIntent.Send -> send(intent.text, intent.images, typed = true)
            ChatIntent.UnsentBack -> setState { copy(unsent = null) }
            is ChatIntent.Choose -> choose(intent.text)
            ChatIntent.NewChat -> leaveChat { session.newChat() }
            ChatIntent.Retry -> retry()
            is ChatIntent.OpenChat -> leaveChat { session.openChat(intent.id) }
            is ChatIntent.DeleteChat -> if (intent.id == current.chatId) leaveChat { session.deleteChat(intent.id) } else session.deleteChat(intent.id)
            is ChatIntent.RenameChat -> session.renameChat(intent.title)
            ChatIntent.QuickSort -> quickSort()
            ChatIntent.LoadHomeStats -> loadHomeStats()
            is ChatIntent.FreeUpSpace -> freeUpSpace(intent.kinds)
            is ChatIntent.QuickSortFolder -> quickSort(intent.path)
            is ChatIntent.Report -> viewModelScope.launch { intent.done(account.api.report(intent.text)) }
            is ChatIntent.ToggleChatPlace -> {
                val cur = current.chatPlaces
                session.setPlaces(if (intent.name in cur) cur - intent.name else cur + intent.name)
            }
            is ChatIntent.PickChatPlace -> if (current.chatPlaces != listOf(intent.name)) session.setPlaces(listOf(intent.name))
            is ChatIntent.TogglePhoneFolder -> togglePhoneFolder(intent.folder)
            is ChatIntent.Toggle -> setState {
                copy(selected = if (intent.index in selected) selected - intent.index else selected + intent.index)
            }
            is ChatIntent.ToggleGroup -> setState {
                val allOn = intent.indices.all { it in selected }
                copy(selected = if (allOn) selected - intent.indices.toSet() else selected + intent.indices)
            }
            ChatIntent.ApplyPlan -> applyPlan()
            ChatIntent.DiscardPlan -> if (!current.working) session.planDone(ChatStatus.Discarded, "Discarded")
            ChatIntent.StopApply -> stopRequested = true
            ChatIntent.UndoLast -> undoLast()
            is ChatIntent.UndoChange -> if (undoHistory.last?.appliedAtMillis == intent.appliedAtMillis) undoLast()
            is ChatIntent.ShowSettings -> setState { copy(showSettings = intent.open, memory = memoryStore.load()) }
            is ChatIntent.ShowFiles -> setState { copy(showFiles = intent.open, filesStart = intent.path) }
            is ChatIntent.SetPicked -> session.setPicked(intent.index, intent.picked)
            is ChatIntent.BinPicked -> binPicked(intent.paths)
            is ChatIntent.AddMemory -> {
                memoryStore.add(intent.fact)
                setState { copy(memory = memoryStore.load()) }
            }
            is ChatIntent.RemoveMemory -> {
                memoryStore.remove(intent.fact)
                setState { copy(memory = memoryStore.load()) }
            }
            is ChatIntent.AddPlace -> addPlace(intent.place, intent.only)
            is ChatIntent.RemovePlace -> removePlace(intent.name)
            is ChatIntent.ShareIn -> shareIn(intent.uris)
            ChatIntent.ClearShared -> setState { copy(shared = emptyList(), sharedAsk = null, sharedWorking = null, sharedFailed = false) }
            is ChatIntent.ChooseShared -> chooseShared(intent.choice)
        }
    }

    /** Folders at the top of the phone's storage, for the first-run guide. Reads the disk. */
    fun phoneFolders() = files.phoneFolders()

    /** For file tiles: the real file on the phone, if the path is a phone path. */
    fun localFileFor(placePath: String) = files.localFileFor(placePath)

    /** For file tiles: a small picture of a photo or video on a NAS. */
    suspend fun nasThumb(placePath: String) = files.nasThumb(placePath)

    /** Counts the chats left, so a check started in one doesn't show its result in the next. */
    @Volatile private var chatsLeft = 0

    /** Opens another chat with [go], unless this one still has the AI or a plan at work. */
    private fun leaveChat(go: () -> Unit) {
        if (current.working) return
        chatsLeft++
        setState { copy(spaceCheck = null) }
        go()
    }

    /** [typed]: it came from the message box, so it goes back there if it can't be sent. */
    private fun send(text: String, images: List<android.net.Uri> = emptyList(), typed: Boolean = false) {
        if ((text.isBlank() && images.isEmpty()) || current.working || current.sharedLoading || current.sharedAsk != null) return
        whileSending {
            when {
                !messagesLeft() -> if (typed) setState { copy(unsent = UnsentMessage(text, images)) }
                current.shared.isNotEmpty() -> sendShared(text)
                else -> {
                    val saved = withContext(io) { images.mapNotNull { files.savePicture(it) } }
                    // Only pictures, and none could be saved (the phone is full): there is nothing to send.
                    if (text.isBlank() && saved.isEmpty()) {
                        if (typed) setState { copy(unsent = UnsentMessage(text, images)) }
                    } else {
                        session.send(text, saved)
                    }
                }
            }
        }
    }

    /** The last message once more, with the pictures it had. */
    private fun retry() {
        val last = current.items.lastOrNull { it.kind == ChatKind.User } ?: return
        if ((last.text.isBlank() && last.images.isEmpty()) || current.working) return
        whileSending { if (messagesLeft()) session.send(last.text, last.images) }
    }

    /** Holds the chat open while [block] gets a message ready, so it can't land in another chat or go twice. */
    private fun whileSending(block: suspend () -> Unit) {
        setState { copy(sending = true) }
        viewModelScope.launch {
            try {
                block()
            } finally {
                setState { copy(sending = false) }
            }
        }
    }

    /** False when File Agent AI has no messages left: checks once more (maybe just paid), then shows how to get more. */
    private suspend fun messagesLeft(): Boolean {
        val h = account.hosted.value
        if (current.provider != Provider.Hosted || !h.signedUp || h.left > 0) return true
        val fresh = account.fresh()
        if (fresh != null && fresh.left > 0) return true
        account.openUsage("You've used all your messages. Get Plus or a top-up to keep chatting.")
        return false
    }

    /** Files from another app: a fresh chat, with them waiting in the message box. */
    private fun shareIn(uris: List<String>) {
        if (uris.isEmpty()) return
        leaveChat { session.newChat() }
        setState {
            copy(
                showFiles = false,
                showSettings = false,
                shared = uris.map { IncomingFile(it, "") },
                sharedLoading = true,
                sharedAsk = null,
                sharedWorking = null,
                sharedFailed = false,
            )
        }
        viewModelScope.launch {
            val found = withContext(io) { runCatching { incoming.describe(uris) }.getOrNull() }
            setState { if (shared.map { it.uri } == uris) copy(shared = found ?: shared, sharedLoading = false) else this }
        }
    }

    /** Files in the places go straight to the AI; any outside them wait for [SharedChoice]. */
    private fun sendShared(text: String) {
        val files = current.shared
        if (files.all { it.placePath != null }) {
            deliverShared(text, files)
        } else {
            setState { copy(sharedAsk = text, sharedFailed = false) }
        }
    }

    private fun chooseShared(choice: SharedChoice) {
        val text = current.sharedAsk ?: return
        if (current.sharedWorking != null || current.working) return
        val files = current.shared
        setState { copy(sharedWorking = choice, sharedFailed = false) }
        whileSending {
            val ready = withContext(io) {
                runCatching {
                    val added = if (choice == SharedChoice.AddFolder) incoming.addFolders(files) else files
                    // Files whose folder can't be told (a cloud app's file, say) are copied either way.
                    val outside = added.filter { it.placePath == null }
                    val copies = if (outside.isEmpty()) emptyList() else incoming.saveCopies(outside)
                    var next = 0
                    added.map { if (it.placePath == null) copies[next++] else it }
                }.getOrNull()
            }
            if (ready == null || ready.any { it.placePath == null }) {
                setState { if (shared == files) copy(sharedWorking = null, sharedFailed = true) else this }
            } else {
                deliverShared(text, ready, files)
            }
        }
    }

    /**
     * Ticks the shared files' places for this chat and sends the message with them. [from] is how they
     * were in the message box: files another app shared since then stay there for the next message.
     */
    private fun deliverShared(text: String, files: List<IncomingFile>, from: List<IncomingFile> = files) {
        val paths = files.mapNotNull { it.placePath }
        val needed = paths.map { it.substringBefore('/') }
        val chatPlaces = (current.chatPlaces + needed).distinct()
        if (chatPlaces != current.chatPlaces) session.setPlaces(chatPlaces)
        setState { if (shared == from) copy(shared = emptyList(), sharedAsk = null, sharedWorking = null, sharedFailed = false) else this }
        session.send(text, emptyList(), paths)
    }

    private fun loadHomeStats() {
        val place = current.chatPlaces.firstOrNull() ?: return setState { copy(homeStats = null) }
        viewModelScope.launch {
            val stats = withContext(io) { files.homeStats(place) }
            if (current.chatPlaces.firstOrNull() == place) setState { copy(homeStats = stats) }
        }
    }

    private fun quickSort(path: String? = current.chatPlaces.firstOrNull()) {
        val place = path ?: return
        if (current.working) return
        val chat = chatsLeft
        viewModelScope.launch {
            val plan = withContext(io) { files.quickSortPlan(place) } ?: return@launch
            val name = place.substringAfterLast('/')
            val tidy = if (plan.actions.any { it !is PlannedAction.Mkdir }) {
                null
            } else {
                withContext(io) { files.tidyCheck(place) }?.let { ChatReplies.tidyReply(name, it) }
            }
            // The user went to another chat, or started something else, while the folder was read.
            if (chat != chatsLeft || current.working) return@launch
            session.showQuickPlan("Quick sort $name", plan.copy(summary = "Sorted by type, no AI"), tidy)
        }
    }

    private fun freeUpSpace(kinds: Set<SpaceKind>) {
        val place = current.chatPlaces.firstOrNull() ?: return
        if (kinds.isEmpty() || current.working || current.spaceCheck != null) return
        val chat = chatsLeft
        setState { copy(spaceCheck = SpaceCheck(place, kinds)) }
        viewModelScope.launch {
            val found = withContext(io) {
                files.freeSpace(place, kinds) { p ->
                    setState { if (chat == chatsLeft && spaceCheck != null) copy(spaceCheck = spaceCheck.copy(progress = p)) else this }
                }
            }
            val loose = if (found?.isEmpty == true) withContext(io) { files.homeStats(place) }?.toSort ?: 0 else 0
            if (chat != chatsLeft) return@launch
            if (current.applying != null) {
                // A plan from this chat is being carried out: showing another now would close the wrong card.
                setState { copy(spaceCheck = null) }
                return@launch
            }
            setState { copy(spaceCheck = spaceCheck?.copy(done = true)) }
            val before = session.state.value.items.size
            val request = ChatReplies.spaceRequest(kinds)
            val none = Plan(request, "", emptyList())
            val name = place.substringAfterLast('/')
            when {
                found == null -> session.showQuickPlan(request, none, "I couldn't read $name. Check it's still there, then try again.")
                found.isEmpty -> session.showQuickPlan(request, none, ChatReplies.nothingToFree(name, found.scanned, kinds, loose))
                else -> session.showQuickPlan(request, found.toPlan().copy(request = request))
            }
            // No result rows came (the chat got busy meanwhile): drop the checking card now.
            if (session.state.value.items.size == before) setState { copy(spaceCheck = null) }
        }
    }

    /**
     * A tapped reply button. Buttons for the free checks (Quick sort, Find copies…) run them
     * straight away, with no AI message; anything else goes to the AI as the user's message.
     */
    private fun choose(text: String) {
        val place = current.chatPlaces.firstOrNull()
        val kind = SpaceKind.entries.firstOrNull { ChatReplies.spaceRequest(setOf(it)) == text }
        when {
            place != null && text == "Quick sort ${place.substringAfterLast('/')}" -> quickSort(place)
            place != null && kind != null -> freeUpSpace(setOf(kind))
            else -> send(text)
        }
    }

    private fun togglePhoneFolder(folder: String) {
        val existing = current.places.firstOrNull { it.type == PlaceType.Local && it.localPath == folder }
        if (existing != null) {
            removePlace(existing.name)
        } else {
            addPlace(PlaceConfig(name = folder.substringAfterLast('/'), type = PlaceType.Local, localPath = folder))
        }
    }

    private fun applyPlan() {
        val s = current
        val plan = s.plan ?: return
        if (s.working) return // already running: ignore extra taps
        val chosen = plan.keeping(s.selected).actions
        val count = chosen.count { it !is PlannedAction.Mkdir }
        val crossPlace = chosen.any { it is PlannedAction.Move && it.from.substringBefore('/') != it.to.substringBefore('/') }
        val renaming = count > 0 && chosen.filter { it !is PlannedAction.Mkdir }.all { it.isRename() }
        val task = when {
            renaming -> ApplyTask.Rename
            crossPlace -> ApplyTask.Copy
            else -> ApplyTask.Move
        }
        val packing = chosen.filter { it.isPacking() }
        if (packing.isNotEmpty()) return applyPacking(plan.copy(actions = chosen), packing)
        setState { copy(applying = ApplyProgress(task, step = 1, total = count)) }
        fileJob(text.working(task, count)) {
            val result = withContext(io) {
                var step = 0
                files.apply(plan.copy(actions = chosen), onProgress = { i ->
                    if (chosen[i] !is PlannedAction.Mkdir) {
                        step++
                        setState { copy(applying = ApplyProgress(task, step = step, total = count)) }
                    }
                })
            }
            // A plan where every step failed changed nothing: don't offer to undo it.
            if (result.batch.changesFiles) undoHistory.add(result.batch)
            val binned = result.batch.done.count { it is PlannedAction.Move && "$BIN_FOLDER/" in it.to }
            val moved = result.batch.done.count { it !is PlannedAction.Mkdir } - binned
            val why = result.failures.firstOrNull()?.second?.take(90)
            val gone = result.batch.done.mapNotNull { (it as? PlannedAction.Move)?.from }.toSet()
            val freed = if (SpaceItem.isSpacePlan(plan)) chosen.mapNotNull { SpaceItem.of(it) }.filter { it.path in gone }.sumOf { it.size } else 0L
            val msg = buildString {
                append(if (moved > 0 || binned == 0) "${if (renaming) "Renamed" else "Moved"} ${grouped(moved)}" else "")
                if (binned > 0) append(if (isEmpty()) "${grouped(binned)} in bin" else ", ${grouped(binned)} in bin")
                if (result.failures.isNotEmpty()) append(", ${grouped(result.failures.size)} failed: $why")
                if (freed > 0) insert(0, "Freed ${spaceSize(freed)}, ")
            }
            session.planDone(ChatStatus.Applied, msg, result.batch.appliedAtMillis.takeIf { result.batch.changesFiles })
            untickMoved(result.batch.done)
            setState { copy(applying = null) }
            if (moved + binned > 0 && result.failures.isEmpty()) goodTidies.report(result.batch.appliedAtMillis)
            msg
        }
    }

    /** Set by Stop; the next progress tick of a zip or unzip throws and it cleans up. */
    @Volatile private var stopRequested = false

    /**
     * Zips, unzips and copies: one progress bar by bytes, which keeps going in the foreground
     * service if the user leaves the app, and a Stop button. A new zip shows as a file card when
     * it's done. A stopped copy keeps what it had copied, and Undo can take that away.
     */
    private fun applyPacking(plan: Plan, packing: List<PlannedAction>) {
        val zips = packing.count { it is PlannedAction.Zip }
        val copies = packing.filterIsInstance<PlannedAction.Copy>()
        val unzips = packing.size - zips - copies.size
        val task = when {
            zips > 0 -> ApplyTask.Zip
            unzips > 0 -> ApplyTask.Unzip
            else -> ApplyTask.Copy
        }
        // Several copies are counted ("Copying 4 files…"); anything else is named ("Zipping Photos…").
        val name = if (zips == 0 && unzips == 0 && copies.size > 1) {
            null
        } else {
            packing.first().let { a ->
                when (a) {
                    is PlannedAction.Zip -> if (a.paths.size == 1) a.paths.first().substringAfterLast('/') else a.to.substringAfterLast('/')
                    is PlannedAction.Unzip -> a.path.substringAfterLast('/')
                    is PlannedAction.Copy -> a.from.substringAfterLast('/')
                    else -> ""
                }
            }
        }
        stopRequested = false
        val start = ApplyProgress(task, total = copies.size, packing = true, name = name)
        setState { copy(applying = start, applyingFraction = 0f, applyingCanStop = true) }
        fileJob(text.progress(start)) {
            var lastPct = -1
            val result = withContext(io) {
                files.apply(plan, onProgress = {}) { done, total ->
                    if (stopRequested) throw StoppedException()
                    val pct = if (total > 0) (done * 100 / total).toInt().coerceIn(0, 100) else 0
                    if (pct != lastPct) {
                        lastPct = pct
                        setState { copy(applying = start.copy(percent = pct), applyingFraction = pct / 100f) }
                    }
                }
            }
            if (result.batch.changesFiles) undoHistory.add(result.batch)
            val zipped = result.batch.done.count { it is PlannedAction.Zip }
            val unzipped = result.batch.done.count { it is PlannedAction.Unzip }
            val copied = result.batch.done.count { it is PlannedAction.Copy }
            val binned = result.batch.done.count { it is PlannedAction.Move && "$BIN_FOLDER/" in it.to }
            val moved = result.batch.done.count { it is PlannedAction.Move } - binned
            val stopped = result.failures.any { it.second == "Stopped" }
            val why = result.failures.firstOrNull { it.second != "Stopped" }?.second?.take(90)
            val msg = buildString {
                if (zipped > 0) append("Zipped ${grouped(zipped)}")
                if (unzipped > 0) append(if (isEmpty()) "Unzipped ${grouped(unzipped)}" else ", unzipped ${grouped(unzipped)}")
                if (copied > 0) append(if (isEmpty()) "Copied ${grouped(copied)}, originals kept" else ", copied ${grouped(copied)}")
                if (result.skipped > 0) append(if (isEmpty()) "${grouped(result.skipped)} already there" else ", ${grouped(result.skipped)} already there")
                if (moved > 0) append(if (isEmpty()) "Moved ${grouped(moved)}" else ", moved ${grouped(moved)}")
                if (binned > 0) append(if (isEmpty()) "${grouped(binned)} in bin" else ", ${grouped(binned)} in bin")
                if (stopped) append(if (isEmpty()) "Stopped, nothing made" else ", then stopped")
                val failed = result.failures.count { it.second != "Stopped" }
                val doing = when {
                    zips > 0 -> "zip"
                    unzips > 0 -> "unzip"
                    else -> "copy"
                }
                if (failed > 0) append(if (isEmpty()) "Couldn't $doing: $why" else ", ${grouped(failed)} failed: $why")
            }
            val made = result.batch.done.filterIsInstance<PlannedAction.Zip>().map { it.to }
            session.planDone(ChatStatus.Applied, msg, result.batch.appliedAtMillis.takeIf { result.batch.changesFiles }, made)
            untickMoved(result.batch.done)
            setState { copy(applying = null, applyingFraction = null, applyingCanStop = false) }
            msg
        }
    }

    /** Runs file work held open by the foreground service, so closing the screen can't cut it off. */
    private fun fileJob(label: String, block: suspend () -> String) =
        fileWork.run(label, onFailure = { setState { copy(applying = null, applyingFraction = null, applyingCanStop = false) } }, block)

    private fun undoLast() {
        val last = undoHistory.takeLast() ?: return
        fileWork.run(text.undoing(), onFailure = { undoHistory.giveBack(last) }) {
            val (problems, left) = withContext(io) { files.undo(last) }
            left?.let(undoHistory::giveBack) // what is stuck can be tried again
            val note = ChatReplies.undoNote(problems.size, last.done.count { it !is PlannedAction.Mkdir })
            session.addNote(note)
            note
        }
    }

    /**
     * Files that were moved or binned leave the ticks of the picture grids they were picked in,
     * so the grid's "Move to bin" bar goes away instead of offering to bin them again.
     */
    private fun untickMoved(done: List<PlannedAction>) {
        val gone = done.mapNotNull {
            when (it) {
                is PlannedAction.Move -> it.from
                is PlannedAction.Delete -> it.path
                else -> null
            }
        }.toSet()
        if (gone.isEmpty()) return
        session.state.value.items.forEachIndexed { i, item ->
            if (item.kind == ChatKind.Files && item.picked.any { it in gone }) session.setPicked(i, item.picked.filterNot { it in gone })
        }
    }

    private fun binPicked(paths: List<String>) {
        if (paths.isEmpty() || current.working) return
        val n = paths.size
        val plan = Plan(
            "Move $n picked ${if (n == 1) "file" else "files"} to the bin",
            "$n picked ${if (n == 1) "file" else "files"} to the bin",
            paths.map { PlannedAction.Delete(it, "You picked it") },
        )
        session.showQuickPlan(plan.request, plan)
    }

    private fun savePlaces(list: List<PlaceConfig>) {
        places.set(list)
        setState { copy(places = list) }
    }

    private fun removePlace(name: String) {
        savePlaces(current.places.filterNot { it.name == name })
        if (name in current.chatPlaces) session.setPlaces(current.chatPlaces - name)
    }

    /** Names start every path, so keep them simple. */
    private fun addPlace(place: PlaceConfig, only: Boolean = false) {
        if (!placeNameOk(place.name)) return
        val name = place.name.trim()
        savePlaces(current.places.filterNot { it.name == name } + place.copy(name = name))
        when {
            only -> if (current.chatPlaces != listOf(name)) session.setPlaces(listOf(name))
            name !in current.chatPlaces -> session.setPlaces(current.chatPlaces + name)
        }
    }

    companion object {
        /** Whether [name] can be a place name. Names start every path, so no "/" and not blank. */
        fun placeNameOk(name: String): Boolean = name.trim().let { it.isNotEmpty() && !it.contains('/') }

        /** After a follow-up edits the plan, keep the user's unticks; tick anything new. */
        internal fun keepTicks(old: Plan?, selected: Set<Int>, new: Plan): Set<Int> {
            if (old == null) return new.actions.indices.toSet()
            val unticked = old.actions.filterIndexed { i, _ -> i !in selected }.toSet()
            return new.actions.indices.filter { new.actions[it] !in unticked }.toSet()
        }

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]!!
                val graph = AppGraph.get(app)
                ChatViewModel(
                    RunnerSession(graph.runner),
                    GraphChatFiles(app, graph),
                    GraphMemory(graph),
                    graph.placesRepository,
                    graph.undoHistory,
                    graph.fileWork,
                    graph.accountRepository,
                    graph.aiRepository,
                    graph.incomingFiles,
                    ResourceChatText(app.resources),
                    graph.goodTidies,
                )
            }
        }
    }
}

/** "1,780" */
private fun grouped(count: Int): String = "%,d".format(count)
