package dev.fileagent.desktop.ai

import dev.fileagent.llm.LlmClient
import dev.fileagent.llm.ToolSpec
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Test

class SmallAiPathsTest {
    private class Asks(private val input: JsonObject) : LlmClient {
        override suspend fun complete(system: String, messages: List<JsonObject>, tools: List<ToolSpec>) =
            LocalMessages.turn("", listOf("a_tool" to input)) { "1" }
    }

    private fun turn(input: JsonObject, folder: String? = "Downloads") = runBlocking {
        SmallAiPaths(Asks(input), folder).complete("", emptyList(), emptyList())
    }

    private fun fixed(vararg input: Pair<String, String>, folder: String? = "Downloads"): Map<String, String> {
        val asked = JsonObject(input.toMap().mapValues { JsonPrimitive(it.value) })
        val turn = turn(asked, folder)
        assertEquals("what it reads back is the same", turn.toolCalls.single().input, turn.rawContent.last().jsonObject["input"])
        return turn.toolCalls.single().input.mapValues { (it.value as JsonPrimitive).content }
    }

    @Test
    fun aPathWithoutTheFolderIsInsideIt() {
        assertEquals(
            mapOf("from" to "Downloads/contract.pdf", "to" to "Downloads/Invoices/contract.pdf", "reason" to "Invoices"),
            fixed("from" to "Downloads/contract.pdf", "to" to "Invoices/contract.pdf", "reason" to "Invoices"),
        )
        assertEquals("Downloads/a.pdf", fixed("path" to "/downloads/a.pdf")["path"])
        assertEquals("Downloads", fixed("folder" to "Downloads/")["folder"])
    }

    @Test
    fun aFileMovedToAFolderKeepsItsName() {
        fun to(from: String, to: String) = fixed("from" to from, "to" to to, folder = null)["to"]
        assertEquals("Downloads/Invoices/contract.pdf", to("Downloads/contract.pdf", "Downloads/Invoices"))
        assertEquals("Downloads/Invoices/contract.pdf", to("Downloads/contract.pdf", "Downloads/Invoices/"))
        assertEquals("a new name is a rename", "Downloads/lease.pdf", to("Downloads/contract.pdf", "Downloads/lease.pdf"))
        assertEquals("so is a folder's", "Downloads/Trips", to("Downloads/Photos.2024", "Downloads/Trips"))
        assertEquals("Desktop/Trips", to("Downloads/Photos", "Desktop/Trips"))
    }

    @Test
    fun aPathIsLeftAloneWhereItCouldBeInSeveralFolders() {
        assertEquals("Invoices", fixed("path" to "Invoices", folder = null)["path"])
    }

    @Test
    fun theTopStaysTheTop() {
        listOf("", "/", ".", "\"\"").forEach { assertEquals(it, fixed("path" to it)["path"]) }
    }

    @Test
    fun everyPathInAListIsFixed() {
        val asked = JsonObject(mapOf("paths" to JsonArray(listOf(JsonPrimitive("a.jpg"), JsonPrimitive("Downloads/b.jpg")))))
        assertEquals(
            JsonArray(listOf(JsonPrimitive("Downloads/a.jpg"), JsonPrimitive("Downloads/b.jpg"))),
            turn(asked).toolCalls.single().input["paths"],
        )
    }

    /** Some tools take several paths as one text. Only the first used to be put inside the folder. */
    @Test
    fun everyPathInAListWrittenAsTextIsFixed() {
        assertEquals("Downloads/a.jpg\nDownloads/Trips/b.jpg", fixed("paths" to "a.jpg\nDownloads/Trips/b.jpg")["paths"])
        assertEquals("Downloads/a.jpg\nDownloads/b.jpg", fixed("paths" to "a.jpg, b.jpg")["paths"])
        assertEquals("a.jpg\nb.jpg", fixed("paths" to "a.jpg\nb.jpg", folder = null)["paths"])
        assertEquals("one path may have a comma", "Downloads/Hi, there.jpg", fixed("path" to "Hi, there.jpg")["path"])
    }
}
