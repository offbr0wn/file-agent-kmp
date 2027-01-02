package dev.fileagent.desktop.chat

import androidx.lifecycle.viewModelScope
import dev.fileagent.agent.keeping
import dev.fileagent.app.Provider
import dev.fileagent.app.account.AccountRepository
import dev.fileagent.app.account.HostedPlan
import dev.fileagent.app.account.HostedState
import dev.fileagent.app.ai.AiRepository
import dev.fileagent.app.chat.AgentRunner
import dev.fileagent.app.chat.ChatKind
import dev.fileagent.app.chat.ChatStatus
import dev.fileagent.app.chat.RunState
import dev.fileagent.app.data.UndoHistory
import dev.fileagent.app.mvi.MviViewModel
import dev.fileagent.desktop.account.FREE_MESSAGES
import dev.fileagent.desktop.data.Place
import dev.fileagent.desktop.data.Undone
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The chat beside the files: questions, the AI's steps and answers, and its plans. */
class ChatViewModel(
    private val runner: AgentRunner,
    private val files: ChatFiles,
    private val places: StateFlow<List<Place>>,
    private val history: UndoHistory,
    private val ai: AiRepository,
    private val account: AccountRepository,
    private val io: CoroutineDispatcher,
    private val now: () -> Long = System::currentTimeMillis,
) : MviViewModel<ChatState, ChatIntent, ChatEffect>(ChatState()) {
    /** The folder open in the middle of the window. */
    private var folder = ""

    init {
        viewModelScope.launch { runner.state.collect(::show) }
        viewModelScope.launch { runner.folderRequests.collect { if (it.isNotEmpty()) sendEffect(ChatEffect.OpenFolder(it)) } }
        viewModelScope.launch { history.batches.collect { all -> setState { copy(newestChange = all.lastOrNull()?.appliedAtMillis) } } }
        viewModelScope.launch {
            places.collect { all ->
                val names = all.map { it.name }
                setState { copy(places = names) }
                val left = runner.state.value.places.filter { it in names }
                if (left != runner.state.value.places) runner.setPlaces(left.ifEmpty { names.take(1) })
            }
        }
        viewModelScope.launch {
            combine(ai.active, account.hosted) { active, hosted -> active to hosted }.collect { (active, hosted) ->
                setState { copy(provider = active.provider, messagesLeft = hosted.messagesLeft, free = hosted.plan == HostedPlan.Free) }
                // An AI can answer again: the question that waited goes to it by itself.
                val waiting = current.held
                if (waiting != null && !outOfMessages()) {
                    setState { copy(held = null) }
                    ask(waiting.text, waiting.pictures)
                }
            }
        }
    }

    override fun onIntent(intent: ChatIntent) {
        when (intent) {
            is ChatIntent.Send -> send(intent)
            ChatIntent.Stop -> runner.stop()
            ChatIntent.Retry -> current.items.lastOrNull { it.kind == ChatKind.User }?.let { question(it.text, it.images) }
            ChatIntent.NewChat -> if (!current.changingFiles) {
                runner.newChat()
                setState { copy(held = null, pictures = emptyList(), pictureProblem = false) }
                aboutFolder()
            }
            is ChatIntent.OpenChat -> if (!current.changingFiles) {
                runner.openChat(intent.id)
                setState { copy(held = null, pictures = emptyList(), pictureProblem = false) }
            }
            is ChatIntent.TogglePlace -> toggle(intent.name)
            is ChatIntent.FolderShown -> {
                folder = intent.path
                if (current.isNew) aboutFolder()
            }
            ChatIntent.AddPicture -> sendEffect(ChatEffect.PickPicture)
            is ChatIntent.PicturePicked -> viewModelScope.launch {
                val saved = withContext(io) { files.savePicture(intent.file) }
                setState { copy(pictures = pictures + listOfNotNull(saved), pictureProblem = saved == null) }
            }
            is ChatIntent.RemovePicture -> setState { copy(pictures = pictures - intent.picture) }
            is ChatIntent.Tick -> if (current.applying == null) {
                setState {
                    val row = intent.row
                    copy(plan = plan?.run { copy(unticked = if (row in unticked) unticked - row else unticked + row) })
                }
            }
            is ChatIntent.TickFolder -> if (current.applying == null) {
                setState { copy(plan = plan?.tickFolder(intent.folder)) }
            }
            ChatIntent.Apply -> apply()
            ChatIntent.NotNow -> if (current.applying == null && !current.busy) runner.planDone(ChatStatus.Discarded, ChatNotes.NOT_NOW)
            is ChatIntent.Undo -> undo(intent.at)
        }
    }

    private suspend fun show(run: RunState) {
        val before = current
        val plan = run.plan?.let { withContext(io) { files.describe(it) } }
        setState {
            // Ticks stay on what the new plan still has in it.
            val off = this.plan?.takeIf { run.chatId == chatId }?.run { rows.filter { it.index in unticked }.map { it.action } }.orEmpty()
            copy(
                chatId = run.chatId,
                title = run.title,
                items = run.items,
                busy = run.busy,
                plan = plan?.run { copy(unticked = rows.filter { it.action in off }.map { it.index }.toSet()) },
                chats = run.chats,
                chatPlaces = run.places,
            )
        }
        if (before.busy && !run.busy) {
            // The AI may have undone something, and used a message.
            sendEffect(ChatEffect.FilesChanged)
            if (current.provider == Provider.Hosted) viewModelScope.launch { account.refresh() }
        }
    }

    /** A new chat is about the folder on screen. */
    private fun aboutFolder() {
        val place = folder.substringBefore('/')
        if (place.isNotEmpty() && runner.state.value.places != listOf(place)) runner.setPlaces(listOf(place))
    }

    private fun toggle(name: String) {
        val now = current.chatPlaces
        val next = if (name in now) now - name else now + name
        if (next.isNotEmpty() && !current.busy) runner.setPlaces(next)
    }

    private fun send(intent: ChatIntent.Send) {
        val pictures = current.pictures
        val nothing = intent.text.isBlank() && pictures.isEmpty()
        if (nothing || current.busy || current.changingFiles || current.held != null) return
        intent.sorting?.let { runner.showQuickPlan(it.request, it) }
        setState { copy(pictures = emptyList(), pictureProblem = false) }
        question(intent.text.trim(), pictures)
    }

    private fun question(text: String, pictures: List<String>) {
        if (current.busy) return
        if (!outOfMessages()) {
            ask(text, pictures)
            return
        }
        // Held first, so the card shows at once. If they have just paid, the fresh count sends it.
        setState { copy(held = HeldQuestion(text, pictures)) }
        viewModelScope.launch { account.fresh() }
    }

    private fun ask(text: String, pictures: List<String>) {
        val beside = folder.takeIf { it.substringBefore('/') in runner.state.value.places }.orEmpty()
        runner.send(text, pictures, lookingAt = beside)
    }

    private fun outOfMessages(): Boolean {
        val hosted = account.hosted.value
        return ai.active.value.provider == Provider.Hosted && hosted.signedUp && hosted.left <= 0
    }

    private fun apply() {
        val plan = runner.state.value.plan ?: return
        val shown = current.plan ?: return
        val chosen = plan.keeping(shown.picked.map { it.index }.toSet())
        if (current.busy || current.changingFiles || shown.picked.isEmpty()) return
        val total = chosen.actions.size
        setState { copy(applying = PlanProgress(0, total)) }
        viewModelScope.launch {
            val at = now()
            val result = withContext(io) {
                runCatching {
                    files.apply(
                        chosen,
                        at,
                        onStep = { done, all -> setState { copy(applying = PlanProgress(done, all)) } },
                        onBytes = { done, all ->
                            val percent = if (all > 0) (done * 100 / all).toInt().coerceIn(0, 100) else null
                            setState {
                                if (applying == null ||
                                    applying.percent == percent
                                ) {
                                    this
                                } else {
                                    copy(applying = applying.copy(percent = percent))
                                }
                            }
                        },
                    ).also { if (it.batch.changesFiles) history.add(it.batch) }
                }.getOrNull()
            }
            setState { copy(applying = null) }
            if (result == null) {
                runner.addNote("Nothing changed. Try again.")
            } else {
                runner.planDone(ChatStatus.Applied, ChatNotes.applied(result), at.takeIf { result.batch.changesFiles })
            }
            sendEffect(ChatEffect.FilesChanged)
        }
    }

    private fun undo(at: Long) {
        if (current.busy || current.changingFiles) return
        setState { copy(undoing = true) }
        viewModelScope.launch {
            val note = withContext(io) {
                history.take(at)?.let { batch ->
                    // What could not go back stays in the history, for another try once the file is closed.
                    val undone = runCatching { files.undo(batch) }.getOrDefault(Undone(0, batch))
                    undone.left?.let(history::add)
                    ChatNotes.putBack(undone.back, undone.left?.done?.size ?: 0)
                }
            }
            setState { copy(undoing = false) }
            note?.let(runner::addNote)
            sendEffect(ChatEffect.FilesChanged)
        }
    }

    private val HostedState.messagesLeft: Int get() = if (signedUp) left else FREE_MESSAGES
}
