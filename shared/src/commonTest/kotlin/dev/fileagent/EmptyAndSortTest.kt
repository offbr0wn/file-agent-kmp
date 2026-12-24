package dev.fileagent

import dev.fileagent.agent.FileAgent
import dev.fileagent.agent.NoReplyException
import dev.fileagent.agent.PlannedAction
import dev.fileagent.llm.AssistantTurn
import dev.fileagent.llm.LlmClient
import dev.fileagent.llm.ToolCall
import dev.fileagent.llm.ToolSpec
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** One scripted turn: some text and some tool calls. */
private class Turn(val text: String = "", val calls: List<Pair<String, Map<String, String>>> = emptyList())

private class TurnLlm(private val turns: List<Turn>) : LlmClient {
    var i = 0
    val results = mutableListOf<String>()
    val sent = mutableListOf<String>()
    override suspend fun complete(system: String, messages: List<JsonObject>, tools: List<ToolSpec>): AssistantTurn {
        (messages.last()["content"] as? JsonArray)?.forEach { b ->
            val o = b as? JsonObject ?: return@forEach
            (o["content"] as? JsonPrimitive)?.content?.let { results += it }
            (o["text"] as? JsonPrimitive)?.content?.let { sent += it }
        }
        val t = turns.getOrElse(i++) { Turn() }
        val calls = t.calls.mapIndexed { n, (name, args) ->
            ToolCall("t$i-$n", name, JsonObject(args.mapValues { JsonPrimitive(it.value) }))
        }
        val raw = if (t.text.isBlank()) {
            JsonArray(emptyList())
        } else {
            JsonArray(
                listOf(
                    buildJsonObject {
                        put("type", "text")
                        put("text", t.text)
                    },
                ),
            )
        }
        return AssistantTurn(t.text, calls, raw, if (calls.isEmpty()) "end_turn" else "tool_use")
    }
}

class EmptyAndSortTest {
    @Test
    fun emptyFilesAndFoldersAreAllPlanned() = runTest {
        val fs = FakeFs(
            files = listOf(
                "Download/a.pdf",
                "Download/blank.txt",
                "Download/Old/zero.log",
                "Download/Old/Deep/none.tmp",
                "Download/Keep/real.jpg",
            ),
            dirs = listOf("Download/Empty", "Download/.hidden"),
            sizes = mapOf("Download/blank.txt" to 0L, "Download/Old/zero.log" to 0L, "Download/Old/Deep/none.tmp" to 0L),
        )
        val llm =
            TurnLlm(
                listOf(
                    Turn(calls = listOf("propose_delete_empty" to mapOf("folder" to "Download"))),
                    Turn(calls = listOf("finish" to mapOf("summary" to "Empty files removed"))),
                ),
            )
        val plan = FileAgent(llm, fs).plan("remove empty files")
        val deleted = plan.actions.filterIsInstance<PlannedAction.Delete>().map { it.path }.toSet()
        // A folder holding only empty things goes as one; files with data and hidden folders stay.
        assertEquals(setOf("Download/blank.txt", "Download/Old", "Download/Empty"), deleted)
    }

    @Test
    fun noEmptyFilesSaysSo() = runTest {
        val fs = FakeFs(listOf("Download/a.pdf"))
        val llm =
            TurnLlm(
                listOf(Turn(calls = listOf("propose_delete_empty" to mapOf("folder" to "Download"))), Turn("No empty files in Download.")),
            )
        val plan = FileAgent(llm, fs).plan("remove empty files")
        assertTrue(plan.actions.isEmpty())
        assertTrue(llm.results.any { "No empty files" in it })
    }

    @Test
    fun sortByKindPutsEveryLooseFileInAFolder() = runTest {
        val fs =
            FakeFs(
                listOf(
                    "Download/a.pdf",
                    "Download/b.JPG",
                    "Download/c.mp4",
                    "Download/d.xyz",
                    "Download/Images/b.JPG",
                    "Download/.nomedia",
                ),
            )
        val llm =
            TurnLlm(
                listOf(
                    Turn(calls = listOf("propose_sort_by_type" to mapOf("folder" to "Download"))),
                    Turn(calls = listOf("finish" to mapOf("summary" to "Sorted by type"))),
                ),
            )
        val plan = FileAgent(llm, fs).plan("put each file type in its own folder")
        val moves = plan.actions.filterIsInstance<PlannedAction.Move>().associate { it.from to it.to }
        assertEquals("Download/Documents/a.pdf", moves["Download/a.pdf"])
        // A file already there with the same name gets a free name instead of being skipped.
        assertEquals("Download/Images/b (2).JPG", moves["Download/b.JPG"])
        assertEquals("Download/Videos/c.mp4", moves["Download/c.mp4"])
        assertEquals("Download/Other/d.xyz", moves["Download/d.xyz"])
        assertEquals(4, moves.size)
    }

    @Test
    fun sortByExtensionMakesOneFolderPerType() = runTest {
        val fs = FakeFs(listOf("Download/a.pdf", "Download/b.pdf", "Download/c.png"))
        val llm =
            TurnLlm(
                listOf(
                    Turn(calls = listOf("propose_sort_by_type" to mapOf("folder" to "Download", "by" to "extension"))),
                    Turn(calls = listOf("finish" to mapOf("summary" to "Sorted"))),
                ),
            )
        val plan = FileAgent(llm, fs).plan("one folder per file type")
        val moves = plan.actions.filterIsInstance<PlannedAction.Move>().associate { it.from to it.to }
        assertEquals("Download/PDF/a.pdf", moves["Download/a.pdf"])
        assertEquals("Download/PNG/c.png", moves["Download/c.png"])
    }

    @Test
    fun anEmptyFolderTheSortFillsIsNotDeleted() = runTest {
        // "Sort my files and remove empty ones": Images is empty now, but the sort moves the
        // pictures into it. Deleting it after the moves would send those pictures to the bin.
        val fs = FakeFs(
            files = listOf("Download/a.jpg", "Download/b.pdf", "Download/zero.txt"),
            dirs = listOf("Download/Images", "Download/Empty"),
            sizes = mapOf("Download/zero.txt" to 0L),
        )
        val llm =
            TurnLlm(
                listOf(
                    Turn(calls = listOf("propose_sort_by_type" to mapOf("folder" to "Download"))),
                    Turn(calls = listOf("propose_delete_empty" to mapOf("folder" to "Download"))),
                    Turn(calls = listOf("finish" to mapOf("summary" to "Sorted and cleaned"))),
                ),
            )
        val plan = FileAgent(llm, fs).plan("sort my files and remove empty ones")
        val deleted = plan.actions.filterIsInstance<PlannedAction.Delete>().map { it.path }.toSet()
        assertEquals(setOf("Download/Empty", "Download/zero.txt"), deleted)
        assertTrue(plan.actions.any { it is PlannedAction.Move && it.to == "Download/Images/a.jpg" })
    }

    @Test
    fun anEmptyFileTheSortWasGoingToMoveIsRemovedInstead() = runTest {
        // Sorted first, then cleaned: the empty file was already in the plan as a move, so it stayed.
        val fs = FakeFs(files = listOf("Download/a.pdf", "Download/blank.xyz"), sizes = mapOf("Download/blank.xyz" to 0L))
        val llm =
            TurnLlm(
                listOf(
                    Turn(calls = listOf("propose_sort_by_type" to mapOf("folder" to "Download"))),
                    Turn(calls = listOf("propose_delete_empty" to mapOf("folder" to "Download"))),
                    Turn(calls = listOf("finish" to mapOf("summary" to "Sorted and cleaned"))),
                ),
            )
        val plan = FileAgent(llm, fs).plan("sort my files and remove empty ones")
        assertEquals(listOf("Download/blank.xyz"), plan.actions.filterIsInstance<PlannedAction.Delete>().map { it.path })
        assertEquals(listOf("Download/a.pdf"), plan.actions.filterIsInstance<PlannedAction.Move>().map { it.from })
        // Nothing goes into Other any more, so it isn't made.
        assertEquals(listOf("Download/Documents"), plan.actions.filterIsInstance<PlannedAction.Mkdir>().map { it.path })
    }

    @Test
    fun aFolderTheUserAskedForStaysWhenAnEmptyFileLeavesIt() = runTest {
        val fs = FakeFs(files = listOf("Download/a.pdf", "Download/blank.txt"), sizes = mapOf("Download/blank.txt" to 0L))
        val llm =
            TurnLlm(
                listOf(
                    Turn(calls = listOf("propose_mkdir" to mapOf("path" to "Download/Work", "reason" to "asked"))),
                    Turn(calls = listOf("propose_move" to mapOf("from" to "Download/blank.txt", "to" to "Download/Work/blank.txt"))),
                    Turn(calls = listOf("propose_delete_empty" to mapOf("folder" to "Download"))),
                    Turn(calls = listOf("finish" to mapOf("summary" to "Done"))),
                ),
            )
        val plan = FileAgent(llm, fs).plan("make a Work folder")
        assertEquals(
            listOf(PlannedAction.Mkdir("Download/Work", "asked"), PlannedAction.Delete("Download/blank.txt", "Empty file (0 bytes)")),
            plan.actions,
        )
    }

    @Test
    fun aFolderAndAFileInItGoToTheBinTogether() = runTest {
        // Binned one after the other, the file made the folder's place in the bin and the folder then failed.
        val fs = FakeFs(listOf("Download/Old/a.txt", "Download/Old/b.txt"))
        val llm =
            TurnLlm(
                listOf(
                    Turn(calls = listOf("propose_delete" to mapOf("path" to "Download/Old/a.txt"))),
                    Turn(calls = listOf("propose_delete" to mapOf("path" to "Download/Old"))),
                    Turn(calls = listOf("propose_delete" to mapOf("path" to "Download/Old/b.txt"))),
                    Turn(calls = listOf("finish" to mapOf("summary" to "Deleted Old"))),
                ),
            )
        val plan = FileAgent(llm, fs).plan("delete Old")
        assertEquals(listOf("Download/Old"), plan.actions.map { (it as PlannedAction.Delete).path })
    }

    @Test
    fun anEmptyFolderAboveAMoveTargetIsNotDeleted() = runTest {
        val fs = FakeFs(files = listOf("Download/a.pdf"), dirs = listOf("Download/Backup", "Download/Empty"))
        val llm =
            TurnLlm(
                listOf(
                    Turn(calls = listOf("propose_move" to mapOf("from" to "Download/a.pdf", "to" to "Download/Backup/2026/a.pdf"))),
                    Turn(calls = listOf("propose_delete_empty" to mapOf("folder" to "Download"))),
                    Turn(calls = listOf("finish" to mapOf("summary" to "Moved and cleaned"))),
                ),
            )
        val plan = FileAgent(llm, fs).plan("put a.pdf in Backup/2026 and remove empty folders")
        assertTrue(plan.actions.any { it is PlannedAction.Move }, plan.actions.toString())
        assertEquals(setOf("Download/Empty"), plan.actions.filterIsInstance<PlannedAction.Delete>().map { it.path }.toSet())
    }

    @Test
    fun deleteTakesManyPaths() = runTest {
        val fs = FakeFs(listOf("Download/a.tmp", "Download/b.tmp"))
        val llm = JsonCallLlm()
        val plan = FileAgent(llm, fs).plan("delete the tmp files")
        assertEquals(2, plan.actions.filterIsInstance<PlannedAction.Delete>().size)
    }

    @Test
    fun anEmptyCloudReplyIsAskedAgain() = runTest {
        val fs = FakeFs(listOf("Download/a.pdf"))
        val llm = TurnLlm(listOf(Turn(calls = listOf("list_dir" to mapOf("path" to "Download"))), Turn(), Turn("Download has **1 PDF**.")))
        val plan = FileAgent(llm, fs).plan("what's in downloads")
        assertEquals("Download has **1 PDF**.", plan.summary)
        assertTrue(llm.sent.any { it.startsWith(FileAgent.ANSWER_NOW) && "what's in downloads" in it })
    }

    @Test
    fun twoEmptyCloudRepliesAreAnError() = runTest {
        val fs = FakeFs(listOf("Download/a.pdf"))
        val llm = TurnLlm(listOf(Turn(calls = listOf("list_dir" to mapOf("path" to "Download")))))
        assertFailsWith<NoReplyException> { FileAgent(llm, fs).plan("what's in downloads") }
    }
}

/** Calls propose_delete once with a list of paths, then finish. */
private class JsonCallLlm : LlmClient {
    var i = 0
    override suspend fun complete(system: String, messages: List<JsonObject>, tools: List<ToolSpec>): AssistantTurn {
        val calls = when (i++) {
            0 -> listOf(
                ToolCall(
                    "d",
                    "propose_delete",
                    JsonObject(mapOf("paths" to JsonArray(listOf(JsonPrimitive("Download/a.tmp"), JsonPrimitive("Download/b.tmp"))))),
                ),
            )
            1 -> listOf(ToolCall("f", "finish", JsonObject(mapOf("summary" to JsonPrimitive("Deleted tmp files")))))
            else -> emptyList()
        }
        return AssistantTurn("", calls, JsonArray(emptyList()), "tool_use")
    }
}
