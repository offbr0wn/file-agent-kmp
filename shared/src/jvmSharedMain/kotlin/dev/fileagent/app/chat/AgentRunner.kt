package dev.fileagent.app.chat

import dev.fileagent.agent.AgentEvent
import dev.fileagent.agent.FileAgent
import dev.fileagent.agent.Plan
import dev.fileagent.agent.PlannedAction
import dev.fileagent.app.label
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import java.io.File
import java.util.Base64
import kotlin.coroutines.cancellation.CancellationException

/** The open chat. Lives outside the screen so it survives app switching. */
data class RunState(
    val busy: Boolean = false,
    val chatId: String? = null,
    val title: String = "New chat",
    val items: List<ChatItem> = emptyList(),
    /** Plan waiting for Apply / Discard. */
    val plan: Plan? = null,
    val error: String? = null,
    /** All saved chats, newest first. */
    val chats: List<ChatMeta> = emptyList(),
    /** Folders this chat may use (place names). */
    val places: List<String> = emptyList(),
)

/**
 * Runs the AI for the open chat, independent of any screen. One request at a time.
 * Every chat is saved, including the AI conversation, so it can continue later.
 */
class AgentRunner(
    private val newAgent: (places: List<String>) -> FileAgent,
    private val store: ChatStore,
    private val defaultPlaces: () -> List<String>,
    private val onPlacesChosen: (List<String>) -> Unit,
    /** Maps place names saved in old chats to their current names. */
    private val fixPlaces: (List<String>) -> List<String> = { it },
    /** Called once per message the user sends, before the AI runs. */
    private val onNewMessage: (chatId: String) -> Unit = {},
    /** Called after a chat is saved or deleted (cloud backup uploads the change). */
    private val onChatsChanged: () -> Unit = {},
    /** The text a failed run shows. The on-phone library's own error text is for Sentry, not for people. */
    private val errorText: (Throwable) -> String = { it.message ?: it.toString() },
) {
    private val _state = MutableStateFlow(RunState(chats = store.list(), places = defaultPlaces()))
    val state: StateFlow<RunState> = _state

    private val _folderRequests = MutableSharedFlow<String>(extraBufferCapacity = 1)

    /** Folders the AI asked to open in the Files tab ("" is the Files home). */
    val folderRequests: SharedFlow<String> = _folderRequests
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** The message being answered. */
    private var job: Job? = null

    /** The AI conversation behind the open chat. */
    private var session: FileAgent.Session? = null

    /** Folders the AI was last told about in this chat, to notice changes. */
    private var sentPlaces: List<String>? = null

    /**
     * How many of the chat's items the AI has seen. Items after it (Quick sort, Apply, Undo, the
     * app's own replies) are told to the AI with the next message, so it knows what "yes" answers.
     */
    private var seen = 0

    fun newChat() {
        if (_state.value.busy) return
        session = null
        sentPlaces = null
        seen = 0
        _state.value = RunState(chats = store.list(), places = defaultPlaces())
    }

    /** Chooses which folders this chat may use. */
    fun setPlaces(names: List<String>) {
        if (_state.value.busy) return
        onPlacesChosen(names)
        _state.update { it.copy(places = names) }
        if (_state.value.chatId != null) scope.launch { persist() }
    }

    fun openChat(id: String) {
        if (_state.value.busy) return
        val chat = store.load(id) ?: return
        session = chat.sessionJson?.let { runCatching { FileAgent.importSession(it) }.getOrNull() }
        val places = fixPlaces(chat.places).ifEmpty { defaultPlaces() }
        sentPlaces = places
        seen = chat.aiSeen ?: chat.items.size
        _state.value = RunState(
            chatId = chat.id,
            title = chat.title,
            items = chat.items,
            plan = chat.pendingPlan,
            chats = store.list(),
            places = places,
        )
    }

    fun deleteChat(id: String) {
        if (_state.value.busy) return
        store.delete(id)
        if (_state.value.chatId == id) newChat() else _state.update { it.copy(chats = store.list()) }
        onChatsChanged()
    }

    /** Renames the open chat. Ignored for a blank name or before the chat has its first message. */
    fun renameChat(title: String) {
        val name = title.trim().take(MAX_TITLE)
        if (name.isEmpty() || _state.value.chatId == null) return
        _state.update { it.copy(title = name) }
        scope.launch { persist() }
    }

    /**
     * Sends a message (and any pictures) in the open chat. The AI keeps the whole conversation as context.
     * [shared] are place paths of files another app shared: they show above the message and the AI is told about them.
     * [lookingAt] is the folder open beside the chat, so the AI knows what "these files" are. "" when there is none.
     */
    fun send(text: String, images: List<String> = emptyList(), shared: List<String> = emptyList(), lookingAt: String = ""): Boolean {
        if (_state.value.busy || (text.isBlank() && images.isEmpty() && shared.isEmpty())) return false
        val id = _state.value.chatId ?: store.newId()
        onNewMessage(id)
        val places = _state.value.places
        val agent = newAgent(places) // fresh each time so the chat's folders are current
        // Tell the AI when the folders changed mid-chat. The bubble shows only what the user typed.
        val typed = text.trim().ifBlank { "(The user sent a picture.)" }
        // Ticks in the latest picture grid, so "the ones I selected" means something.
        val ticked = _state.value.items.lastOrNull { it.kind == ChatKind.Files && it.picked.isNotEmpty() }?.picked.orEmpty()
        val said = when {
            shared.isNotEmpty() ->
                "(The user shared these ${shared.size} files from another app. \"These\", \"this\", \"it\" or \"them\" " +
                    "means these: ${shared.joinToString(", ")})\n$typed"
            ticked.isEmpty() -> typed
            else ->
                "(In the picture grid the user has ticked these ${ticked.size} files. \"Selected\", \"ticked\" or \"picked\" " +
                    "means these: ${ticked.joinToString(", ")})\n$typed"
        }
        val withPlaces = if (sentPlaces != null && sentPlaces != places) {
            "(Folders you can use now: ${places.joinToString()}. Call list_dir with \"\" to see them.)\n$said"
        } else {
            said
        }
        // What the AI missed (Quick sort, Apply, the app's replies) and where the chat stands, so a
        // short answer like "yes" always has something to point at. A new AI memory hears it all.
        val before = _state.value.items
        val missed = ChatContext.unseen(before, if (session == null) 0 else seen)
        val where = if (agent.small) "" else ChatContext.whereWeAre(before, places, _state.value.plan?.actions?.size ?: 0)
        val beside = if (lookingAt.isEmpty()) {
            ""
        } else {
            "[The user has the folder $lookingAt open beside the chat. \"These files\" and \"here\" mean that folder.]"
        }
        val prompt = listOf(missed, where, beside, withPlaces).filter { it.isNotBlank() }.joinToString("\n")
        val pictures = images.mapNotNull { path ->
            runCatching {
                FileAgent.ImageInput(
                    "image/jpeg",
                    Base64.getEncoder().encodeToString(File(path).readBytes()),
                    PictureClues.load(File(path)),
                )
            }.getOrNull()
        }
        sentPlaces = places
        // A plan shown without the AI (Quick sort, Free up space, Bin picked) becomes the AI's own,
        // so a question about it doesn't end with no plan and close the card.
        val waiting = _state.value.plan
        _state.update {
            it.copy(
                busy = true,
                chatId = id,
                error = null,
                title = if (it.items.isEmpty()) text.trim().ifBlank { "Picture" }.take(40) else it.title,
                items = it.items + (if (shared.isEmpty()) emptyList() else listOf(ChatItem(ChatKind.Files, "", images = shared))) +
                    ChatItem(ChatKind.User, text.trim(), images = images) + ChatItem(ChatKind.Activity, "", ChatStatus.Running),
            )
        }
        val existing = session
        job = scope.launch {
            runCatching {
                if (existing == null) {
                    newRun(agent, withRecentChats(agent, id, prompt), pictures, waiting)
                } else {
                    agent.followUp(existing, withPlan(FileAgent.adoptPlan(existing, waiting), prompt), ::onEvent, pictures)
                }
            }.recoverCatching { err ->
                // An old chat history can stop working after a model or provider change
                // (the service answers 400). Start the AI's memory of this chat fresh and try once more.
                if (existing == null || (err as? dev.fileagent.llm.AiApiException)?.status != 400) throw err
                _state.update {
                    it.copy(
                        items =
                        closeActivity(it.items, ChatStatus.Failed) + ChatItem(ChatKind.Note, "Started fresh with this model") +
                            ChatItem(ChatKind.Activity, "", ChatStatus.Running),
                    )
                }
                newRun(agent, prompt, pictures, waiting)
            }.onSuccess { plan -> finish(plan) }
                .onFailure { err ->
                    if (err is CancellationException) return@onFailure stopped()
                    val msg = errorText(err)
                    _state.update {
                        it.copy(
                            busy = false,
                            error = msg,
                            items = closeActivity(it.items, ChatStatus.Failed) + ChatItem(ChatKind.Error, msg),
                        ).also { done -> seen = done.items.size }
                    }
                }
            persist()
        }
        return true
    }

    /** Stops the AI part way. What it said and showed so far stays, and so does a plan from before. */
    fun stop() {
        job?.cancel()
    }

    /** For an app about to close: stops an answer under way, and returns once the chat is saved. */
    suspend fun close() {
        stop()
        scope.coroutineContext.job.children.toList().joinAll()
    }

    private fun stopped() = _state.update { st ->
        session?.let { FileAgent.stopped(it, st.plan) }
        st.copy(busy = false, items = closeActivity(st.items, ChatStatus.Failed)).also { seen = it.items.size }
    }

    /** For a new AI memory of a chat: a line on each of the user's recent other chats, before the message. */
    private fun withRecentChats(agent: FileAgent, chatId: String, prompt: String): String {
        if (agent.small) return prompt
        val recent = store.list().asSequence().filter { it.id != chatId }.take(ChatContext.RECENT_CHATS)
            .mapNotNull { store.load(it.id) }.toList()
        val note = ChatContext.recentChats(recent)
        return if (note.isEmpty()) prompt else "$note\n$prompt"
    }

    /** Starts the AI's memory of this chat afresh, holding any [waiting] plan as its own. */
    private suspend fun newRun(agent: FileAgent, prompt: String, pictures: List<FileAgent.ImageInput>, waiting: Plan?): Plan {
        val s = agent.newSession(withPlan(FileAgent.planNote(waiting), prompt), pictures)
        FileAgent.adoptPlan(s, waiting)
        session = s
        return agent.run(s, ::onEvent)
    }

    private fun withPlan(note: String, prompt: String) = if (note.isEmpty()) prompt else "$note\n$prompt"

    private fun onEvent(e: AgentEvent) {
        if (e is AgentEvent.OpenFolder) _folderRequests.tryEmit(e.path)
        addEvent(e)
    }

    private fun addEvent(e: AgentEvent) = _state.update { st ->
        if (e is AgentEvent.Thinking) {
            // AI text shows as a chat bubble; empty-reply notes stay in the activity log.
            if (e.text.startsWith("(model returned")) {
                st.copy(items = addActivity(st.items, e.text))
            } else {
                st.copy(items = withReply(st.items, e.text))
            }
        } else if (e is AgentEvent.ShowFiles) {
            // A picture grid in the chat; the paths ride in the item's images list.
            st.copy(items = addActivity(st.items, e.describe()) + ChatItem(ChatKind.Files, e.title, images = e.paths))
        } else {
            st.copy(items = addActivity(st.items, e.describe()))
        }
    }

    /**
     * One reply per message: if the AI already replied since the user's last message, its newer
     * reply takes that one's place, and the older text moves to the steps log.
     */
    private fun withReply(items: List<ChatItem>, text: String): List<ChatItem> {
        val lastUser = items.indexOfLast { it.kind == ChatKind.User }
        val i = items.indexOfLast { it.kind == ChatKind.Assistant }
        if (i <= lastUser || items.drop(i + 1).any { it.kind == ChatKind.Files || it.kind == ChatKind.Plan }) {
            return items + ChatItem(ChatKind.Assistant, text)
        }
        val earlier = AgentEvent.Note(items[i].text.lines().filterNot { it.trimStart().startsWith("::") }.joinToString("\n")).describe()
        val rest = items.filterIndexed { idx, _ -> idx != i }
        return (if (earlier.isBlank()) rest else addActivity(rest, earlier)) + ChatItem(ChatKind.Assistant, text)
    }

    private fun addActivity(items: List<ChatItem>, line: String): List<ChatItem> {
        val i = items.indexOfLast { it.kind == ChatKind.Activity }
        if (i < 0) return items + ChatItem(ChatKind.Activity, line, ChatStatus.Running)
        val a = items[i]
        return items.toMutableList().also {
            it[i] = a.copy(text = if (a.text.isEmpty()) line else a.text + "\n" + line)
        }
    }

    private fun closeActivity(items: List<ChatItem>, status: ChatStatus): List<ChatItem> {
        val i = items.indexOfLast { it.kind == ChatKind.Activity && it.status == ChatStatus.Running }
        if (i < 0) return items
        // Drop an activity row that never logged anything.
        if (items[i].text.isBlank()) return items.filterIndexed { idx, _ -> idx != i }
        return items.toMutableList().also { it[i] = items[i].copy(status = status) }
    }

    // The AI has seen everything up to the moment the chat goes idle; anything added after is new to it.
    private fun finish(plan: Plan) = _state.update { st ->
        var items = closeActivity(st.items, ChatStatus.Done)
        val lastUser = items.indexOfLast { it.kind == ChatKind.User }
        val answered = items.drop(lastUser + 1).any { it.kind == ChatKind.Assistant }
        val done = if (plan.actions.isNotEmpty()) {
            // One live plan card per chat. When a follow-up changed the plan, the card moves down
            // under the new message, so the updated plan shows where the user is looking.
            // A question that left the plan as it was keeps the card as it is, and an answer given only
            // as the summary shows under the question instead of on the card further up.
            val i = items.indexOfLast { it.kind == ChatKind.Plan && it.status == ChatStatus.Pending }
            val changed = st.plan?.actions != plan.actions
            // An Updated tag tells the user this is the new version of the plan they asked to change.
            val card = ChatItem(ChatKind.Plan, plan.summary, ChatStatus.Pending, updated = i >= 0)
            items = when {
                i < 0 -> items + card
                changed -> items.filterIndexed { idx, _ -> idx != i } + card
                answered || plan.summary.isBlank() || plan.summary == items[i].text -> items
                else -> items + ChatItem(ChatKind.Assistant, plan.summary)
            }
            st.copy(busy = false, plan = plan, items = items)
        } else {
            if (!answered) {
                items = items + ChatItem(ChatKind.Assistant, plan.summary.ifBlank { "No changes needed." })
            }
            // A follow-up may have removed every planned change.
            val i = items.indexOfLast { it.kind == ChatKind.Plan && it.status == ChatStatus.Pending }
            if (i >= 0) items = items.toMutableList().also { it[i] = it[i].copy(status = ChatStatus.Discarded) }
            st.copy(busy = false, plan = null, items = items)
        }
        seen = done.items.size
        done
    }

    /** A note in the open chat while the AI works, shown above its live steps. */
    fun note(text: String) = _state.update { st ->
        val i = st.items.indexOfLast { it.kind == ChatKind.Activity && it.status == ChatStatus.Running }
        val note = ChatItem(ChatKind.Note, text)
        st.copy(items = if (i < 0) st.items + note else st.items.toMutableList().also { it.add(i, note) })
    }

    /** After Apply or Discard: close the card, tell the AI, add a note. */
    fun planDone(outcome: ChatStatus, note: String, undoAt: Long? = null, made: List<String> = emptyList()) {
        session?.let { FileAgent.planDone(it, outcome.key) }
        _state.update { st ->
            val i = st.items.indexOfLast { it.kind == ChatKind.Plan && it.status == ChatStatus.Pending }
            val items = if (i >= 0) st.items.toMutableList().also { it[i] = it[i].copy(status = outcome) } else st.items
            // A new zip shows as a file card under the result, to open or share it.
            val shown = if (made.isEmpty()) emptyList() else listOf(ChatItem(ChatKind.Files, "", images = made))
            st.copy(plan = null, items = items + ChatItem(ChatKind.Note, note, undoAt = undoAt) + shown)
        }
        scope.launch { persist() }
    }

    /** Shows a plan made without the AI (Quick sort) in the open chat, ready to Apply. */

    /** Saves which files are ticked in the picture grid at [index]. */
    fun setPicked(index: Int, picked: List<String>) {
        _state.update { st ->
            val item = st.items.getOrNull(index)?.takeIf { it.kind == ChatKind.Files } ?: return@update st
            st.copy(items = st.items.toMutableList().also { it[index] = item.copy(picked = picked) })
        }
        scope.launch { persist() }
    }

    fun showQuickPlan(request: String, plan: Plan, tidy: String? = null) {
        if (_state.value.busy) return
        val id = _state.value.chatId ?: store.newId()
        val shown = plan.takeIf { p -> p.actions.any { it !is PlannedAction.Mkdir } }
        _state.update { st ->
            // A new plan replaces one still waiting, so the older card closes instead of staying
            // open. "Already tidy" (no plan) leaves a waiting plan as it is.
            val old = st.items.indexOfLast { it.kind == ChatKind.Plan && it.status == ChatStatus.Pending }
            val before = if (shown == null || old < 0) {
                st.items
            } else {
                st.items.toMutableList().also { it[old] = it[old].copy(status = ChatStatus.Discarded) }
            }
            val items = before + ChatItem(ChatKind.User, request) +
                if (shown != null) {
                    ChatItem(ChatKind.Plan, plan.summary, ChatStatus.Pending)
                } else {
                    ChatItem(ChatKind.Assistant, tidy ?: "Already tidy. Nothing to sort.")
                }
            st.copy(
                chatId = id,
                title = if (st.items.isEmpty()) request else st.title,
                items = items,
                plan = shown ?: st.plan,
                error = null,
            )
        }
        scope.launch { persist() }
    }

    fun addNote(note: String) {
        _state.update { it.copy(items = it.items + ChatItem(ChatKind.Note, note)) }
        scope.launch { persist() }
    }

    /**
     * One save at a time, and the chat is read inside it: changes save from several threads, and an
     * older one that ended last would bring back a plan already carried out and lose its Undo.
     */
    @Synchronized
    private fun saveNow(): Boolean {
        val st = _state.value
        val id = st.chatId ?: return false
        runCatching {
            store.save(
                SavedChat(
                    id = id,
                    title = st.title,
                    updated = System.currentTimeMillis(),
                    items = st.items,
                    sessionJson = session?.let { FileAgent.exportSession(it) },
                    pendingPlan = st.plan,
                    places = st.places,
                    aiSeen = seen,
                ),
            )
        }
        return true
    }

    /** Saves the open chat as it is now, then refreshes the list of chats. */
    private fun persist() {
        if (!saveNow()) return
        _state.update { it.copy(chats = store.list()) }
        onChatsChanged()
    }

    /** Re-reads saved chats, e.g. after a restore from the cloud. */
    fun reloadChats() = _state.update { it.copy(chats = store.list()) }

    private companion object {
        /** Longest chat name, so it still fits the top bar and the chat list. */
        const val MAX_TITLE = 60
    }
}

fun AgentEvent.describe() = when (this) {
    is AgentEvent.Thinking -> text
    is AgentEvent.Note -> text.lines().joinToString(" ") { it.trim() }.trim()
    is AgentEvent.ToolUsed -> when (name) {
        "remember" -> "Saved to memory: $detail"
        "look_at" -> "Watched $detail"
        "file_details" -> "Checked details of $detail"
        "folder_sizes" -> "Counted every file in $detail"
        "find_picture" -> "Searched for the picture in $detail"
        else -> "Looked at $detail"
    }
    is AgentEvent.Proposed -> "Planned: ${action.label()}"
    is AgentEvent.Rejected -> "Skipped: $reason"
    is AgentEvent.Unproposed -> "Removed from plan: $path ($count)"
    is AgentEvent.ShowFiles -> "Showed ${paths.size} files"
    is AgentEvent.OpenFolder -> "Opened ${path.ifEmpty { "Files" }} in Files"
}
