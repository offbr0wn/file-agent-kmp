package dev.fileagent.desktop.ai

import dev.fileagent.app.data.SavedValues
import dev.fileagent.desktop.chat.ChatNotes
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LocalLlmTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test
    fun aFileThatIsNoAiSaysItCouldNotStart() {
        val saved = object : SavedValues {
            val all = mutableMapOf<String, String?>()
            override fun get(name: String): String? = all[name]
            override fun put(vararg values: Pair<String, String?>) = all.putAll(values)
        }
        val model = tmp.newFile("model.litertlm").apply { writeText("not an AI") }
        val llm = LocalLlm(model, tmp.newFolder("cache"), saved)
        val question = JsonObject(mapOf("role" to JsonPrimitive("user"), "content" to JsonPrimitive("hello")))
        val problem = assertThrows(LocalAiException::class.java) { runBlocking { llm.complete("", listOf(question), emptyList()) } }
        assertFalse(problem.started)
        assertTrue(ChatNotes.error(problem).startsWith("The AI on this computer couldn’t start."))
        assertEquals("the slower way is used next time", "trying", saved.get("local_graphics_bad"))
        println(problem.cause)
    }
}
