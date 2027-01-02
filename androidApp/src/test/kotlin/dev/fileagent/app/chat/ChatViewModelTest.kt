package dev.fileagent.app.chat

import dev.fileagent.app.account.HostedState
import dev.fileagent.app.ai.ModelInfo
import dev.fileagent.app.PlaceType
import dev.fileagent.agent.ExecutionResult
import dev.fileagent.agent.Plan
import dev.fileagent.agent.PlannedAction
import dev.fileagent.agent.UndoBatch
import dev.fileagent.agent.UndoResult
import dev.fileagent.app.PlaceConfig
import dev.fileagent.app.Provider
import dev.fileagent.app.account.AccountApi
import dev.fileagent.app.account.AccountRepository
import dev.fileagent.app.ai.AiRepository
import dev.fileagent.app.ai.AiSettings
import dev.fileagent.app.data.FakeIncomingFiles
import dev.fileagent.app.data.FileWorkRunner
import dev.fileagent.app.data.IncomingFile
import dev.fileagent.app.data.PlacesRepository
import dev.fileagent.app.data.UndoHistory
import dev.fileagent.app.review.GoodTidies
import dev.fileagent.fs.FileEntry
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import dev.fileagent.rules.TidyCheck
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val scope = TestScope(dispatcher)

    internal class FakeSession : ChatSession {
        override val state = MutableStateFlow(RunState(places = listOf("Downloads")))
        override val folderRequests = MutableSharedFlow<String>(extraBufferCapacity = 1)
        val sent = mutableListOf<String>()
        val sentShared = mutableListOf<List<String>>()
        val sentImages = mutableListOf<List<String>>()

        /** The chat each message went to. */
        val sentTo = mutableListOf<String?>()
        val quickPlans = mutableListOf<Plan>()
        val notes = mutableListOf<String>()
        var done: Pair<ChatStatus, String>? = null

        override fun newChat() = state.update { RunState(places = it.places) }

        override fun openChat(id: String) = state.update { it.copy(chatId = id) }

        override fun deleteChat(id: String) = Unit

        override fun renameChat(title: String) = state.update { it.copy(title = title) }

        override fun setPlaces(names: List<String>) = state.update { it.copy(places = names) }

        override fun send(text: String, images: List<String>, shared: List<String>) {
            sent += text
            sentShared += shared
            sentImages += images
            sentTo += state.value.chatId
        }

        var undoAt: Long? = null

        var made: List<String> = emptyList()

        override fun planDone(outcome: ChatStatus, note: String, undoAt: Long?, made: List<String>) {
            done = outcome to note
            this.made = made
            this.undoAt = undoAt
            state.update { it.copy(plan = null) }
        }

        val picks = mutableMapOf<Int, List<String>>()

        override fun setPicked(index: Int, picked: List<String>) {
            picks[index] = picked
        }

        val tidyReplies = mutableListOf<String?>()

        override fun showQuickPlan(request: String, plan: Plan, tidy: String?) {
            quickPlans += plan
            tidyReplies += tidy
            // Like the real chat: the request and its reply (or plan) arrive as rows.
            val reply = if (plan.actions.isEmpty()) ChatItem(ChatKind.Assistant, tidy.orEmpty()) else ChatItem(ChatKind.Plan, plan.summary, ChatStatus.Pending)
            state.update { it.copy(plan = plan.takeIf { p -> p.actions.isNotEmpty() }, items = it.items + ChatItem(ChatKind.User, request) + reply) }
        }

        override fun addNote(note: String) {
            notes += note
        }
    }

    private val goodTidies = GoodTidies()

    internal class FakeFiles : ChatFiles {
        var applied: Plan? = null
        var undone: UndoBatch? = null
        var onUndo: (UndoBatch) -> Unit = {}
        var failAll = false

        override fun phoneFolders() = listOf("DCIM", "Download")

        override fun localFileFor(placePath: String): File? = null

        override suspend fun nasThumb(placePath: String): File? = null

        var sortPlan: (String) -> Plan = { place ->
            Plan("sort", "Sorted", listOf(PlannedAction.Move("$place/a.jpg", "$place/Sorted/image/a.jpg", "image")))
        }

        override fun quickSortPlan(place: String) = sortPlan(place)

        var tidy = TidyCheck(filesInFolders = 3, moreThan = false, folders = 1, hidden = 0, sortedBefore = false, kinds = emptyList())

        override fun tidyCheck(place: String) = tidy

        var stats: HomeStats? = HomeStats(toSort = 84, installers = 12, duplicates = 8, bigFiles = 5)
        val statsAsked = mutableListOf<String>()

        override fun homeStats(place: String): HomeStats? {
            statsAsked += place
            return stats
        }

        var space: FreeSpaceFind? = null
        val spaceAsked = mutableListOf<Pair<String, Set<SpaceKind>>>()

        override fun freeSpace(place: String, kinds: Set<SpaceKind>, onProgress: (SpaceProgress) -> Unit): FreeSpaceFind? {
            spaceAsked += place to kinds
            onProgress(SpaceProgress(files = 3, listed = true, lookAlikes = 2, compared = 1))
            return space
        }

        override fun apply(plan: Plan, onProgress: (Int) -> Unit, onBytes: (Long, Long) -> Unit): ExecutionResult {
            applied = plan
            if (plan.actions.any { it is PlannedAction.Zip || it is PlannedAction.Unzip || it is PlannedAction.Copy }) {
                onBytes(0, 100)
                onBytes(50, 100)
                onBytes(100, 100)
            }
            plan.actions.indices.forEach(onProgress)
            if (failAll) return ExecutionResult(UndoBatch(plan.request, 1, emptyList()), plan.actions.map { it to "gone" })
            // The bin is a move into FileAgent Bin, as PlanExecutor does it.
            val done = plan.actions.map { if (it is PlannedAction.Delete) PlannedAction.Move(it.path, "Downloads/FileAgent Bin/1/${it.path}", it.reason) else it }
            return ExecutionResult(UndoBatch(plan.request, 1, done), emptyList())
        }

        var stuck: List<PlannedAction> = emptyList()

        override fun undo(batch: UndoBatch): UndoResult {
            undone = batch
            onUndo(batch)
            return UndoResult(stuck.map { "$it" }, batch.copy(done = stuck).takeIf { stuck.isNotEmpty() })
        }

        override fun savePicture(uri: android.net.Uri): String? = null
    }

    internal class FakeMemory : MemoryStore {
        val facts = mutableListOf("Likes tidy folders")

        override fun load() = facts.toList()

        override fun add(fact: String) {
            facts += fact
        }

        override fun remove(fact: String) {
            facts -= fact
        }
    }

    internal class FakeApi(var left: Int) : AccountApi {
        var loads = 0

        /** Holds the answer back until it completes, as a slow connection would. */
        var gate: CompletableDeferred<Unit>? = null
        var reported: String? = null
        override val token = "t"

        override fun setToken(token: String) = Unit

        override suspend fun checkKey(key: String) = Unit

        override suspend fun ensure() = Unit

        override suspend fun load(): HostedState {
            loads++
            gate?.await()
            return HostedState(signedUp = true, monthlyLeft = left)
        }

        override suspend fun signInWithGoogle(idToken: String, email: String) = Unit

        override suspend fun emailStart(email: String) = Unit

        override suspend fun emailVerify(email: String, code: String) = Unit

        override suspend fun signOut() = Unit

        override suspend fun deleteEverything() = Unit

        override suspend fun report(reply: String): Boolean {
            reported = reply
            return true
        }

        override suspend fun stripePortal() = ""
    }

    internal class FakeAi(override var provider: Provider) : AiSettings {
        override fun keyFor(p: Provider) = "key-for-${p.name}"

        override fun setKey(p: Provider, key: String) = true

        override val ownKeyProvider = Provider.Claude
        override var customBaseUrl = ""

        override fun modelFor(p: Provider) = p.defaults.firstOrNull()?.id.orEmpty()

        override fun setModel(p: Provider, model: String) = Unit

        override fun models(p: Provider) = p.defaults

        override suspend fun refreshModels(p: Provider, key: String): List<ModelInfo>? = null
    }

    private val session = FakeSession()
    private val files = FakeFiles()
    private val memory = FakeMemory()
    private var savedPlaces = listOf(PlaceConfig("Downloads", PlaceType.Local, localPath = "Download"))
    private val places = PlacesRepository({ savedPlaces }, { savedPlaces = it })
    private val undo = UndoHistory({ emptyList() }, {})
    private val incoming = FakeIncomingFiles()
    private val work = object : FileWorkRunner {
        override fun run(label: String, onFailure: () -> Unit, block: suspend () -> String) {
            scope.launch { block() }
        }
    }

    @Before fun setUp() = Dispatchers.setMain(dispatcher)

    @After fun tearDown() = Dispatchers.resetMain()

    private fun vm(provider: Provider = Provider.Claude, api: FakeApi = FakeApi(5)): ChatViewModel {
        val vm =
            ChatViewModel(session, files, memory, places, undo, work, AccountRepository(api), AiRepository(FakeAi(provider)), incoming, PlainChatText, goodTidies, dispatcher)
        scope.advanceUntilIdle()
        return vm
    }

    private fun ChatViewModel.send(intent: ChatIntent) {
        onIntent(intent)
        scope.advanceUntilIdle()
    }

    @Test fun `mirrors the active AI, the chat and memory`() {
        val vm = vm()
        val s = vm.state.value
        assertEquals(Provider.Claude, s.provider)
        assertTrue(s.hasApiKey)
        assertEquals(listOf("Downloads"), s.chatPlaces)
        assertEquals(listOf("Likes tidy folders"), s.memory)
    }

    @Test fun `renames the open chat`() {
        val vm = vm()
        vm.send(ChatIntent.RenameChat("Sorting my Downloads"))
        scope.advanceUntilIdle()
        assertEquals("Sorting my Downloads", vm.state.value.title)
    }

    @Test fun `try again sends the last message once more`() {
        val vm = vm()
        vm.send(ChatIntent.Retry)
        assertEquals(emptyList<String>(), session.sent)
        session.state.update {
            it.copy(items = listOf(ChatItem(ChatKind.User, "find duplicates"), ChatItem(ChatKind.Error, "AI error 503: busy")))
        }
        scope.advanceUntilIdle()
        vm.send(ChatIntent.Retry)
        assertEquals(listOf("find duplicates"), session.sent)
    }

    @Test fun `try again sends the pictures again, with or without words`() {
        val vm = vm()
        val failed = ChatItem(ChatKind.Error, "AI error 503: busy")
        session.state.update { it.copy(items = listOf(ChatItem(ChatKind.User, "where is this?", images = listOf("/p/1.jpg")), failed)) }
        scope.advanceUntilIdle()
        vm.send(ChatIntent.Retry)
        session.state.update { it.copy(items = listOf(ChatItem(ChatKind.User, "", images = listOf("/p/2.jpg")), failed)) }
        scope.advanceUntilIdle()
        vm.send(ChatIntent.Retry)
        assertEquals(listOf("where is this?", ""), session.sent)
        assertEquals(listOf(listOf("/p/1.jpg"), listOf("/p/2.jpg")), session.sentImages)
    }

    /** File Agent AI with no messages left, as far as the phone knows. */
    private fun outOfMessages(api: FakeApi): ChatViewModel {
        val repo = AccountRepository(api)
        val vm = ChatViewModel(session, files, memory, places, undo, work, repo, AiRepository(FakeAi(Provider.Hosted)), incoming, PlainChatText, goodTidies, dispatcher)
        scope.launch { repo.refresh() }
        scope.advanceUntilIdle()
        return vm
    }

    @Test fun `a message that couldn't go goes back in the box`() {
        val vm = outOfMessages(FakeApi(left = 0))
        vm.send(ChatIntent.Send("a long question"))
        assertEquals("a long question", vm.state.value.unsent?.text)
        assertFalse(vm.state.value.working)
        vm.send(ChatIntent.UnsentBack)
        assertNull(vm.state.value.unsent)
        // Only what was typed: a tapped button is still there to tap.
        vm.send(ChatIntent.Choose("Yes"))
        assertNull(vm.state.value.unsent)
    }

    @Test fun `a message on its way stays with its chat, and goes once`() {
        val api = FakeApi(left = 0)
        session.state.update { it.copy(chatId = "one") }
        val vm = outOfMessages(api)
        api.left = 10
        val gate = CompletableDeferred<Unit>().also { api.gate = it }
        vm.send(ChatIntent.Send("hello"))
        vm.send(ChatIntent.OpenChat("two"))
        vm.send(ChatIntent.Send("hello"))
        gate.complete(Unit)
        scope.advanceUntilIdle()
        assertEquals(listOf("hello"), session.sent)
        assertEquals(listOf<String?>("one"), session.sentTo)
        vm.send(ChatIntent.OpenChat("two"))
        assertEquals("two", vm.state.value.chatId)
    }

    @Test fun `sends a message, but not a blank one`() {
        val vm = vm()
        vm.send(ChatIntent.Send("tidy my downloads"))
        vm.send(ChatIntent.Send("  "))
        assertEquals(listOf("tidy my downloads"), session.sent)
    }

    @Test fun `out of File Agent AI messages opens the plan sheet instead of sending`() {
        val api = FakeApi(left = 0)
        val repo = AccountRepository(api)
        val vm = ChatViewModel(session, files, memory, places, undo, work, repo, AiRepository(FakeAi(Provider.Hosted)), incoming, PlainChatText, goodTidies, dispatcher)
        scope.launch { repo.refresh() }
        scope.advanceUntilIdle()
        vm.send(ChatIntent.Send("hello"))
        assertTrue(session.sent.isEmpty())
        assertTrue(repo.notices.value.usageSheet)
        // Just paid: the fresh check lets it through.
        api.left = 10
        vm.send(ChatIntent.Send("hello"))
        assertEquals(listOf("hello"), session.sent)
    }

    @Test fun `loads home counts for the chat's first folder`() {
        val vm = vm()
        vm.send(ChatIntent.LoadHomeStats)
        assertEquals(listOf("Downloads"), files.statsAsked)
        assertEquals(HomeStats(84, 12, 8, 5), vm.state.value.homeStats)
    }

    @Test fun `home counts count files right inside the folder`() {
        fun f(name: String, size: Long = 10, dir: Boolean = false) = FileEntry("Downloads/$name", name, dir, size, 0)
        val stats = HomeStats.of(
            listOf(
                f("app.apk"),
                f("app (1).apk"),
                f("other.apk", size = 99),
                f("movie.mkv", size = HomeStats.BIG_FILE),
                f(".hidden"),
                f("film.mp4.crdownload"),
                f("Sorted", size = 0, dir = true),
                f("empty.txt", size = 0),
                f("empty (1).txt", size = 0),
            ),
        )
        assertEquals(HomeStats(toSort = 6, installers = 3, duplicates = 1, bigFiles = 1), stats)
    }

    private fun entry(path: String, size: Long, modified: Long = 0) = FileEntry(path, path.substringAfterLast('/'), false, size, modified)

    @Test fun `free up space shows one plan of everything it found, all ticked`() {
        files.space = FreeSpaceFind(
            "Downloads",
            scanned = 40,
            copies = listOf(CopySet(entry("Downloads/a.jpg", 400), listOf(entry("Downloads/a (1).jpg", 400)))),
            bigOld = listOf(entry("Downloads/big.iso", 500L shl 20)),
            installers = listOf(entry("Downloads/app.apk", 100)),
        )
        val vm = vm()
        vm.send(ChatIntent.FreeUpSpace())
        assertEquals(listOf("Downloads" to SpaceKind.entries.toSet()), files.spaceAsked)
        assertNull(vm.state.value.spaceCheck)
        val plan = session.quickPlans.single()
        assertTrue(SpaceItem.isSpacePlan(plan))
        assertEquals("Free up space", plan.request)
        assertEquals(listOf("Downloads/a (1).jpg", "Downloads/big.iso", "Downloads/app.apk"), plan.actions.map { (it as PlannedAction.Delete).path })
        assertEquals(SpaceItem("Downloads/a (1).jpg", SpaceKind.Copies, 400, "Downloads/a.jpg", null), SpaceItem.of(plan.actions[0]))
        assertEquals(setOf(0, 1, 2), vm.state.value.selected)
    }

    @Test fun `free up space bins the ticked files and says how much it freed`() {
        files.space = FreeSpaceFind(
            "Downloads",
            scanned = 2,
            bigOld = listOf(entry("Downloads/big.iso", 2L shl 30), entry("Downloads/keep.iso", 1L shl 30)),
        )
        val vm = vm()
        vm.send(ChatIntent.FreeUpSpace(setOf(SpaceKind.BigOld)))
        assertEquals("Find big old files", session.quickPlans.single().request)
        vm.send(ChatIntent.Toggle(1))
        vm.send(ChatIntent.ApplyPlan)
        assertEquals(listOf("Downloads/big.iso"), files.applied!!.actions.map { (it as PlannedAction.Delete).path })
        assertEquals(ChatStatus.Applied to "Freed 2.0 GB, 1 in bin", session.done)
    }

    @Test fun `free up space says what it checked when there is nothing to free`() {
        files.space = FreeSpaceFind("Downloads", scanned = 858)
        val vm = vm()
        files.stats = HomeStats(toSort = 0, installers = 0, duplicates = 0, bigFiles = 0)
        vm.send(ChatIntent.FreeUpSpace(setOf(SpaceKind.Copies)))
        assertEquals(
            "No copies in Downloads.\n::tags Checked 858 files | No two files are the same\n::choices Find big old files | Find old installers",
            session.tidyReplies.single(),
        )
        assertTrue(session.quickPlans.single().actions.isEmpty())
    }

    @Test fun `nothing to free still points to loose files Quick sort can move`() {
        files.space = FreeSpaceFind("Downloads", scanned = 405)
        files.stats = HomeStats(toSort = 2, installers = 0, duplicates = 0, bigFiles = 0)
        val vm = vm()
        vm.send(ChatIntent.FreeUpSpace(setOf(SpaceKind.Installers)))
        assertEquals(
            "No old installers in Downloads.\n::tags Checked 405 files | No .apk files\n" +
                "2 files are still loose at the top of Downloads. Quick sort can put them in folders, free.\n" +
                "::choices Quick sort Downloads | Find copies | Find big old files",
            session.tidyReplies.single(),
        )
    }

    @Test fun `all three checks with nothing loose offer no buttons`() {
        assertEquals(
            "Nothing to free up in Downloads.\n::tags Checked 1 file | No copies | No big old files | No old installers",
            ChatReplies.nothingToFree("Downloads", 1, SpaceKind.entries.toSet(), loose = 0),
        )
    }

    @Test fun `free check buttons run without the AI, other buttons go to the AI`() {
        files.space = FreeSpaceFind("Downloads", scanned = 3)
        val vm = vm()
        vm.send(ChatIntent.Choose("Find copies"))
        assertEquals(listOf("Downloads" to setOf(SpaceKind.Copies)), files.spaceAsked)
        vm.send(ChatIntent.Choose("Quick sort Downloads"))
        assertEquals("Sorted by type, no AI", session.quickPlans.last().summary)
        vm.send(ChatIntent.Choose("Show folder sizes"))
        assertEquals(listOf("Show folder sizes"), session.sent)
    }

    @Test fun `free up space swaps the checking card for its result in one step`() {
        files.space = FreeSpaceFind("Downloads", scanned = 402)
        val vm = vm()
        val seen = mutableListOf<ChatState>()
        val watch = scope.launch(UnconfinedTestDispatcher(scope.testScheduler)) { vm.state.collect { seen += it } }
        vm.send(ChatIntent.FreeUpSpace())
        watch.cancel()
        assertTrue(seen.any { it.spaceCheck != null })
        val after = seen.dropWhile { it.spaceCheck == null }
        // Never the empty chat (Home) between the two, and never both at once.
        assertTrue(after.none { it.items.isEmpty() && it.spaceCheck == null })
        assertTrue(after.none { it.items.isNotEmpty() && it.spaceCheck != null })
        assertNull(vm.state.value.spaceCheck)
        assertEquals(2, vm.state.value.items.size)
    }

    @Test fun `free up space needs a folder`() {
        session.state.update { it.copy(places = emptyList()) }
        val vm = vm()
        vm.send(ChatIntent.FreeUpSpace())
        assertTrue(files.spaceAsked.isEmpty())
    }

    @Test fun `quick sort shows a plan with every action ticked`() {
        val vm = vm()
        vm.send(ChatIntent.QuickSort)
        assertEquals("Sorted by type, no AI", session.quickPlans.single().summary)
        assertEquals(setOf(0), vm.state.value.selected)
    }

    @Test fun `quick sort from the file manager sorts the folder it names`() {
        val vm = vm()
        vm.send(ChatIntent.QuickSortFolder("Downloads/Old"))
        assertEquals("Downloads/Old/a.jpg", (session.quickPlans.single().actions.single() as PlannedAction.Move).from)
    }

    @Test fun `quick sort with nothing to move says why`() {
        files.sortPlan = { Plan("sort", "Sorted", listOf(PlannedAction.Mkdir("$it/Sorted", "root"))) }
        val vm = vm()
        vm.send(ChatIntent.QuickSortFolder("Downloads"))
        scope.advanceUntilIdle()
        assertEquals(
            "Downloads is already tidy. Every file is inside a folder.\n" +
                "::stat 0 loose files | 3 files in your folder\n" +
                "::tags Your folders stay as they are\n" +
                "::choices Tidy inside the folders | Show folder sizes",
            session.tidyReplies.single(),
        )
    }

    @Test fun `quick sort with moves has no tidy reply`() {
        val vm = vm()
        vm.send(ChatIntent.QuickSortFolder("Downloads"))
        scope.advanceUntilIdle()
        assertNull(session.tidyReplies.single())
    }

    @Test fun `tidy reply after an earlier quick sort shows kinds`() {
        val check = TidyCheck(
            filesInFolders = 148,
            moreThan = false,
            folders = 6,
            hidden = 2,
            sortedBefore = true,
            kinds = listOf("Images" to 92, "Documents" to 31, "Videos" to 17, "Audio" to 5, "Other" to 3),
        )
        assertEquals(
            "Download is already tidy, so nothing needs to move.\n" +
                "::stat 0 loose files | 148 files already sit in 6 folders\n" +
                "::bar Images 92 | Documents 31 | Videos 17 | Other 8\n" +
                "::tags Checked all of Download | Nothing moved | 2 hidden files left alone\n" +
                "::choices Tidy inside the folders | Find big files | Show folder sizes",
            ChatReplies.tidyReply("Download", check),
        )
    }

    @Test fun `tidy reply for one file reads as one`() {
        val check = TidyCheck(1, moreThan = false, folders = 1, hidden = 0, sortedBefore = true, kinds = listOf("Images" to 1))
        assertTrue(ChatReplies.tidyReply("Download", check).contains("::stat 0 loose files | 1 file already sits in 1 folder\n"))
    }

    @Test fun `tidy reply for an empty folder`() {
        val check = TidyCheck(0, moreThan = false, folders = 0, hidden = 1, sortedBefore = false, kinds = emptyList())
        assertEquals(
            "Telegram is empty, so there's nothing to sort.\n::tags 1 hidden file left alone\n::choices Find big files | Show folder sizes",
            ChatReplies.tidyReply("Telegram", check),
        )
    }

    @Test fun `tidy reply for a huge folder says more than`() {
        val check = TidyCheck(5000, moreThan = true, folders = 12, hidden = 0, sortedBefore = false, kinds = emptyList())
        assertTrue(ChatReplies.tidyReply("DCIM", check).contains("::stat 0 loose files | 5,000+ files in 12 of your folders"))
    }

    @Test fun `the chat stays put while its plan is carried out`() {
        val vm = vm()
        val plan = Plan("sort", "Sorted", listOf(PlannedAction.Move("Downloads/a", "Downloads/b/a", "")))
        session.state.update { it.copy(chatId = "one", plan = plan, items = listOf(ChatItem(ChatKind.Plan, "Sorted", ChatStatus.Pending))) }
        scope.advanceUntilIdle()

        vm.onIntent(ChatIntent.ApplyPlan)
        // Moving files can take minutes. Leaving, asking or closing the card now put the result in the wrong chat.
        listOf(
            ChatIntent.OpenChat("two"),
            ChatIntent.NewChat,
            ChatIntent.DeleteChat("one"),
            ChatIntent.Send("and the photos?"),
            ChatIntent.QuickSort,
            ChatIntent.BinPicked(listOf("Downloads/c")),
            ChatIntent.DiscardPlan,
        ).forEach(vm::onIntent)
        assertNull(session.done)
        scope.advanceUntilIdle()

        assertEquals("one", vm.state.value.chatId)
        assertEquals(ChatStatus.Applied to "Moved 1", session.done)
        assertEquals(emptyList<String>(), session.sent)
        assertEquals(emptyList<Plan>(), session.quickPlans)

        vm.send(ChatIntent.OpenChat("two"))
        assertEquals("two", vm.state.value.chatId)
    }

    @Test fun `a check started in one chat doesn't show up in the next`() {
        val vm = vm()
        session.state.update { it.copy(chatId = "one") }
        scope.advanceUntilIdle()

        vm.onIntent(ChatIntent.FreeUpSpace(setOf(SpaceKind.Copies)))
        vm.onIntent(ChatIntent.QuickSortFolder("Downloads/Old"))
        vm.onIntent(ChatIntent.OpenChat("two"))
        scope.advanceUntilIdle()

        assertEquals(emptyList<Plan>(), session.quickPlans)
        assertNull(vm.state.value.spaceCheck)
    }

    @Test fun `ticks survive and applying runs only the ticked actions`() {
        val vm = vm()
        val plan = Plan(
            "tidy",
            "Tidy",
            listOf(
                PlannedAction.Mkdir("Downloads/Docs", "folder"),
                PlannedAction.Move("Downloads/a.pdf", "Downloads/Docs/a.pdf", "pdf"),
                PlannedAction.Move("Downloads/b.pdf", "Downloads/Docs/b.pdf", "pdf"),
            ),
        )
        session.showQuickPlan("tidy", plan)
        scope.advanceUntilIdle()
        vm.send(ChatIntent.Toggle(2))
        vm.send(ChatIntent.Toggle(0)) // the folder is kept anyway
        vm.send(ChatIntent.ApplyPlan)
        assertEquals(listOf(plan.actions[0], plan.actions[1]), files.applied?.actions)
        assertEquals(ChatStatus.Applied to "Moved 1", session.done)
        assertNull(vm.state.value.applying)
        assertEquals(1, vm.state.value.undo.size)

        vm.send(ChatIntent.UndoLast)
        assertEquals(plan.actions.take(2), files.undone?.done)
        assertEquals(listOf("Undid it"), session.notes)
        assertTrue(vm.state.value.undo.isEmpty())
    }

    @Test fun `a folder whose files are all unticked isn't made`() {
        val vm = vm()
        val plan = Plan(
            "tidy",
            "Tidy",
            listOf(
                PlannedAction.Mkdir("Downloads/Docs", "folder"),
                PlannedAction.Mkdir("Downloads/Photos", "folder"),
                PlannedAction.Move("Downloads/a.pdf", "Downloads/Docs/a.pdf", "pdf"),
                PlannedAction.Move("Downloads/b.jpg", "Downloads/Photos/b.jpg", "photo"),
            ),
        )
        session.showQuickPlan("tidy", plan)
        scope.advanceUntilIdle()
        vm.send(ChatIntent.Toggle(3))
        vm.send(ChatIntent.ApplyPlan)
        assertEquals(listOf(plan.actions[0], plan.actions[2]), files.applied?.actions)
    }

    @Test fun `a plan of only new folders makes the ticked ones`() {
        val vm = vm()
        val plan = Plan("folders", "Folders", listOf(PlannedAction.Mkdir("Downloads/A", ""), PlannedAction.Mkdir("Downloads/B", "")))
        session.showQuickPlan("folders", plan)
        scope.advanceUntilIdle()
        vm.send(ChatIntent.Toggle(1))
        vm.send(ChatIntent.ApplyPlan)
        assertEquals(listOf(plan.actions[0]), files.applied?.actions)
    }

    @Test fun `a plan that copies and bins says what went in the bin`() {
        val vm = vm()
        val plan = Plan(
            "copy and bin",
            "Copy",
            listOf(
                PlannedAction.Copy("Camera/a.jpg", "NAS/Photos/a.jpg", "copy"),
                PlannedAction.Move("Downloads/c.pdf", "Downloads/Docs/c.pdf", "pdf"),
                PlannedAction.Delete("Downloads/b.apk", "installer"),
            ),
        )
        session.showQuickPlan("copy and bin", plan)
        scope.advanceUntilIdle()
        vm.send(ChatIntent.ApplyPlan)
        assertEquals(ChatStatus.Applied to "Copied 1, originals kept, moved 1, 1 in bin", session.done)
    }

    @Test fun `only a plan with nothing failed counts as a good tidy`() {
        val good = mutableListOf<Long>()
        val job = scope.launch { goodTidies.done.collect { good += it } }
        val vm = vm()
        val plan = Plan("tidy", "Sort", listOf(PlannedAction.Move("Downloads/a.jpg", "Downloads/Images/a.jpg", "photo")))
        session.showQuickPlan("tidy", plan)
        scope.advanceUntilIdle()
        vm.send(ChatIntent.ApplyPlan)
        assertEquals(listOf(vm.state.value.undo.single().appliedAtMillis), good)

        files.failAll = true
        session.showQuickPlan("tidy", plan)
        scope.advanceUntilIdle()
        vm.send(ChatIntent.ApplyPlan)
        assertEquals(1, good.size)
        job.cancel()
    }

    @Test fun `a plan of renames says Renamed`() {
        val vm = vm()
        val plan = Plan(
            "rename",
            "Rename",
            listOf(
                PlannedAction.Move("Pictures/5.jpg", "Pictures/Ripple Cyan 05.jpg", "name"),
                PlannedAction.Move("Pictures/6.jpg", "Pictures/Ripple Pink 06.jpg", "name"),
            ),
        )
        session.showQuickPlan("rename", plan)
        scope.advanceUntilIdle()
        vm.send(ChatIntent.ApplyPlan)
        assertEquals(ChatStatus.Applied to "Renamed 2", session.done)
    }

    @Test fun `a copy plan says Copied and keeps the originals`() {
        val vm = vm()
        val plan = Plan(
            "copy",
            "Copy",
            listOf(
                PlannedAction.Copy("Camera/a.jpg", "NAS/Photos/a.jpg", "copy"),
                PlannedAction.Copy("Camera/b.jpg", "NAS/Photos/b.jpg", "copy"),
            ),
        )
        session.showQuickPlan("copy", plan)
        scope.advanceUntilIdle()
        vm.send(ChatIntent.ApplyPlan)
        assertEquals(ChatStatus.Applied to "Copied 2, originals kept", session.done)
        assertTrue(session.made.isEmpty())
        assertNull(vm.state.value.applying)
        assertEquals(1, vm.state.value.undo.size)
    }

    @Test fun `a zip plan says Zipped and shows the new zip`() {
        val vm = vm()
        val plan = Plan("zip", "Zip", listOf(PlannedAction.Zip(listOf("Download/Ripple"), "Download/Ripple.zip", "zip")))
        session.showQuickPlan("zip", plan)
        scope.advanceUntilIdle()
        vm.send(ChatIntent.ApplyPlan)
        assertEquals(ChatStatus.Applied to "Zipped 1", session.done)
        assertEquals(listOf("Download/Ripple.zip"), session.made)
        assertNull(vm.state.value.applying)
        assertNull(vm.state.value.applyingFraction)
        assertEquals(1, vm.state.value.undo.size)
    }

    @Test fun `an unzip plan says Unzipped`() {
        val vm = vm()
        session.showQuickPlan("unzip", Plan("unzip", "Unzip", listOf(PlannedAction.Unzip("Download/B.zip", "Download/B", "unzip"))))
        scope.advanceUntilIdle()
        vm.send(ChatIntent.ApplyPlan)
        assertEquals(ChatStatus.Applied to "Unzipped 1", session.done)
        assertTrue(session.made.isEmpty())
    }

    @Test fun `a second Undo tap puts back the change before, not the same one again`() {
        val first = UndoBatch("first", 1, listOf(PlannedAction.Move("Downloads/a", "Downloads/A/a", "x")))
        val second = UndoBatch("second", 2, listOf(PlannedAction.Move("Downloads/b", "Downloads/B/b", "x")))
        undo.add(first)
        undo.add(second)
        val vm = vm()
        val undone = mutableListOf<UndoBatch>()
        files.onUndo = { undone += it }
        vm.onIntent(ChatIntent.UndoLast)
        vm.onIntent(ChatIntent.UndoLast) // tapped again before the first finished
        scope.advanceUntilIdle()
        assertEquals(listOf(second, first), undone)
        assertEquals(listOf("Undid it", "Undid it"), session.notes)
        assertTrue(vm.state.value.undo.isEmpty())
    }

    @Test fun `an Undo that put nothing back doesn't say it worked`() {
        val moves = listOf("a", "b").map { PlannedAction.Move("Downloads/$it", "NAS/$it", "x") }
        undo.add(UndoBatch("to the NAS", 1, moves))
        val vm = vm()
        files.stuck = moves
        vm.send(ChatIntent.UndoLast)
        assertEquals(listOf("Couldn't undo it"), session.notes)
        assertEquals(1, vm.state.value.undo.size)
    }

    @Test fun `what Undo could not put back can be tried again`() {
        val moves = listOf("a", "b").map { PlannedAction.Move("Downloads/$it", "NAS/$it", "x") }
        undo.add(UndoBatch("to the NAS", 1, moves))
        val vm = vm()
        files.stuck = moves.take(1)
        vm.send(ChatIntent.UndoLast)
        assertEquals(listOf("Undid part of it. 1 couldn't be put back"), session.notes)
        assertEquals(1L, undoableChange(1L, vm.state.value.undo))

        files.stuck = emptyList()
        vm.send(ChatIntent.UndoChange(1))
        assertEquals(moves.take(1), files.undone?.done)
        assertTrue(vm.state.value.undo.isEmpty())
    }

    @Test fun `the result of a change offers Undo while it is the newest change`() {
        val vm = vm()
        session.showQuickPlan("tidy", Plan("tidy", "Tidy", listOf(PlannedAction.Move("Downloads/a", "Downloads/A/a", "x"))))
        scope.advanceUntilIdle()
        vm.send(ChatIntent.ApplyPlan)
        assertEquals(1L, session.undoAt)
        assertEquals(1L, undoableChange(session.undoAt, vm.state.value.undo))

        // Something newer (e.g. a change in Files) hides it, and a stale tap does nothing.
        undo.add(UndoBatch("files", 2, listOf(PlannedAction.Move("Downloads/b", "Downloads/c", "x"))))
        scope.advanceUntilIdle()
        assertNull(undoableChange(session.undoAt, vm.state.value.undo))
        vm.send(ChatIntent.UndoChange(1))
        assertNull(files.undone)

        // Once the newer one is undone, the chat's Undo puts its own change back.
        vm.send(ChatIntent.UndoLast)
        vm.send(ChatIntent.UndoChange(1))
        assertEquals(1L, files.undone?.appliedAtMillis)
        assertTrue(vm.state.value.undo.isEmpty())
        assertNull(undoableChange(session.undoAt, vm.state.value.undo))
    }

    @Test fun `a plan that changed nothing is not offered for undo`() {
        val vm = vm()
        files.failAll = true
        session.showQuickPlan("tidy", Plan("tidy", "Tidy", listOf(PlannedAction.Move("Downloads/a", "Downloads/A/a", "x"))))
        scope.advanceUntilIdle()
        vm.send(ChatIntent.ApplyPlan)
        assertTrue(vm.state.value.undo.isEmpty())
    }

    @Test fun `a follow-up plan keeps what was unticked`() {
        val a = PlannedAction.Delete("Downloads/a", "old")
        val b = PlannedAction.Delete("Downloads/b", "old")
        val c = PlannedAction.Delete("Downloads/c", "new")
        val kept = ChatViewModel.keepTicks(Plan("r", "s", listOf(a, b)), setOf(0), Plan("r", "s", listOf(a, b, c)))
        assertEquals(setOf(0, 2), kept)
    }

    @Test fun `ticking a folder group ticks all or none`() {
        val vm = vm()
        session.showQuickPlan("p", Plan("p", "p", List(3) { PlannedAction.Delete("Downloads/$it", "x") }))
        scope.advanceUntilIdle()
        vm.send(ChatIntent.ToggleGroup(listOf(0, 1)))
        assertEquals(setOf(2), vm.state.value.selected)
        vm.send(ChatIntent.ToggleGroup(listOf(0, 1)))
        assertEquals(setOf(0, 1, 2), vm.state.value.selected)
    }

    @Test fun `picked files become a bin plan`() {
        val vm = vm()
        vm.send(ChatIntent.BinPicked(listOf("Downloads/x.jpg", "Downloads/y.jpg")))
        assertEquals("2 picked files to the bin", session.quickPlans.single().summary)
    }

    @Test fun `binning picked files unticks them in their grid`() {
        val vm = vm()
        val grid = dev.fileagent.app.chat.ChatItem(ChatKind.Files, "", images = listOf("Downloads/x.jpg", "Downloads/y.jpg", "Downloads/z.jpg"), picked = listOf("Downloads/x.jpg", "Downloads/y.jpg"))
        session.state.update { it.copy(chatId = "c", items = listOf(grid)) }
        scope.advanceUntilIdle()
        vm.send(ChatIntent.BinPicked(listOf("Downloads/x.jpg", "Downloads/y.jpg")))
        scope.advanceUntilIdle()
        vm.send(ChatIntent.ApplyPlan)
        scope.advanceUntilIdle()
        assertEquals(mapOf(0 to emptyList<String>()), session.picks)
    }

    @Test fun `places are added to the chat and removed from it`() {
        val vm = vm()
        vm.send(ChatIntent.AddPlace(PlaceConfig(" Camera ", PlaceType.Local, localPath = "DCIM/Camera")))
        assertEquals(listOf("Downloads", "Camera"), savedPlaces.map { it.name })
        assertEquals(listOf("Downloads", "Camera"), session.state.value.places)
        vm.send(ChatIntent.AddPlace(PlaceConfig("a/b", PlaceType.Local)))
        assertEquals(2, savedPlaces.size)
        assertFalse(ChatViewModel.placeNameOk("a/b"))
        vm.send(ChatIntent.RemovePlace("Camera"))
        assertEquals(listOf("Downloads"), session.state.value.places)
        vm.send(ChatIntent.TogglePhoneFolder("Download"))
        assertTrue(savedPlaces.isEmpty())
    }

    @Test fun `picking a folder switches the chat to it instead of adding it`() {
        val vm = vm()
        vm.send(ChatIntent.ToggleChatPlace("Phone"))
        assertEquals(listOf("Downloads", "Phone"), session.state.value.places)
        vm.send(ChatIntent.PickChatPlace("Alarms"))
        assertEquals(listOf("Alarms"), session.state.value.places)
        // A new folder added while picking one folder replaces the old one too.
        vm.send(ChatIntent.AddPlace(PlaceConfig("Camera", PlaceType.Local, localPath = "DCIM/Camera"), only = true))
        assertEquals(listOf("Camera"), session.state.value.places)
        assertTrue(savedPlaces.any { it.name == "Camera" })
    }

    @Test fun `memory and settings`() {
        val vm = vm()
        vm.send(ChatIntent.AddMemory("Keeps receipts"))
        assertEquals(listOf("Likes tidy folders", "Keeps receipts"), vm.state.value.memory)
        vm.send(ChatIntent.RemoveMemory("Likes tidy folders"))
        assertEquals(listOf("Keeps receipts"), vm.state.value.memory)
        vm.send(ChatIntent.ShowSettings(true))
        assertTrue(vm.state.value.showSettings)
        vm.send(ChatIntent.ShowFiles(true))
        assertTrue(vm.state.value.showFiles)
        assertFalse(vm.state.value.busy)
    }

    @Test fun `the AI opening a folder switches to the Files tab there`() {
        val vm = vm()
        session.folderRequests.tryEmit("Download/Seal/Videos")
        scope.advanceUntilIdle()
        assertTrue(vm.state.value.showFiles)
        assertEquals("Download/Seal/Videos", vm.state.value.filesStart)
    }

    @Test fun `a reply is reported`() {
        val api = FakeApi(5)
        val vm = vm(api = api)
        var ok: Boolean? = null
        vm.send(ChatIntent.Report("bad reply") { ok = it })
        assertEquals("bad reply", api.reported)
        assertEquals(true, ok)
    }
    @Test fun `shared files start a new chat waiting in the box`() {
        incoming.known["content://a/1"] = IncomingFile("content://a/1", "IMG_1.jpg", 10, "Downloads/IMG_1.jpg", "Download")
        val vm = vm()
        vm.send(ChatIntent.ShowFiles(true))
        vm.send(ChatIntent.ShareIn(listOf("content://a/1")))
        val s = vm.state.value
        assertFalse(s.showFiles)
        assertFalse(s.sharedLoading)
        assertEquals(listOf("IMG_1.jpg"), s.shared.map { it.name })
    }

    @Test fun `shared files already in a place go straight to the AI`() {
        incoming.known["content://a/1"] = IncomingFile("content://a/1", "IMG_1.jpg", 10, "Pictures/IMG_1.jpg", "Pictures")
        val vm = vm()
        vm.send(ChatIntent.ShareIn(listOf("content://a/1")))
        vm.send(ChatIntent.Send("Zip these"))
        assertEquals(listOf("Zip these"), session.sent)
        assertEquals(listOf(listOf("Pictures/IMG_1.jpg")), session.sentShared)
        // The file's place is turned on for the chat.
        assertTrue("Pictures" in vm.state.value.chatPlaces)
        assertTrue(vm.state.value.shared.isEmpty())
    }

    @Test fun `files outside the places wait for a choice, then use copies`() {
        incoming.known["content://w/1"] = IncomingFile("content://w/1", "a.jpg", 10, null, "WhatsApp/Media")
        val vm = vm()
        vm.send(ChatIntent.ShareIn(listOf("content://w/1")))
        vm.send(ChatIntent.Send("Zip these"))
        assertTrue(session.sent.isEmpty())
        assertEquals("Zip these", vm.state.value.sharedAsk)
        vm.send(ChatIntent.ChooseShared(SharedChoice.UseCopies))
        assertEquals(listOf("a.jpg"), incoming.copied.map { it.name })
        assertEquals(listOf(listOf("From other apps/a.jpg")), session.sentShared)
        assertNull(vm.state.value.sharedAsk)
        assertTrue("From other apps" in vm.state.value.chatPlaces)
    }

    @Test fun `adding the folder works on the originals`() {
        incoming.known["content://w/1"] = IncomingFile("content://w/1", "a.jpg", 10, null, "WhatsApp/Media")
        incoming.known["content://d/2"] = IncomingFile("content://d/2", "doc.pdf", 10, null, null)
        val vm = vm()
        vm.send(ChatIntent.ShareIn(listOf("content://w/1", "content://d/2")))
        vm.send(ChatIntent.Send("Tidy these"))
        vm.send(ChatIntent.ChooseShared(SharedChoice.AddFolder))
        assertEquals(listOf("WhatsApp/Media"), incoming.foldersAdded)
        // A file whose folder can't be told is copied.
        assertEquals(listOf("doc.pdf"), incoming.copied.map { it.name })
        assertEquals(listOf(listOf("Media/a.jpg", "From other apps/doc.pdf")), session.sentShared)
    }

    @Test fun `files shared while others are being copied wait their turn`() {
        incoming.known["content://w/1"] = IncomingFile("content://w/1", "a.jpg", 10, null, null)
        incoming.known["content://w/2"] = IncomingFile("content://w/2", "b.jpg", 10, null, null)
        val vm = vm()
        vm.send(ChatIntent.ShareIn(listOf("content://w/1")))
        vm.send(ChatIntent.Send("Zip these"))
        vm.onIntent(ChatIntent.ChooseShared(SharedChoice.UseCopies))
        // Copying a big video takes a while: more files arrive, and another chat is tapped.
        vm.onIntent(ChatIntent.ShareIn(listOf("content://w/2")))
        vm.onIntent(ChatIntent.OpenChat("two"))
        scope.advanceUntilIdle()
        assertEquals(listOf(listOf("From other apps/a.jpg")), session.sentShared)
        assertEquals(listOf<String?>(null), session.sentTo)
        assertEquals(listOf("b.jpg"), vm.state.value.shared.map { it.name })
        assertFalse(vm.state.value.working)
    }

    @Test fun `a failed copy says so and keeps the files`() {
        incoming.known["content://w/1"] = IncomingFile("content://w/1", "a.jpg", 10, null, null)
        incoming.failCopies = true
        val vm = vm()
        vm.send(ChatIntent.ShareIn(listOf("content://w/1")))
        vm.send(ChatIntent.Send("Zip these"))
        vm.send(ChatIntent.ChooseShared(SharedChoice.UseCopies))
        assertTrue(vm.state.value.sharedFailed)
        assertNull(vm.state.value.sharedWorking)
        assertEquals("Zip these", vm.state.value.sharedAsk)
        assertTrue(session.sent.isEmpty())
        vm.send(ChatIntent.ClearShared)
        assertTrue(vm.state.value.shared.isEmpty())
        assertNull(vm.state.value.sharedAsk)
    }
}

internal object PlainChatText : ChatText {
    override fun working(task: ApplyTask, count: Int) = "$task $count"

    override fun progress(p: ApplyProgress) = p.toString()

    override fun undoing() = "undoing"
}
