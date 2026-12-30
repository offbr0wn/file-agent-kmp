package dev.fileagent.desktop.chat

import androidx.lifecycle.viewModelScope
import dev.fileagent.agent.FileAgent
import dev.fileagent.agent.Plan
import dev.fileagent.agent.PlannedAction
import dev.fileagent.app.Provider
import dev.fileagent.app.account.AccountApi
import dev.fileagent.app.account.AccountRepository
import dev.fileagent.app.account.HostedState
import dev.fileagent.app.ai.AiRepository
import dev.fileagent.app.chat.AgentRunner
import dev.fileagent.app.chat.ChatKind
import dev.fileagent.app.chat.ChatStatus
import dev.fileagent.app.chat.ChatStore
import dev.fileagent.app.data.UndoHistory
import dev.fileagent.desktop.ai.SavedAiSettings
import dev.fileagent.desktop.data.JsonFile
import dev.fileagent.desktop.data.KeyLock
import dev.fileagent.desktop.data.Place
import dev.fileagent.desktop.data.PlaceKind
import dev.fileagent.desktop.data.PlacesRepository
import dev.fileagent.desktop.data.ValuesFile
import dev.fileagent.llm.AssistantTurn
import dev.fileagent.llm.LlmClient
import dev.fileagent.llm.ToolCall
import dev.fileagent.llm.ToolSpec
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.awt.image.BufferedImage
import java.io.File
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import javax.imageio.ImageIO

/** The whole chat on real files, with an AI that says what the test tells it to. */
@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModelTest {
    @get:Rule val tmp = TemporaryFolder()
    private val downloads by lazy { tmp.newFolder("Downloads") }

    /** Each entry is one answer: the tools it uses, ending with "finish". */
    private class ScriptedAi : LlmClient {
        val script = ArrayDeque<List<Pair<String, Map<String, String>>>>()
        val heard = CopyOnWriteArrayList<String>()
        var gate: CompletableDeferred<Unit>? = null
        private var calls = 0

        override suspend fun complete(system: String, messages: List<JsonObject>, tools: List<ToolSpec>): AssistantTurn {
            heard += messages.toString()
            gate?.await()
            val uses = script.removeFirstOrNull() ?: error("AI error 500: nothing to say")
            val made = uses.map { (name, args) -> ToolCall("t${calls++}", name, JsonObject(args.mapValues { JsonPrimitive(it.value) })) }
            val blocks = made.map { call ->
                buildJsonObject {
                    put("type", "tool_use")
                    put("id", call.id)
                    put("name", call.name)
                    put("input", call.input)
                }
            }
            return AssistantTurn("", made, JsonArray(blocks), "tool_use")
        }
    }

    private class FakeAccount : AccountApi {
        var server = HostedState(signedUp = true, monthlyLeft = 5)
        override val token = "t"
        override fun setToken(token: String) = Unit
        override suspend fun checkKey(key: String) = Unit
        override suspend fun ensure() = Unit
        override suspend fun load() = server
        override suspend fun signInWithGoogle(idToken: String, email: String) = Unit
        override suspend fun emailStart(email: String) = Unit
        override suspend fun emailVerify(email: String, code: String) = Unit
        override suspend fun signOut() = Unit
        override suspend fun deleteEverything() = Unit
        override suspend fun report(reply: String) = true
        override suspend fun stripePortal() = ""
    }

    /** The window's one thread, as in the app: the files and the AI answer from others. */
    private val window = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private val models = mutableListOf<ChatViewModel>()
    private val brain = ScriptedAi()
    private val server = FakeAccount()
    private val account = AccountRepository(server)
    private var diskFull = false
    private val history = UndoHistory({ emptyList() }, { if (diskFull) throw IOException("No space left on device") })

    @Before
    fun setUp() {
        Dispatchers.setMain(window)
        listOf("contract.pdf", "a.jpg", "b.jpg").forEach { File(downloads, it).writeText(it) }
        File(downloads, "Invoices").mkdir()
    }

    @After
    fun tearDown() {
        // Everything still under way ends first: it reports back to the window's thread.
        runBlocking { models.forEach { it.viewModelScope.coroutineContext.job.cancelAndJoin() } }
        Dispatchers.resetMain()
        window.close()
    }

    private fun model(): ChatViewModel {
        val places = PlacesRepository(JsonFile(File(tmp.root, "places.json"), ListSerializer(Place.serializer()), emptyList()))
        places.save(
            listOf(
                Place("Downloads", downloads.path, PlaceKind.Downloads),
                Place("Desktop", tmp.newFolder("Desktop").path, PlaceKind.Desktop),
            ),
        )
        val saved = ValuesFile(File(tmp.root, "settings.json"))
        val memory = ChatMemory(saved)
        val runner = AgentRunner(
            newAgent = { FileAgent(brain, places.fileSystem(it)) },
            store = ChatStore(File(tmp.root, "chats")),
            defaultPlaces = { memory.chatPlaces(places.places.value.map { it.name }) },
            onPlacesChosen = memory::choosePlaces,
        )
        val key = KeyLock.newKey()
        val ai = AiRepository(SavedAiSettings(HttpClient(OkHttp), saved, KeyLock { key }) { false })
        val files = DiskChatFiles(places, File(tmp.root, "pictures"))
        val vm = runBlocking(window) {
            ChatViewModel(runner, files, places.places, history, ai, account, Dispatchers.IO).also {
                models += it
                it.onIntent(ChatIntent.FolderShown("Downloads"))
            }
        }
        vm.waitFor { it.chatPlaces.isNotEmpty() && it.places.isNotEmpty() }
        return vm
    }

    private fun ChatViewModel.tell(intent: ChatIntent) = runBlocking(window) { onIntent(intent) }

    private fun ChatViewModel.waitFor(what: (ChatState) -> Boolean): ChatState = runBlocking {
        try {
            withTimeout(10_000) { state.first(what) }
        } catch (late: TimeoutCancellationException) {
            throw AssertionError("Still waiting with ${state.value}", late)
        }
    }

    private val finish = "finish" to mapOf("summary" to "I'd put it with the invoices.")
    private val moveIt =
        "propose_move" to mapOf("from" to "Downloads/contract.pdf", "to" to "Downloads/Invoices/contract.pdf", "reason" to "x")

    @Test
    fun asksPlansMovesAndUndoes() {
        brain.script += listOf(moveIt)
        brain.script += listOf(finish)
        val vm = model()
        assertTrue(vm.state.value.isNew)
        vm.tell(ChatIntent.Send("put my contract with the invoices"))
        val planned = vm.waitFor { !it.busy && it.plan != null }
        assertEquals("contract.pdf", planned.plan!!.rows.single().name)
        assertEquals("contract.pdf".length.toLong(), planned.plan.rows.single().sizeBytes)
        assertEquals(setOf("Downloads/contract.pdf"), planned.about)
        assertTrue("nothing moves before the yes", File(downloads, "contract.pdf").isFile)
        assertTrue("Downloads open beside the chat" in brain.heard.first())

        vm.tell(ChatIntent.Apply)
        val moved = vm.waitFor { it.plan == null && !it.changingFiles && it.items.last().kind == ChatKind.Note && it.newestChange != null }
        assertTrue(File(downloads, "Invoices/contract.pdf").isFile)
        assertEquals("Moved 1 file", moved.items.last().text)
        assertEquals(moved.newestChange, moved.items.last().undoAt)
        assertEquals(ChatStatus.Applied, moved.items.last { it.kind == ChatKind.Plan }.status)
        assertEquals(ChatEffect.FilesChanged, runBlocking { vm.effects.first() })

        vm.tell(ChatIntent.Undo(moved.items.last().undoAt!!))
        vm.waitFor { !it.changingFiles && it.items.last().text == ChatNotes.putBack(1, 0) && it.newestChange == null }
        assertTrue(File(downloads, "contract.pdf").isFile)
    }

    /** A copy can fill the disk. The files did change, so the chat must not say that nothing did. */
    @Test
    fun aFullDiskStillLeavesTheChangeToUndo() {
        brain.script += listOf(moveIt)
        brain.script += listOf(finish)
        val vm = model()
        vm.tell(ChatIntent.Send("put my contract with the invoices"))
        vm.waitFor { !it.busy && it.plan != null }
        diskFull = true
        vm.tell(ChatIntent.Apply)
        val moved = vm.waitFor { !it.changingFiles && it.items.last().kind == ChatKind.Note }
        assertEquals("Moved 1 file", moved.items.last().text)

        vm.tell(ChatIntent.Undo(moved.items.last().undoAt!!))
        vm.waitFor { !it.changingFiles && it.items.last().text == ChatNotes.putBack(1, 0) }
        assertTrue(File(downloads, "contract.pdf").isFile)
    }

    @Test
    fun untickedFilesStay() {
        fun move(name: String) = "propose_move" to mapOf("from" to "Downloads/$name", "to" to "Downloads/Photos/$name", "reason" to "x")
        brain.script += listOf(move("a.jpg"), move("b.jpg"))
        brain.script += listOf(finish)
        val vm = model()
        vm.tell(ChatIntent.Send("photos in a folder"))
        val plan = vm.waitFor { !it.busy && it.plan != null }.plan!!
        vm.tell(ChatIntent.Tick(plan.rows.first().index))
        assertEquals(1, vm.state.value.plan!!.picked.size)
        vm.tell(ChatIntent.Apply)
        vm.waitFor { it.plan == null && !it.changingFiles }
        assertTrue(File(downloads, "a.jpg").isFile)
        assertTrue(File(downloads, "Photos/b.jpg").isFile)
    }

    @Test
    fun aVeryLongPlanCanBeUntickedAndEmptiedOfBinItems() {
        repeat(1_900) { File(downloads, "copy $it.jpg").writeText("") }
        brain.script += listOf("propose_delete_empty" to mapOf("folder" to "Downloads"), moveIt)
        brain.script += listOf(finish)
        val vm = model()
        vm.tell(ChatIntent.Send("tidy"))
        val plan = vm.waitFor { !it.busy && it.plan != null }.plan!!
        assertTrue(plan.isLong)
        val bin = plan.rows.filter { it.kind == PlanKind.Bin }
        assertTrue(bin.size >= 1_900)
        bin.take(50).forEach { vm.tell(ChatIntent.Tick(it.index)) }
        assertEquals(plan.rows.size - 50, vm.state.value.plan!!.picked.size)

        brain.script += listOf("unpropose" to mapOf("kind" to "bin"))
        brain.script += listOf(finish)
        vm.tell(ChatIntent.Send("untick the bin items"))
        val left = vm.waitFor { !it.busy && it.plan?.rows?.size == 1 }.plan!!
        assertEquals(PlanKind.Move, left.picked.single().kind)
    }

    @Test
    fun oneTickTakesTheWholeBinOutOfAPlan() {
        repeat(10) { File(downloads, "copy $it.jpg").writeText("") }
        brain.script += listOf("propose_delete_empty" to mapOf("folder" to "Downloads"), moveIt)
        brain.script += listOf(finish)
        val vm = model()
        vm.tell(ChatIntent.Send("tidy"))
        val rows = vm.waitFor { !it.busy && it.plan != null }.plan!!.rows
        val bin = "Downloads/FileAgent Bin"
        val binned = rows.filter { it.kind == PlanKind.Bin }.map { it.index }.toSet()
        assertTrue(binned.size >= 10)

        vm.tell(ChatIntent.TickFolder(bin))
        assertEquals(binned, vm.state.value.plan!!.unticked)
        vm.tell(ChatIntent.TickFolder(bin))
        assertEquals(emptySet<Int>(), vm.state.value.plan!!.unticked)
        // With one file off, the tick puts that file back.
        vm.tell(ChatIntent.Tick(binned.first()))
        vm.tell(ChatIntent.TickFolder(bin))
        assertEquals(emptySet<Int>(), vm.state.value.plan!!.unticked)

        vm.tell(ChatIntent.TickFolder(bin))
        vm.tell(ChatIntent.Apply)
        vm.waitFor { it.plan == null && it.applying == null }
        assertEquals(10, downloads.listFiles()!!.count { it.name.startsWith("copy ") })
        assertFalse(File(downloads, "contract.pdf").exists())
    }

    @Test
    fun notNowLeavesEverything() {
        brain.script += listOf(moveIt)
        brain.script += listOf(finish)
        val vm = model()
        vm.tell(ChatIntent.Send("tidy"))
        vm.waitFor { !it.busy && it.plan != null }
        vm.tell(ChatIntent.NotNow)
        vm.waitFor { it.plan == null }
        assertTrue(File(downloads, "contract.pdf").isFile)
        assertEquals(ChatNotes.NOT_NOW, vm.state.value.items.last().text)
    }

    @Test
    fun stopsAndCarriesOn() {
        brain.gate = CompletableDeferred()
        val vm = model()
        vm.tell(ChatIntent.Send("look"))
        while (brain.heard.isEmpty()) Thread.sleep(1)
        vm.tell(ChatIntent.Stop)
        assertFalse(vm.waitFor { !it.busy }.items.any { it.kind == ChatKind.Error })
    }

    @Test
    fun aQuestionWaitsUntilThereAreMessages() {
        server.server = HostedState(signedUp = true, monthlyLeft = 0)
        runBlocking { account.fresh() }
        brain.script += listOf(finish)
        val vm = model()
        vm.tell(ChatIntent.Send("Which of these are blurry?"))
        val held = vm.waitFor { it.held != null }
        assertTrue(held.outOfMessages)
        assertFalse(held.isNew)
        assertTrue(brain.heard.isEmpty())

        server.server = HostedState(signedUp = true, monthlyLeft = 0, packLeft = 500)
        runBlocking { account.fresh() }
        val answered = vm.waitFor { !it.busy && it.items.lastOrNull()?.kind == ChatKind.Assistant }
        assertNull(answered.held)
        assertEquals("Which of these are blurry?", answered.items.first().text)
        assertFalse(answered.outOfMessages)
    }

    @Test
    fun aProblemCanBeTriedAgain() {
        val vm = model()
        vm.tell(ChatIntent.Send("look"))
        val failed = vm.waitFor { !it.busy && it.items.lastOrNull()?.kind == ChatKind.Error }
        assertFalse("there are messages left, so it is just a problem", failed.outOfMessages)
        brain.script += listOf(finish)
        vm.tell(ChatIntent.Retry)
        vm.waitFor { !it.busy && it.items.last().kind == ChatKind.Assistant }
    }

    @Test
    fun aQuickSortPlanCanBeChangedInWords() {
        brain.script += listOf(finish)
        val vm = model()
        val sorting = Plan("Quick sort Downloads", "", listOf(PlannedAction.Move("Downloads/a.jpg", "Downloads/Sorted/Images/a.jpg", "")))
        vm.tell(ChatIntent.Send("leave the photos", sorting))
        vm.waitFor { !it.busy && brain.heard.isNotEmpty() }
        assertTrue("the AI hears about the plan", "Sorted/Images" in brain.heard.first())
    }

    @Test
    fun aNewChatIsAboutTheFolderOnScreenAndOldOnesOpenAgain() {
        brain.script += listOf(finish)
        val vm = model()
        assertEquals(listOf("Downloads"), vm.state.value.chatPlaces)
        vm.tell(ChatIntent.Send("hello"))
        val first = vm.waitFor { !it.busy && it.items.size > 1 && it.chats.isNotEmpty() }
        vm.tell(ChatIntent.FolderShown("Desktop"))
        assertEquals("a chat keeps its folders", listOf("Downloads"), vm.state.value.chatPlaces)
        vm.tell(ChatIntent.NewChat)
        assertEquals(listOf("Desktop"), vm.waitFor { it.isNew && it.chatPlaces == listOf("Desktop") }.chatPlaces)
        vm.tell(ChatIntent.OpenChat(first.chatId!!))
        assertEquals("hello", vm.waitFor { it.chatId == first.chatId }.items.first().text)
        // The last folder can't be taken away: the AI would have nothing to look at.
        vm.tell(ChatIntent.TogglePlace("Downloads"))
        assertEquals(listOf("Downloads"), vm.state.value.chatPlaces)
        vm.tell(ChatIntent.TogglePlace("Desktop"))
        vm.waitFor { it.chatPlaces.size == 2 }
    }

    @Test
    fun aPictureGoesAlongAsASmallCopy() {
        val photo = File(tmp.root, "photo.png")
        ImageIO.write(BufferedImage(3000, 1500, BufferedImage.TYPE_INT_RGB), "png", photo)
        val vm = model()
        vm.tell(ChatIntent.PicturePicked(photo.path))
        val small = vm.waitFor { it.pictures.isNotEmpty() }.pictures.single()
        assertEquals(1568, ImageIO.read(File(small)).width)
        vm.tell(ChatIntent.RemovePicture(small))
        assertTrue(vm.state.value.pictures.isEmpty())

        val text = File(tmp.root, "fake.png").apply { writeText("no picture") }
        vm.tell(ChatIntent.PicturePicked(text.path))
        vm.waitFor { it.pictureProblem }
    }

    @Test
    fun showsWhoAnswersAndWhatIsLeft() {
        val vm = model()
        assertEquals(Provider.Hosted, vm.state.value.provider)
        assertEquals("before there is an account, the free ones", 10, vm.waitFor { it.messagesLeft > 0 }.messagesLeft)
        runBlocking { account.fresh() }
        assertEquals(5, vm.waitFor { it.messagesLeft == 5 }.messagesLeft)
    }
}
