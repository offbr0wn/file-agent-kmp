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

class OneFolderLlmTest {
    private class Asks(private val input: JsonObject) : LlmClient {
        override suspend fun complete(system: String, messages: List<JsonObject>, tools: List<ToolSpec>) =
            LocalMessages.turn("", listOf("a_tool" to input)) { "1" }
    }

    private fun turn(input: JsonObject) = runBlocking { OneFolderLlm(Asks(input), "Downloads").complete("", emptyList(), emptyList()) }

    private fun fixed(vararg input: Pair<String, String>): Map<String, String> {
        val asked = JsonObject(input.toMap().mapValues { JsonPrimitive(it.value) })
        val turn = turn(asked)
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
}
