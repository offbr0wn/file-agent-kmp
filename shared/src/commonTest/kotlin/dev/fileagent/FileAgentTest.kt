package dev.fileagent

import dev.fileagent.agent.AgentEvent
import dev.fileagent.agent.FileAgent
import dev.fileagent.agent.PlanExecutor
import dev.fileagent.agent.PlannedAction
import dev.fileagent.fs.FileEntry
import dev.fileagent.fs.FileSystemGateway
import dev.fileagent.fs.parentOf
import dev.fileagent.llm.AssistantTurn
import dev.fileagent.llm.LlmClient
import dev.fileagent.llm.ToolCall
import dev.fileagent.llm.ToolSpec
import dev.fileagent.rules.RuleSorter
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** In-memory file system: set of dirs + map of files. */
class FakeFs(files: List<String>, dirs: List<String> = emptyList(), private val sizes: Map<String, Long> = emptyMap()) : FileSystemGateway {
    val fileSet = files.toMutableSet()
    val dirSet = (dirs + files.map(::parentOf)).filter { it.isNotBlank() }.toMutableSet()
    override val root = "/"
    override fun list(path: String): List<FileEntry> {
        val prefix = if (path.isBlank()) "" else "$path/"
        val children = (fileSet + dirSet).filter {
            it.startsWith(prefix) && !it.removePrefix(prefix).contains('/') && it != path
        }
        return children.map { FileEntry(it, it.substringAfterLast('/'), it in dirSet, sizes[it] ?: 10, 0) }
    }
    override fun info(path: String) = list(parentOf(path)).firstOrNull { it.path == path }
    override fun exists(path: String) = path in fileSet || path in dirSet
    override fun mkdirs(path: String) {
        dirSet += path
    }
    override fun move(from: String, to: String) {
        check(!exists(to))
        check(fileSet.remove(from))
        fileSet += to
        dirSet += parentOf(to)
    }
    override fun removeEmptyFolder(path: String): Boolean {
        if (path !in dirSet || (fileSet + dirSet).any { it.startsWith("$path/") }) return false
        return dirSet.remove(path)
    }
}

/** Replays a fixed script of tool calls. */
class ScriptedLlm(private val turns: List<List<Pair<String, Map<String, String>>>>) : LlmClient {
    private var i = 0
    override suspend fun complete(system: String, messages: List<JsonObject>, tools: List<ToolSpec>): AssistantTurn {
        val calls = turns.getOrElse(i++) { emptyList() }.mapIndexed { n, (name, args) ->
            ToolCall("t$i-$n", name, JsonObject(args.mapValues { JsonPrimitive(it.value) }))
        }
        return AssistantTurn("", calls, JsonArray(emptyList()), "tool_use")
    }
}

class FileAgentTest {
    @Test
    fun plansThenExecutesThenUndoes() = runTest {
        val fs = FakeFs(listOf("Download/cv.pdf", "Download/cat.jpg"))
        val llm = ScriptedLlm(
            listOf(
                listOf("list_dir" to mapOf("path" to "Download")),
                listOf(
                    "propose_mkdir" to mapOf("path" to "Download/Docs"),
                    "propose_move" to mapOf("from" to "Download/cv.pdf", "to" to "Download/Docs/cv.pdf"),
                ),
                listOf("finish" to mapOf("summary" to "Moved CV")),
            ),
        )
        val plan = FileAgent(llm, fs).plan("tidy downloads")
        assertEquals(2, plan.actions.size)
        assertEquals("Moved CV", plan.summary)
        assertTrue(fs.exists("Download/cv.pdf"), "nothing moves before approval")

        val exec = PlanExecutor(fs)
        val result = exec.apply(plan, 0)
        assertTrue(fs.exists("Download/Docs/cv.pdf"))
        exec.undo(result.batch, 9)
        assertTrue(fs.exists("Download/cv.pdf"))
    }

    @Test
    fun openFolderTakesTheUserToAFolderOrAFilesFolder() = runTest {
        val fs = FakeFs(listOf("Download/Seal/Videos/a.mp4"))
        val llm = ScriptedLlm(
            listOf(
                listOf(
                    "open_folder" to mapOf("path" to "/Download/Seal/Videos/"),
                    "open_folder" to mapOf("path" to "Download/Seal/Videos/a.mp4"),
                    "open_folder" to mapOf("path" to "Download/Nope"),
                ),
                listOf("finish" to mapOf("summary" to "Opened")),
            ),
        )
        val events = mutableListOf<AgentEvent>()
        val plan = FileAgent(llm, fs).plan("take me to the folder") { events += it }
        assertEquals(
            listOf("Download/Seal/Videos", "Download/Seal/Videos"),
            events.filterIsInstance<AgentEvent.OpenFolder>().map { it.path },
        )
        assertTrue(events.filterIsInstance<AgentEvent.Rejected>().any { "Download/Nope" in it.reason })
        assertTrue(plan.actions.isEmpty())
    }

    @Test
    fun plansMissingFolderForAMove() = runTest {
        val fs = FakeFs(listOf("Download/a.pdf"))
        val llm = ScriptedLlm(
            listOf(
                listOf("propose_move" to mapOf("from" to "Download/a.pdf", "to" to "Download/New/Deep/a.pdf")),
                listOf("finish" to mapOf("summary" to "x")),
            ),
        )
        val actions = FileAgent(llm, fs).plan("x").actions
        assertEquals(2, actions.size)
        assertTrue(actions.first() is dev.fileagent.agent.PlannedAction.Mkdir)
    }

    @Test
    fun rejectsMoveIntoMissingPlace() = runTest {
        val fs = FakeFs(listOf("Download/a.pdf"))
        val llm = ScriptedLlm(
            listOf(
                listOf("propose_move" to mapOf("from" to "Download/a.pdf", "to" to "Nope/a.pdf")),
                listOf("finish" to mapOf("summary" to "x")),
            ),
        )
        assertTrue(FileAgent(llm, fs).plan("x").actions.isEmpty())
    }

    @Test
    fun ruleSorterAvoidsNameClashes() {
        val fs = FakeFs(listOf("Download/a.jpg", "Download/Sorted/Images/a.jpg", "Download/b.zip"))
        val plan = RuleSorter(fs, minAgeMillis = 0).plan("Download", 1)
        val moves = plan.actions.filterIsInstance<PlannedAction.Move>().associate { it.from to it.to }
        assertEquals("Download/Sorted/Images/a (1).jpg", moves["Download/a.jpg"])
        assertEquals("Download/Sorted/Archives/b.zip", moves["Download/b.zip"])
    }

    @Test
    fun ruleSorterLeavesDownloadsThatAreStillRunning() {
        val fs = FakeFs(listOf("Download/film.mp4.crdownload", "Download/song.mp3.part", "Download/a.jpg"))
        val moves = RuleSorter(fs, minAgeMillis = 0).plan("Download", 1).actions.filterIsInstance<PlannedAction.Move>()
        assertEquals(listOf("Download/a.jpg"), moves.map { it.from })
        assertTrue(RuleSorter(fs).photosOnly("Download"))
    }

    @Test
    fun tidyCheckCountsWhatSitsInFolders() {
        val fs = FakeFs(
            listOf(
                "Download/.nomedia",
                "Download/Sorted/Images/a.jpg",
                "Download/Sorted/Images/b.png",
                "Download/Sorted/Documents/c.pdf",
                "Download/Trips/Rome/d.jpg",
                "Download/Trips/.hidden.jpg",
            ),
            dirs = listOf("Download", "Download/Sorted", "Download/Trips"),
        )
        val check = RuleSorter(fs, minAgeMillis = 0).tidyCheck("Download")
        assertEquals(4, check.filesInFolders)
        assertEquals(3, check.folders) // Images, Documents (inside Sorted) and Trips
        assertEquals(1, check.hidden)
        assertTrue(check.sortedBefore)
        assertEquals(listOf("Images" to 3, "Documents" to 1), check.kinds)
        assertTrue(RuleSorter(fs, minAgeMillis = 0).plan("Download", 1).actions.none { it is PlannedAction.Move })
    }

    @Test
    fun tidyCheckStopsCountingAtTheLimit() {
        val fs = FakeFs((1..10).map { "Pics/Old/$it.jpg" }, dirs = listOf("Pics"))
        val check = RuleSorter(fs, minAgeMillis = 0).tidyCheck("Pics", maxFiles = 4)
        assertEquals(4, check.filesInFolders)
        assertTrue(check.moreThan)
        assertEquals(false, check.sortedBefore)
    }

    @Test
    fun chatSurvivesSaveAndRestore() = runTest {
        val fs = FakeFs(listOf("Download/cv.pdf"))
        val remembered = mutableListOf<String>()
        val llm = ScriptedLlm(
            listOf(
                listOf(
                    "remember" to mapOf("fact" to "CVs go in Docs"),
                    "propose_mkdir" to mapOf("path" to "Download/Docs"),
                    "propose_move" to mapOf("from" to "Download/cv.pdf", "to" to "Download/Docs/cv.pdf"),
                ),
                listOf("finish" to mapOf("summary" to "Moved CV")),
            ),
        )
        val agent = FileAgent(llm, fs, onRemember = { remembered += it })
        val session = agent.newSession("tidy")
        agent.run(session)
        assertEquals(listOf("CVs go in Docs"), remembered)

        val restored = FileAgent.importSession(FileAgent.exportSession(session))
        assertEquals(FileAgent.exportSession(session), FileAgent.exportSession(restored))

        FileAgent.planDone(restored, "applied")
        assertTrue(FileAgent.exportSession(restored).contains("applied the last plan"))
    }

    @Test
    fun savedChatsLeaveOutPictureData() {
        val big = "A".repeat(50_000)
        val msg = JsonObject(
            mapOf(
                "role" to JsonPrimitive("user"),
                "content" to JsonArray(
                    listOf(
                        JsonObject(mapOf("type" to JsonPrimitive("image"), "source" to JsonObject(mapOf("data" to JsonPrimitive(big))))),
                        JsonObject(mapOf("type" to JsonPrimitive("text"), "text" to JsonPrimitive("sort these"))),
                    ),
                ),
            ),
        )
        val out = FileAgent.withoutPictureData(msg).toString()
        assertTrue(!out.contains(big), "picture data should be gone")
        assertTrue(out.contains("A picture the user sent earlier"))
        assertTrue(out.contains("sort these"))
        // A message without pictures is kept exactly.
        val plain = JsonObject(mapOf("role" to JsonPrimitive("user"), "content" to JsonPrimitive("hi")))
        assertEquals(plain, FileAgent.withoutPictureData(plain))
    }

    @Test
    fun deleteGoesToBinAndUndoBringsItBack() = runTest {
        val fs = FakeFs(listOf("Download/old.apk", "Download/keep.pdf"))
        val llm = ScriptedLlm(
            listOf(
                listOf("propose_delete" to mapOf("path" to "Download/old.apk", "reason" to "duplicate")),
                listOf("finish" to mapOf("summary" to "Bin one APK")),
            ),
        )
        val plan = FileAgent(llm, fs).plan("delete old apks")
        assertEquals(listOf(PlannedAction.Delete("Download/old.apk", "duplicate")), plan.actions)

        val exec = PlanExecutor(fs)
        val result = exec.apply(plan, 42)
        assertTrue(result.failures.isEmpty())
        assertTrue("Download/FileAgent Bin/42/old.apk" in fs.fileSet)
        assertTrue("Download/old.apk" !in fs.fileSet)

        exec.undo(result.batch, 9)
        assertTrue("Download/old.apk" in fs.fileSet)
        assertTrue(!fs.exists("Download/FileAgent Bin"), "the bin folder Undo emptied is taken away")
    }

    @Test
    fun undoTakesAwayFoldersTheChangeMadeButKeepsOthers() {
        val fs = FakeFs(listOf("Download/cv.pdf", "Download/bill.pdf", "Download/Old/x.txt"))
        val plan = dev.fileagent.agent.Plan(
            "sort",
            "Sort",
            listOf(
                PlannedAction.Mkdir("Download/Docs/Letters", "new"),
                PlannedAction.Mkdir("Download/Old", "already there"),
                PlannedAction.Move("Download/cv.pdf", "Download/Docs/Letters/cv.pdf", "pdf"),
                PlannedAction.Move("Download/bill.pdf", "Download/Old/bill.pdf", "pdf"),
            ),
        )
        val exec = PlanExecutor(fs)
        val result = exec.apply(plan, 0)
        assertEquals(listOf("Download/Docs/Letters", "Download/Docs"), result.batch.createdDirs)

        assertTrue(exec.undo(result.batch, 9).isEmpty())
        assertTrue("Download/cv.pdf" in fs.fileSet && "Download/bill.pdf" in fs.fileSet)
        assertTrue(!fs.exists("Download/Docs/Letters") && !fs.exists("Download/Docs"))
        assertTrue(fs.exists("Download/Old"), "a folder that was already there stays")
    }

    @Test
    fun undoKeepsAMadeFolderThatHoldsNewFiles() {
        val fs = FakeFs(listOf("Download/cv.pdf"))
        val plan = dev.fileagent.agent.Plan(
            "sort",
            "Sort",
            listOf(PlannedAction.Move("Download/cv.pdf", "Download/Docs/cv.pdf", "pdf")),
        )
        val exec = PlanExecutor(fs)
        val result = exec.apply(plan, 0)
        fs.fileSet += "Download/Docs/new.txt" // the user saved something there since
        exec.undo(result.batch, 9)
        assertTrue("Download/cv.pdf" in fs.fileSet)
        assertTrue("Download/Docs/new.txt" in fs.fileSet)
    }

    @Test
    fun aPlanWhereEverythingFailedHasNothingToUndo() {
        val fs = FakeFs(listOf("Download/cv.pdf"))
        val plan = dev.fileagent.agent.Plan(
            "sort",
            "Sort",
            listOf(PlannedAction.Move("Download/gone.pdf", "Download/cv.pdf", "pdf")),
        )
        val result = PlanExecutor(fs).apply(plan, 0)
        assertEquals(1, result.failures.size)
        assertTrue(!result.batch.changesFiles)
    }

    @Test
    fun typingUndoPutsBackTheLastChangeWithoutAskingWhichFolder() = runTest {
        val fs = FakeFs(listOf("Download/Sorted/pdf/cv.pdf"))
        var undone = 0
        val undo = object : dev.fileagent.agent.UndoAccess {
            override suspend fun undoLast(): String {
                undone++
                return "Undid \"Quick sort Download\" (4 files)."
            }
        }
        val llm = ScriptedLlm(
            listOf(
                listOf("undo_last_change" to emptyMap()),
                listOf("finish" to mapOf("summary" to "Put 4 files back")),
            ),
        )
        val plan = FileAgent(llm, fs, undo = undo).plan("Undo")
        assertEquals(1, undone)
        assertTrue(plan.actions.isEmpty(), "undo runs straight away, it isn't a plan to approve")
        assertTrue(FileAgent.TOOLS.any { it.name == "undo_last_change" })
        assertTrue("undo_last_change" in FileAgent.SYSTEM_PROMPT)
    }

    @Test
    fun textWhileWorkingGoesToStepsNotChat() = runTest {
        val fs = FakeFs(listOf("Download/Seal/big.webm"))
        val turns = listOf(
            AssistantTurn(
                "I'll start by looking at what places are available.",
                listOf(ToolCall("a", "list_dir", JsonObject(mapOf("path" to JsonPrimitive(""))))),
                JsonArray(emptyList()),
                "tool_use",
            ),
            AssistantTurn("**Seal** is your biggest folder.\n::sizes big.webm 397 MB", emptyList(), JsonArray(emptyList()), "end_turn"),
            // The AI already looked around, so its answer ends the turn: no nudge, no second reply.
        )
        var i = 0
        val llm = object : LlmClient {
            override suspend fun complete(system: String, messages: List<JsonObject>, tools: List<ToolSpec>) = turns[i++]
        }
        val events = mutableListOf<AgentEvent>()
        val plan = FileAgent(llm, fs).plan("What's taking up the most space?") { events += it }
        assertEquals(
            listOf("I'll start by looking at what places are available."),
            events.filterIsInstance<AgentEvent.Note>().map {
                it.text
            },
        )
        assertEquals(
            listOf("**Seal** is your biggest folder.\n::sizes big.webm 397 MB"),
            events.filterIsInstance<AgentEvent.Thinking>().map {
                it.text
            },
        )
        assertTrue(plan.actions.isEmpty())
    }

    @Test
    fun textWithBlocksOrFinishIsAReply() {
        val agent = FileAgent(ScriptedLlm(emptyList()), FakeFs(emptyList()))
        assertTrue(agent.isReply("Done", listOf("finish")))
        assertTrue(agent.isReply("Here.\n::stat 1 GB | in Seal", listOf("show_files")))
        assertTrue(!agent.isReply("Let me check the folders.", listOf("list_dir")))
    }

    @Test
    fun folderSizesCountsEveryFileInEverySubfolder() {
        val fs = FakeFs(
            listOf(
                "Download/Seal/a.mp4",
                "Download/Seal/b.mp4",
                "Download/Seal/c.mp4",
                "Download/Seal/old/d.mp4",
                "Download/Videos/v.mp4",
                "Download/notes.txt",
            ),
            dirs = listOf("Download/Empty"),
        )
        val out = FileAgent(ScriptedLlm(emptyList()), fs).folderSizes("Download")
        val line = out.lines().single { it.startsWith("::folders ") }
        assertEquals(
            "::folders 60 B · in Download · 6 files | Download/Seal 40 B · 4 files | Download/Videos 10 B · 1 file | " +
                "Download/Empty 0 B · 0 files | +Loose files 10 B · 1 file",
            line,
        )
    }

    @Test
    fun folderSizesGroupsSmallFoldersPastFive() {
        val files = (1..8).flatMap { n -> (1..n).map { "Phone/F$n/x$it" } }
        val out = FileAgent(ScriptedLlm(emptyList()), FakeFs(files)).folderSizes("Phone")
        val fields = out.lines().single { it.startsWith("::folders ") }.split(" | ")
        assertEquals("Phone/F8 80 B · 8 files", fields[1])
        assertEquals(7, fields.size)
        assertEquals("+3 more folders 60 B · 6 files", fields[6])
    }

    @Test
    fun replyStyleSettingChangesThePromptOnEveryCall() = runTest {
        var style = FileAgent.SHORT
        val prompts = mutableListOf<String>()
        val sent = mutableListOf<String>()
        val llm = object : LlmClient {
            override suspend fun complete(system: String, messages: List<JsonObject>, tools: List<ToolSpec>): AssistantTurn {
                prompts += system
                sent += messages.last().toString()
                return AssistantTurn("", listOf(ToolCall("f", "finish", JsonObject(emptyMap()))), JsonArray(emptyList()), "tool_use")
            }
        }
        val agent = FileAgent(llm, FakeFs(emptyList()), replyStyle = { style })
        val session = agent.newSession("hi")
        agent.followUp(session, "what's big?")
        style = FileAgent.DETAILED
        agent.followUp(session, "and now?")

        val short = prompts.first()
        val detailed = prompts.last()
        assertTrue("Short and simple" in short && "More detail" !in short)
        assertTrue("More detail" in detailed && "Short and simple" !in detailed)
        // The rest of the prompt doesn't cap length on its own, so More detail isn't overruled.
        assertTrue("{{STYLE}}" !in short && "{{STYLE}}" !in detailed)
        assertTrue("one or two short sentences" !in detailed && "say less" !in detailed)
        // Follow-ups ask for the matching length too.
        assertTrue("Reply briefly." in sent.first())
        assertTrue("Reply briefly." !in sent.last() && "short paragraph" in sent.last())
    }

    @Test
    fun unknownReplyStyleIsShort() {
        assertEquals(FileAgent.styleRules(FileAgent.SHORT), FileAgent.styleRules("whatever"))
    }

    @Test
    fun rootPlaceholdersFromSmallModelsMeanTheRoot() {
        listOf("\"\"", "''", ".", "/", "./", " ", "<|\"|><|\"|>").forEach { assertEquals("", FileAgent.cleanArg(it), it) }
        assertEquals("Download", FileAgent.cleanArg("<|\"|>Download<|\"|>"))
        assertEquals("Download/cv.pdf", FileAgent.cleanArg(" Download/cv.pdf "))
        assertTrue("\"\"" !in FileAgent.TOOLS.first { it.name == "list_dir" }.description)
    }

    /** Records the system prompt the AI was given. */
    private class PromptSpy : LlmClient {
        var system = ""
        override suspend fun complete(system: String, messages: List<JsonObject>, tools: List<ToolSpec>): AssistantTurn {
            this.system = system
            return AssistantTurn(
                "",
                listOf(ToolCall("f", "finish", JsonObject(mapOf("summary" to JsonPrimitive("ok"))))),
                JsonArray(emptyList()),
                "tool_use",
            )
        }
    }

    @Test
    fun knowsWhichFoldersItHasAndWhatIsInThem() = runTest {
        val fs = FakeFs(
            listOf("Download/cv.pdf", "Download/a.jpg", "Download/b.jpg", "Screenshots/Instagram/1.jpg"),
            dirs = listOf("Download", "Screenshots"),
        )
        val spy = PromptSpy()
        val where = mapOf("Screenshots" to "phone folder DCIM/Screenshots, inside DCIM. Files directly in DCIM are not in this chat")
        FileAgent(spy, fs, placeWhere = { where[it] }).plan("tidy my screenshots")
        assertTrue("- Download: no folders; 3 files directly in it (2 jpg, 1 pdf)" in spy.system, spy.system)
        assertTrue("Screenshots (phone folder DCIM/Screenshots, inside DCIM." in spy.system, spy.system)
        assertTrue("1 folder (Instagram); no files directly in it" in spy.system, spy.system)
        assertTrue("Never tell the user to refresh" in spy.system)
    }

    @Test
    fun listingSaysWhereEachPlaceIs() = runTest {
        val fs = FakeFs(listOf("Screenshots/Instagram/1.jpg"), dirs = listOf("Screenshots"))
        val llm = ScriptedLlm(
            listOf(
                listOf("list_dir" to mapOf("path" to ""), "list_dir" to mapOf("path" to "Screenshots")),
                listOf("finish" to mapOf("summary" to "ok")),
            ),
        )
        val agent = FileAgent(llm, fs, placeWhere = { if (it == "Screenshots") "phone folder DCIM/Screenshots" else null })
        val session = agent.newSession("where are my screenshots")
        agent.run(session)
        val results = session.messages.toString()
        assertTrue("[dir]  Screenshots  (phone folder DCIM/Screenshots)" in results, results)
        assertTrue("No files directly in Screenshots, only folders." in results, results)
    }
}
