package dev.fileagent.desktop.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.fileagent.agent.Plan
import dev.fileagent.agent.PlannedAction
import dev.fileagent.app.Provider
import dev.fileagent.app.account.HostedState
import dev.fileagent.app.account.Product
import dev.fileagent.app.chat.ChatItem
import dev.fileagent.app.chat.ChatKind
import dev.fileagent.app.chat.ChatMeta
import dev.fileagent.app.chat.ChatStatus
import dev.fileagent.desktop.HostOs
import dev.fileagent.desktop.account.AccountState
import dev.fileagent.desktop.account.Paying
import dev.fileagent.desktop.account.SignIn
import dev.fileagent.desktop.ai.AiState
import dev.fileagent.desktop.ai.LocalModelState
import dev.fileagent.desktop.ai.LocalProblem
import dev.fileagent.desktop.chat.ChatIntent
import dev.fileagent.desktop.chat.ChatPlan
import dev.fileagent.desktop.chat.ChatState
import dev.fileagent.desktop.chat.HeldQuestion
import dev.fileagent.desktop.data.Place
import dev.fileagent.desktop.data.PlaceKind
import dev.fileagent.desktop.files.FilesState
import dev.fileagent.desktop.places.FolderAccess
import dev.fileagent.desktop.places.PlaceOption
import dev.fileagent.desktop.places.PlacesState
import dev.fileagent.desktop.sort.LastMove
import dev.fileagent.desktop.sort.MoveProgress
import dev.fileagent.desktop.sort.SortFile
import dev.fileagent.desktop.sort.SortGroup
import dev.fileagent.desktop.sort.SortPreview
import dev.fileagent.desktop.sort.SortReady
import dev.fileagent.desktop.sort.SortResult
import dev.fileagent.desktop.sort.SortState
import dev.fileagent.desktop.update.NewVersion
import dev.fileagent.desktop.update.UpdateProblem
import dev.fileagent.desktop.update.UpdateState
import dev.fileagent.desktop.update.UpdateStep
import dev.fileagent.fs.FileEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Draws every screen, with the design's own sample files, into build/screens to compare with the design. */
class ScreensTest {
    private val day = 86_400_000L
    private val now = System.currentTimeMillis()
    private val mb = 1024L * 1024

    private val files = listOf(
        "Images" to listOf("IMG_2041.heic" to 2.4, "IMG_2042.heic" to 2.6, "Screenshot 18 Dec.png" to 0.86, "logo-final.svg" to 0.014),
        "Documents" to
            listOf("Boarding pass.pdf" to 0.205, "CV 2026.docx" to 0.0625, "Invoice 0192.pdf" to 0.088, "Rental agreement.pdf" to 1.1),
        "Videos" to listOf("clip_0412.mp4" to 48.0, "Screen recording.mov" to 126.0),
        "Archives" to listOf("site-backup.zip" to 310.0),
        "Installers" to listOf("PhotoEditor.dmg" to 142.0),
    )
    private val groups = files.map { (kind, list) ->
        SortGroup(
            "Downloads/Sorted/$kind",
            true,
            list.mapIndexed { i, (n, size) ->
                SortFile("Downloads/$n", "Downloads/Sorted/$kind/$n", (size * mb).toLong(), now - i * 5 * day)
            },
        )
    }
    private val places = listOf(
        Place("Downloads", "/d", PlaceKind.Downloads),
        Place("Desktop", "/k", PlaceKind.Desktop),
        Place("Documents", "/o", PlaceKind.Documents),
        Place("Pictures", "/p", PlaceKind.Pictures),
        Place("Data (D:)", "/x", PlaceKind.Drive),
    )
    private val filesState = FilesState(
        places = places,
        looseCounts = mapOf("Downloads" to 12, "Desktop" to 31, "Documents" to 8, "Pictures" to 0),
        path = "Downloads",
        entries = listOf("Invoices", "Trip photos").map { FileEntry("Downloads/$it", it, true, 0, now - 10 * day) } +
            groups.flatMap { it.files }.map { FileEntry(it.from, it.name, false, it.sizeBytes, it.modifiedMillis) }
                .sortedByDescending { it.modifiedMillis },
        itemCounts = mapOf("Downloads/Invoices" to 14, "Downloads/Trip photos" to 212),
    )
    private val sort = SortState("Downloads", SortReady(12, 5), lastMove = LastMove(31, 1))
    private val plan = sort.copy(preview = SortPreview("Downloads", groups, setOf("Downloads/CV 2026.docx")))
    private val picking = PlacesState(
        options = places.mapIndexed { i, p ->
            if (i == 0) PlaceOption(p, FolderAccess.Allowed, true, 12) else PlaceOption(p, FolderAccess.NotAsked)
        },
        asksPerFolder = true,
        choosing = true,
    )

    private val asked = ChatItem(ChatKind.User, "Find my rental contract and put it with the invoices")
    private val rental = PlannedAction.Move("Downloads/Rental agreement.pdf", "Downloads/Invoices/Rental agreement.pdf", "")
    private val home = ChatState(
        chats = listOf(ChatMeta("a", "Holiday photos by month", now - day), ChatMeta("b", "Free up space", now - 6 * day)),
        places = places.map { it.name },
        chatPlaces = listOf("Downloads"),
        messagesLeft = 10,
    )
    private val answered = home.copy(
        chatId = "c",
        title = "Rental contract",
        messagesLeft = 9,
        items = listOf(
            asked,
            ChatItem(ChatKind.Activity, "Looked in Downloads\nSearched for rental\nPlanned: a → b", ChatStatus.Done),
            ChatItem(
                ChatKind.Assistant,
                "Found it. **Rental agreement.pdf** is your flat contract, signed in November. I’d put it in your Invoices folder.",
            ),
            ChatItem(ChatKind.Plan, "", ChatStatus.Pending),
        ),
        plan = ChatPlan.of(Plan("", "", listOf(rental))) { FileEntry(it, it.substringAfterLast('/'), false, mb, now) },
    )
    private val longPlan = ChatPlan.of(
        Plan(
            "",
            "",
            groups.flatMap { g ->
                listOf(PlannedAction.Mkdir(g.folder, "")) +
                    g.files.map { PlannedAction.Move(it.from, it.to, "") }
            },
        ),
    ) { path -> filesState.entries?.firstOrNull { it.path == path } }

    /** A clean-up with 1,780 files for the Bin next to the sorted ones. One picture is unticked. */
    private val cleanUp = ChatPlan.of(
        Plan("", "", List(1_780) { PlannedAction.Delete("Downloads/IMG_$it copy.heic", "") } + longPlan.rows.map { it.action }),
    ) { FileEntry(it, it.substringAfterLast('/'), false, mb, now) }.copy(unticked = setOf(1_783))

    private fun draw(
        name: String,
        os: HostOs = HostOs.Mac,
        dark: Boolean = false,
        sort: SortState = this.sort,
        places: PlacesState = PlacesState(),
        chat: ChatState = home,
        ai: AiState = AiState(),
        account: AccountState = AccountState(),
        press: Pair<Float, Float>? = null,
        update: UpdateState = UpdateState(),
        onChat: (ChatIntent) -> Unit = {},
    ) {
        val scene = ImageComposeScene(1280, 800, Density(1f)) {
            DeskTheme(dark) {
                AppScreen(AppUi(places, filesState, sort, chat, ai, account, update, onChat = onChat), os) {
                    Box(Modifier.fillMaxWidth().height(52.dp))
                }
            }
        }
        try {
            // Words and pictures load a moment after the first frame.
            repeat(5) {
                scene.render(it * 16_000_000L)
                Thread.sleep(30)
            }
            press?.let { (x, y) ->
                scene.sendPointerEvent(PointerEventType.Press, Offset(x, y))
                scene.sendPointerEvent(PointerEventType.Release, Offset(x, y))
                scene.render(120_000_000L)
            }
            val png = scene.render(200_000_000L).encodeToData()!!.bytes
            File("build/screens").mkdirs()
            File("build/screens/$name.png").writeBytes(png)
            assertTrue("$name is blank", png.size > 15_000)
        } finally {
            scene.close()
        }
    }

    @Test fun files() {
        draw("files-mac")
        draw("files-windows-dark", HostOs.Windows, dark = true)
    }

    @Test fun plan() {
        draw("plan-mac", sort = plan)
        draw("plan-windows-dark", HostOs.Windows, dark = true, sort = plan)
        val one = groups.first { it.files.size == 1 }
        draw("plan-one-file-mac", sort = sort.copy(preview = SortPreview("Downloads", listOf(one), emptySet())))
    }

    @Test fun moved() = draw("moved-mac", sort = sort.copy(result = SortResult("Downloads", 11, 5, 1, 1)))

    @Test fun pickFolders() {
        draw("folders-mac", places = picking)
        draw("folders-windows", HostOs.Windows, places = picking.copy(asksPerFolder = false))
    }

    @Test fun chatWorking() {
        val steps = ChatItem(ChatKind.Activity, "Looked in Downloads\nWatched Downloads/Rental agreement.pdf", ChatStatus.Running)
        draw("chat-working-mac", chat = home.copy(chatId = "c", title = "Rental contract", items = listOf(asked, steps), busy = true))
    }

    @Test fun chatAnswer() {
        draw("chat-answer-mac", chat = answered)
        draw("chat-answer-windows-dark", HostOs.Windows, dark = true, chat = answered)
        draw("chat-long-plan-mac", chat = answered.copy(plan = longPlan))
        draw("chat-groups-mac", chat = answered.copy(plan = cleanUp))
        val noBin = answered.copy(plan = cleanUp.tickFolder("Downloads/FileAgent Bin"))
        draw("chat-groups-no-bin-mac", chat = noBin)
        draw("chat-groups-no-bin-windows-dark", HostOs.Windows, dark = true, chat = noBin)
    }

    @Test fun aClickOnAGroupTicksAllOfIt() {
        val seen = mutableListOf<ChatIntent>()
        val chat = answered.copy(plan = cleanUp)
        draw("chat-groups-press-preview-mac", chat = chat, press = 252f to 116f) { seen += it }
        draw("chat-groups-press-card-mac", chat = chat, press = 952f to 343f) { seen += it }
        assertEquals(List(2) { ChatIntent.TickFolder("Downloads/FileAgent Bin") }, seen.filterIsInstance<ChatIntent.TickFolder>())
    }

    @Test fun chatReplies() {
        val reply = "Here is what is in it:\n- **Photos**, mostly\n- Old installers\n" +
            "::stat 633 MB | in 12 files\n::bar Images 4 | Documents 4 | Videos 2\n" +
            "::sizes site-backup.zip 310 MB | PhotoEditor.dmg 142 MB\n" +
            "::tags Nothing moved\n::file Downloads/CV 2026.docx | 64 KB\nShall I tidy it?\n::choices Sort them by month | Leave them"
        val items = listOf(
            ChatItem(ChatKind.User, "What takes up space?"),
            ChatItem(ChatKind.Note, "Moved 3 files", undoAt = 5),
            ChatItem(ChatKind.Assistant, reply),
        )
        draw("chat-replies-mac", chat = home.copy(chatId = "c", title = "Space", items = items, newestChange = 5))
        val error = items.take(1) + ChatItem(ChatKind.Error, "AI error 401: bad key")
        draw("chat-error-mac", chat = home.copy(chatId = "c", title = "Space", items = error, provider = Provider.Claude))
    }

    @Test fun outOfMessages() = draw(
        "chat-out-mac",
        chat = home.copy(held = HeldQuestion("Which of these photos are blurry?", emptyList()), messagesLeft = 0),
        ai = AiState(localFits = true),
    )

    @Test fun aiMenu() = draw("ai-menu-mac", ai = AiState(localFits = true), press = 1160f to 759f)

    @Test fun settings() {
        val account = AccountState(HostedState(signedUp = true, monthlyLeft = 7))
        val open = AiState(settingsOpen = true)
        val left = home.copy(messagesLeft = 7)
        draw("settings-mac", chat = left, ai = open, account = account)
        draw("settings-windows-dark", HostOs.Windows, dark = true, chat = left, ai = open, account = account)
        val fits = open.copy(localFits = true)
        draw("settings-computer-mac", chat = left, ai = fits, account = account)
        val coming = LocalModelState(downloading = true, done = 1_100_000_000)
        draw("settings-computer-download-mac", chat = left, ai = fits.copy(local = coming), account = account)
        val stopped = fits.copy(local = LocalModelState(done = 1_100_000_000, problem = LocalProblem.NoRoom))
        draw("settings-computer-problem-windows-dark", HostOs.Windows, dark = true, chat = left, ai = stopped, account = account)
        val here = fits.copy(local = LocalModelState(ready = true), provider = Provider.Local)
        draw("settings-computer-ready-mac", chat = left.copy(provider = Provider.Local), ai = here, account = account)
        draw("settings-key-mac", chat = left, ai = open.copy(provider = Provider.Claude, keyOpen = true), account = account)
        val pay = account.copy(paying = Paying(Product.Plus, "https://example.com"))
        draw("paying-mac", chat = left, ai = open, account = pay)
        val signIn = account.copy(signIn = SignIn("sam@example.com", "sam@example.com", "407"))
        draw("sign-in-windows-dark", HostOs.Windows, dark = true, chat = left, ai = open, account = signIn)
    }

    @Test fun update() {
        val news = listOf(
            "Moves to and from a NAS keep everything if they break off",
            "The chat stays open until its plan is done",
            "File names stand out more in Free up space",
        )
        val new = UpdateState(supported = true, build = 52, found = NewVersion(57, news, "", 107 * 1_000_000L, ""), checkedAt = now)
        val ready = new.copy(step = UpdateStep.Ready)
        draw("update-new-mac", update = new)
        draw("update-downloading-mac", update = new.copy(step = UpdateStep.Downloading(45_000_000, 107_000_000)))
        draw("update-ready-dark-mac", dark = true, update = ready)
        val moving = plan.copy(moving = MoveProgress(3, 11))
        draw("update-waiting-mac", sort = moving, update = ready.copy(restarting = true))
        draw("update-failed-mac", update = new.copy(step = UpdateStep.Failed(UpdateProblem.BrokeOff)))
        val done = UpdateState(supported = true, build = 57, news = news, checkedAt = now, justUpdated = true)
        draw("update-done-mac", update = done)
        val open = AiState(settingsOpen = true)
        draw("settings-app-mac", ai = open, update = done.copy(justUpdated = false, pageOpen = true))
        draw("settings-app-new-mac", ai = open, update = new.copy(pageOpen = true, hidden = true))
        draw("settings-app-new-dark-mac", dark = true, ai = open, update = new.copy(pageOpen = true, hidden = true, byItself = false))
    }
}
