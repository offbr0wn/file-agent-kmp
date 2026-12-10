package dev.fileagent

import dev.fileagent.agent.FileAgent
import dev.fileagent.agent.PictureClue
import dev.fileagent.agent.PictureFinder
import dev.fileagent.agent.PictureHash
import dev.fileagent.agent.PicturePrint
import dev.fileagent.llm.AssistantTurn
import dev.fileagent.llm.LlmClient
import dev.fileagent.llm.ToolCall
import dev.fileagent.llm.ToolSpec
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Calls find_picture once, then stops, keeping what the tool answered and the prompt it was given. */
private class FindLlm(private val args: Map<String, String> = emptyMap()) : LlmClient {
    var result = ""
    var system = ""
    var firstMessage = ""
    private var i = 0
    override suspend fun complete(system: String, messages: List<JsonObject>, tools: List<ToolSpec>): AssistantTurn {
        this.system = system
        firstMessage = messages.first().toString()
        if (i++ == 0) {
            val call = ToolCall("f1", "find_picture", JsonObject(args.mapValues { JsonPrimitive(it.value) }))
            return AssistantTurn("", listOf(call), JsonArray(emptyList()), "tool_use")
        }
        val last = messages.last()["content"] as JsonArray
        result = ((last.first() as JsonObject)["content"])!!.jsonPrimitive.contentOrNull.orEmpty()
        return AssistantTurn("Found it", emptyList(), JsonArray(emptyList()), "end_turn")
    }
}

private class FakePrints(private val prints: Map<String, PicturePrint>) : PictureFinder {
    val asked = mutableListOf<String>()
    override suspend fun print(path: String): PicturePrint? {
        asked += path
        return prints[path]
    }
}

class FindPictureTest {
    private val pic = FileAgent.ImageInput("image/jpeg", "AAAA", PictureClue("gta.jpg", 10, 1080, 1920, 0L))

    @Test
    fun findsTheSameFileByNameAndSizeWithoutOpeningPictures() = runTest {
        val fs = FakeFs(listOf("Download/Telegram/gta.jpg", "Download/other.jpg", "Download/notes.pdf"))
        val llm = FindLlm()
        val prints = FakePrints(emptyMap())
        val agent = FileAgent(llm, fs, pictures = prints)
        val plan = agent.run(agent.newSession("where is this located", listOf(pic)))
        assertTrue("Download/Telegram/gta.jpg" in llm.result, llm.result)
        assertTrue("same file" in llm.result)
        assertTrue("in folder Download/Telegram" in llm.result)
        assertTrue(prints.asked.isEmpty(), "an exact name and size match needs no decoding")
        assertTrue(plan.actions.isEmpty(), "finding a picture never plans moves")
        assertTrue("find_picture" in llm.firstMessage, "the message tells the AI a picture is attached")
        assertTrue("where it is" in llm.system)
    }

    @Test
    fun findsARenamedOrShrunkCopyByHowItLooks() = runTest {
        val fs = FakeFs(listOf("Download/Photos/IMG_2001.png", "Download/Photos/cat.jpg", "Download/x.txt"))
        val llm = FindLlm()
        val prints = FakePrints(
            mapOf(
                "Download/Photos/IMG_2001.png" to PicturePrint(2160, 3840, 0b111L), // 3 bits off: same picture
                "Download/Photos/cat.jpg" to PicturePrint(1080, 1920, -1L), // 64 bits off
            ),
        )
        val agent = FileAgent(llm, fs, pictures = prints)
        agent.run(agent.newSession("find this", listOf(pic)))
        assertTrue("Download/Photos/IMG_2001.png" in llm.result, llm.result)
        assertTrue("looks the same" in llm.result)
        assertFalse("cat.jpg" in llm.result)
        assertFalse("x.txt" in prints.asked, "only picture files are opened")
    }

    @Test
    fun saysWhereItSearchedWhenNotFoundAndSkipsSlowDrives() = runTest {
        val fs = FakeFs(listOf("Download/a.jpg", "NAS/b.jpg"))
        val llm = FindLlm()
        val agent = FileAgent(llm, fs, pictures = FakePrints(emptyMap()), slowPlace = { it == "NAS" })
        agent.run(agent.newSession("where is this", listOf(pic)))
        assertTrue("not found in Download" in llm.result, llm.result)
        assertTrue("Not searched (slow network drive): NAS" in llm.result)
    }

    @Test
    fun keepsAttachedPicturesWhenAChatIsSavedAndLoaded() = runTest {
        val fs = FakeFs(listOf("Download/gta.jpg"))
        val agent = FileAgent(FindLlm(), fs)
        val saved = FileAgent.exportSession(agent.newSession("hi", listOf(pic)))
        val llm = FindLlm(mapOf("picture" to "1"))
        val again = FileAgent(llm, fs)
        again.followUp(FileAgent.importSession(saved), "where is it?")
        assertTrue("Download/gta.jpg" in llm.result, llm.result)
    }

    @Test
    fun hashDistanceCountsDifferentBits() {
        val flat = IntArray(PictureHash.W * PictureHash.H) { 100 }
        val stripes = IntArray(PictureHash.W * PictureHash.H) { if (it % 2 == 0) 200 else 0 }
        assertEquals(0L, PictureHash.dHash(flat))
        assertEquals(32, PictureHash.distance(PictureHash.dHash(flat), PictureHash.dHash(stripes)))
    }
}
