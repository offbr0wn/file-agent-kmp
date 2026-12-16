package dev.fileagent

import dev.fileagent.llm.OpenAiClient
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class OpenAiClientTest {
    private val json = Json { ignoreUnknownKeys = true }

    private fun obj(s: String) = json.parseToJsonElement(s).jsonObject

    @Test
    fun turnsAnthropicHistoryIntoOpenAiMessages() {
        val history = listOf(
            obj("""{"role":"user","content":"Tidy my downloads"}"""),
            obj(
                """{"role":"assistant","content":[{"type":"text","text":"Looking"},
                {"type":"tool_use","id":"call_1","name":"list","input":{"path":"Download"},
                "openai_extra":{"google":{"thought_signature":"abc"}}}]}""",
            ),
            obj(
                """{"role":"user","content":[{"type":"tool_result","tool_use_id":"call_1","content":[
                {"type":"text","text":"1 picture below"},{"type":"text","text":"Download/a.jpg:"},
                {"type":"image","source":{"type":"base64","media_type":"image/jpeg","data":"AAAA"}}]}]}""",
            ),
        )
        val out = OpenAiClient.toOpenAiMessages("Be brief", history)

        assertEquals(listOf("system", "user", "assistant", "tool", "user"), out.map { it.jsonObject["role"]!!.jsonPrimitive.content })
        val call = out[2].jsonObject["tool_calls"]!!.jsonArray[0].jsonObject
        assertEquals("call_1", call["id"]!!.jsonPrimitive.content)
        assertEquals("""{"path":"Download"}""", call["function"]!!.jsonObject["arguments"]!!.jsonPrimitive.content)
        assertEquals("abc", call["extra_content"]!!.jsonObject["google"]!!.jsonObject["thought_signature"]!!.jsonPrimitive.content)
        assertEquals("1 picture below", out[3].jsonObject["content"]!!.jsonPrimitive.content)
        // The picture follows as a user message, with its label.
        val parts = out[4].jsonObject["content"] as JsonArray
        assertEquals("Download/a.jpg:", parts[0].jsonObject["text"]!!.jsonPrimitive.content)
        assertEquals("data:image/jpeg;base64,AAAA", parts[1].jsonObject["image_url"]!!.jsonObject["url"]!!.jsonPrimitive.content)
    }

    @Test
    fun readsToolCallsBackAsAnthropicBlocks() {
        val reply = """{"choices":[{"finish_reason":"tool_calls","message":{"role":"assistant","content":null,
            "tool_calls":[{"id":"c9","type":"function","function":{"name":"move","arguments":"{\"from\":\"a\",\"to\":\"b\"}"},
            "extra_content":{"google":{"thought_signature":"sig"}}}]}}]}"""
        val turn = OpenAiClient.parseReply(json, reply)

        assertEquals("tool_use", turn.stopReason)
        assertEquals("move", turn.toolCalls.single().name)
        assertEquals("b", turn.toolCalls.single().input["to"]!!.jsonPrimitive.content)
        val block = turn.rawContent.single() as JsonObject
        assertEquals("tool_use", block["type"]!!.jsonPrimitive.content)
        assertTrue(OpenAiClient.EXTRA in block)
    }

    @Test
    fun readsErrorMessages() {
        assertEquals("Bad key", OpenAiClient.readableError(json, """{"error":{"message":"Bad key"}}"""))
        assertEquals("Quota", OpenAiClient.readableError(json, """[{"error":{"code":429,"message":"Quota"}}]"""))
    }

    @Test
    fun readsReplyTextSentAsParts() {
        // Mistral's reasoning models (Magistral) send content as a list: thinking first, then the answer.
        val reply = """{"choices":[{"finish_reason":"stop","message":{"role":"assistant","content":[
            {"type":"thinking","thinking":[{"type":"text","text":"Let me think."}]},
            {"type":"text","text":"Your Downloads "},{"type":"text","text":"folder is tidy."}]}}]}"""
        val turn = OpenAiClient.parseReply(json, reply)

        assertEquals("Your Downloads folder is tidy.", turn.text)
        assertEquals("end_turn", turn.stopReason)
        val block = turn.rawContent.single() as JsonObject
        assertEquals("Your Downloads folder is tidy.", block["text"]!!.jsonPrimitive.content)
    }
}
