package dev.fileagent.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.fileagent.agent.Plan
import dev.fileagent.agent.PlannedAction
import dev.fileagent.app.ThemeMode
import dev.fileagent.app.bin.BinGroup
import dev.fileagent.app.bin.BinIntent
import dev.fileagent.app.bin.BinItem
import dev.fileagent.app.bin.BinSource
import dev.fileagent.app.bin.BinState
import dev.fileagent.app.chat.ChatIntent
import dev.fileagent.app.chat.ChatState
import dev.fileagent.app.chat.CopySet
import dev.fileagent.app.chat.FreeSpaceFind
import dev.fileagent.fs.FileEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Looking at files before they are deleted: the eye opens, the rest of the row ticks. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi", application = android.app.Application::class)
class DeleteCheckTest {
    @get:Rule
    val compose = createComposeRule()

    @get:Rule
    val disk = TemporaryFolder()

    private val viewed = mutableListOf<String>()
    private val planViewed = mutableListOf<String>()
    private val folders = mutableListOf<String>()
    private val intents = mutableListOf<ChatIntent>()
    private val chat = ChatUi({ intents += it }, { emptyList() }, { path -> disk.root.resolve(path).takeIf { it.exists() } })

    private val plan = Plan(
        "Clean up",
        "",
        listOf(
            PlannedAction.Move("Download/a.txt", "Download/Docs/a.txt", ""),
            PlannedAction.Delete("Download/b.jpg", ""),
            PlannedAction.Delete("Download/Old stuff", ""),
        ),
    )

    private fun show(content: @Composable () -> Unit) = compose.setContent {
        SuiTheme(ThemeMode.Light) {
            CompositionLocalProvider(
                LocalFileViewer provides { viewed += it },
                LocalPlanFileViewer provides { planViewed += it },
                LocalFolderOpener provides { folders += it },
                content = content,
            )
        }
    }

    @Test
    fun theEyeOpensAFileAndTheRowStillTicks() {
        show { PlanCard(chat, plan, setOf(0, 1, 2), true, null, false, {}) }
        compose.onNodeWithContentDescription("Look at b.jpg").performClick()
        assertEquals(listOf("Download/b.jpg"), planViewed)
        assertEquals(emptyList<ChatIntent>(), intents)
        compose.onNodeWithText("b.jpg").performClick()
        assertEquals(listOf<ChatIntent>(ChatIntent.Toggle(1)), intents)
    }

    @Test
    fun aFolderOpensInFilesAndMovesHaveNoEye() {
        disk.newFolder("Download", "Old stuff")
        show { PlanCard(chat, plan, setOf(0, 1, 2), true, null, false, {}) }
        compose.onNodeWithContentDescription("Look at Old stuff").performClick()
        assertEquals(listOf("Download/Old stuff"), folders)
        assertEquals(emptyList<String>(), planViewed)
        compose.onAllNodesWithContentDescription("Look at a.txt").fetchSemanticsNodes().let { assertEquals(0, it.size) }
    }

    @Test
    fun freeUpSpaceOpensTheCopyAndTheOneThatStays() {
        fun file(name: String) = FileEntry("Download/$name", name, false, 4_000_000, 0)
        val space = FreeSpaceFind(
            "Download",
            scanned = 2,
            copies = listOf(CopySet(file("a.jpg"), listOf(file("a (1).jpg")))),
            bigOld = emptyList(),
            installers = emptyList(),
        ).toPlan()
        show { FreeSpaceCard(chat, space, setOf(0), enabled = true, applying = null) }
        compose.onNodeWithContentDescription("Look at a.jpg").performClick()
        compose.onNodeWithContentDescription("Look at a (1).jpg").performClick()
        assertEquals(listOf("Download/a.jpg", "Download/a (1).jpg"), planViewed)
        assertEquals(emptyList<ChatIntent>(), intents)
    }

    @Test
    fun theBinOpensAFileWithoutPlanAndWithoutTicking() {
        val item = BinItem("Download", "FileAgent Bin/1/a.jpg", "a.jpg", 10, 1)
        val sent = mutableListOf<BinIntent>()
        show { BinScreen(BinUi(BinState(listOf(BinGroup(1, BinSource.Chat, 7, listOf(item))))) { sent += it }, { null }) {} }
        compose.onNodeWithContentDescription("Look at a.jpg").performClick()
        assertEquals(listOf(item.placePath), viewed)
        assertEquals(emptyList<BinIntent>(), sent)
    }

    @Test
    fun keepItUnticksTheFileInItsPlan() {
        val s = ChatState(plan = plan, selected = setOf(0, 1))
        val pick = binPick(s, "Download/b.jpg") { intents += it }!!
        assertEquals(true, pick.ticked)
        pick.onToggle()
        assertEquals(listOf<ChatIntent>(ChatIntent.Toggle(1)), intents)
        assertEquals(false, binPick(s, "Download/Old stuff") {}!!.ticked)
        // Files the plan doesn't delete, like the copy that stays, get no bar.
        assertNull(binPick(s, "Download/a.txt") {})
        assertNull(binPick(ChatState(), "Download/b.jpg") {})
        assertEquals(false, binPick(s.copy(busy = true), "Download/b.jpg") {}!!.enabled)
    }
}
