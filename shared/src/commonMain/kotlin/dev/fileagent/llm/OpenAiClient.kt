package dev.fileagent.llm

import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * Calls an OpenAI Chat Completions-format API with tool calling.
 * Works for OpenAI, Gemini, Mistral, Groq, OpenRouter, xAI and any other OpenAI-compatible server.
 *
 * The rest of the app keeps history in the Anthropic Messages shape, so this turns that history into
 * OpenAI messages on the way out, and turns the reply back into Anthropic-shaped blocks on the way in.
 */
class OpenAiClient(
    private val http: HttpClient,
    private val apiKey: () -> String,
    private val model: String,
    /** Up to and including the version, e.g. https://api.openai.com/v1. */
    private val baseUrl: String,
    private val maxTokens: Int = 8192,
    /** OpenAI's newer models only take max_completion_tokens; most others want max_tokens. */
    private val maxTokensField: String = "max_tokens",
    private val extraHeaders: () -> Map<String, String> = { emptyMap() },
    /** Extra fields for the request body, e.g. Gemini's reasoning_effort. */
    private val extraBody: Map<String, JsonElement> = emptyMap(),
) : LlmClient {

    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun complete(system: String, messages: List<JsonObject>, tools: List<ToolSpec>): AssistantTurn {
        val body = buildJsonObject {
            put("model", model)
            put(maxTokensField, maxTokens)
            put("messages", toOpenAiMessages(system, messages))
            extraBody.forEach { (k, v) -> put(k, v) }
            if (tools.isNotEmpty()) {
                putJsonArray("tools") {
                    tools.forEach { t ->
                        addJsonObject {
                            put("type", "function")
                            putJsonObject("function") {
                                put("name", t.name)
                                put("description", t.description)
                                put("parameters", t.inputSchema)
                            }
                        }
                    }
                }
            }
        }

        val response = http.post("${baseUrl.trimEnd('/')}/chat/completions") {
            val key = apiKey()
            if (key.isNotBlank()) header("Authorization", "Bearer $key")
            extraHeaders().forEach { (k, v) -> header(k, v) }
            contentType(ContentType.Application.Json)
            setBody(body.toString())
        }
        val text = response.bodyAsText()
        if (!response.status.isSuccess()) throw AiApiException(response.status.value, readableError(json, text))
        return parseReply(json, text)
    }

    companion object {
        /** Anthropic-shaped history -> OpenAI chat messages. */
        fun toOpenAiMessages(system: String, messages: List<JsonObject>): JsonArray = buildJsonArray {
            if (system.isNotBlank()) {
                addJsonObject {
                    put("role", "system")
                    put("content", system)
                }
            }
            messages.forEach { m ->
                val role = m["role"]?.jsonPrimitive?.contentOrNull ?: "user"
                val content = m["content"]
                if (content is JsonPrimitive) {
                    addJsonObject {
                        put("role", role)
                        put("content", content.contentOrNull.orEmpty())
                    }
                    return@forEach
                }
                val blocks = (content as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
                if (role == "assistant") {
                    add(assistantMessage(blocks))
                    return@forEach
                }
                // A user turn: tool results become "tool" messages, the rest one user message after them.
                val parts = mutableListOf<JsonObject>()
                blocks.forEach { b ->
                    when (b.type()) {
                        "tool_result" -> {
                            val (resultText, pictures) = toolResultParts(b)
                            addJsonObject {
                                put("role", "tool")
                                put("tool_call_id", b["tool_use_id"]?.jsonPrimitive?.contentOrNull.orEmpty())
                                put("content", resultText)
                            }
                            // Tool messages can't hold pictures on most servers: send them right after as the user.
                            parts += pictures
                        }
                        "text" -> parts += textPart(b["text"]?.jsonPrimitive?.contentOrNull.orEmpty())
                        "image" -> imagePart(b)?.let { parts += it }
                    }
                }
                if (parts.isNotEmpty()) {
                    addJsonObject {
                        put("role", "user")
                        // Plain text stays a plain string: some servers (and text-only models) only take that.
                        if (parts.all { it.type() == "text" }) {
                            put("content", parts.joinToString("\n\n") { it["text"]!!.jsonPrimitive.content })
                        } else {
                            put("content", JsonArray(parts))
                        }
                    }
                }
            }
        }

        private fun assistantMessage(blocks: List<JsonObject>) = buildJsonObject {
            put("role", "assistant")
            put("content", blocks.filter { it.type() == "text" }.joinToString("") { it["text"]?.jsonPrimitive?.contentOrNull.orEmpty() })
            val calls = blocks.filter { it.type() == "tool_use" }
            if (calls.isNotEmpty()) {
                putJsonArray("tool_calls") {
                    calls.forEach { c ->
                        addJsonObject {
                            put("id", c["id"]?.jsonPrimitive?.contentOrNull.orEmpty())
                            put("type", "function")
                            putJsonObject("function") {
                                put("name", c["name"]?.jsonPrimitive?.contentOrNull.orEmpty())
                                put("arguments", (c["input"] ?: JsonObject(emptyMap())).toString())
                            }
                            // Gemini 3 needs its thought signature sent back with each call.
                            c[EXTRA]?.let { put("extra_content", it) }
                        }
                    }
                }
            }
        }

        /**
         * The text of a tool result, and the pictures in it as OpenAI parts.
         * The first text block is the tool's answer; labels like "Photos/a.jpg:" after it stay next to their picture.
         */
        private fun toolResultParts(b: JsonObject): Pair<String, List<JsonObject>> {
            val error = b["is_error"]?.jsonPrimitive?.contentOrNull == "true"
            val c = b["content"]
            val blocks = (c as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
            val text = if (c is JsonPrimitive) {
                c.contentOrNull.orEmpty()
            } else {
                blocks.firstOrNull { it.type() == "text" }?.get("text")?.jsonPrimitive?.contentOrNull.orEmpty()
            }
            val first = blocks.indexOfFirst { it.type() == "text" }
            val rest = blocks.filterIndexed { i, _ -> i != first }.mapNotNull {
                when (it.type()) {
                    "text" -> textPart(it["text"]?.jsonPrimitive?.contentOrNull.orEmpty())
                    "image" -> imagePart(it)
                    else -> null
                }
            }
            val pictures = if (rest.any { it.type() == "image_url" }) rest else emptyList()
            return (if (error) "Error: $text" else text) to pictures
        }

        private fun textPart(text: String) = buildJsonObject {
            put("type", "text")
            put("text", text)
        }

        private fun imagePart(b: JsonObject): JsonObject? {
            val src = b["source"] as? JsonObject ?: return null
            val url = when (src["type"]?.jsonPrimitive?.contentOrNull) {
                "base64" -> "data:${src["media_type"]?.jsonPrimitive?.contentOrNull};base64,${src["data"]?.jsonPrimitive?.contentOrNull}"
                "url" -> src["url"]?.jsonPrimitive?.contentOrNull
                else -> null
            } ?: return null
            return buildJsonObject {
                put("type", "image_url")
                putJsonObject("image_url") { put("url", url) }
            }
        }

        /** OpenAI reply -> Anthropic-shaped turn. */
        fun parseReply(json: Json, text: String): AssistantTurn {
            val root = json.parseToJsonElement(text).jsonObject
            val choice = root["choices"]?.jsonArray?.firstOrNull()?.jsonObject
                ?: throw AiApiException(200, readableError(json, text))
            val msg = choice["message"]?.jsonObject ?: JsonObject(emptyMap())
            // Usually a string. Mistral's reasoning models send a list of parts: keep the text parts,
            // leave out their thinking.
            val said = when (val c = msg["content"]) {
                is JsonPrimitive -> c.contentOrNull.orEmpty()
                is JsonArray -> c.mapNotNull { it as? JsonObject }
                    .filter { it.type() == "text" }
                    .joinToString("") { it["text"]?.jsonPrimitive?.contentOrNull.orEmpty() }
                else -> ""
            }
            val calls = (msg["tool_calls"] as? JsonArray).orEmpty().mapIndexedNotNull { i, el ->
                val o = el as? JsonObject ?: return@mapIndexedNotNull null
                val fn = o["function"] as? JsonObject ?: return@mapIndexedNotNull null
                val input = when (val args = fn["arguments"]) {
                    is JsonObject -> args
                    is JsonPrimitive -> runCatching { json.parseToJsonElement(args.content).jsonObject }.getOrNull()
                    else -> null
                } ?: JsonObject(emptyMap())
                ToolCall(
                    // Some servers leave the id out: make one so the result can point back to it.
                    id = o["id"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: "call_$i",
                    name = fn["name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    input = input,
                ) to o["extra_content"]
            }
            val raw = buildJsonArray {
                if (said.isNotBlank()) add(textPart(said))
                calls.forEach { (call, extra) ->
                    addJsonObject {
                        put("type", "tool_use")
                        put("id", call.id)
                        put("name", call.name)
                        put("input", call.input)
                        if (extra != null) put(EXTRA, extra)
                    }
                }
            }
            val stop = when (val r = choice["finish_reason"]?.jsonPrimitive?.contentOrNull) {
                "tool_calls", "function_call" -> "tool_use"
                "length" -> "max_tokens"
                "stop" -> "end_turn"
                else -> r
            }
            return AssistantTurn(said, calls.map { it.first }, raw, stop)
        }

        /** Pulls the plain message out of an error body. Gemini sometimes wraps it in a list. */
        fun readableError(json: Json, body: String): String = runCatching {
            val el: JsonElement = json.parseToJsonElement(body).let { if (it is JsonArray) it.first() else it }
            val err = el.jsonObject["error"]
            when (err) {
                is JsonObject -> err["message"]?.jsonPrimitive?.contentOrNull
                is JsonPrimitive -> err.contentOrNull
                else -> el.jsonObject["message"]?.jsonPrimitive?.contentOrNull
            }
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: body.take(300)

        /** Where a tool_use block keeps provider data that must be echoed back (Gemini thought signatures). */
        const val EXTRA = "openai_extra"

        private fun JsonObject.type() = this["type"]?.jsonPrimitive?.contentOrNull
    }
}
