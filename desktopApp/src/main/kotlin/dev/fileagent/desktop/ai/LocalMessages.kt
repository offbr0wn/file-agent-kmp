package dev.fileagent.desktop.ai

import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.OpenApiTool
import dev.fileagent.llm.AssistantTurn
import dev.fileagent.llm.ToolCall
import dev.fileagent.llm.ToolSpec
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import com.google.ai.edge.litertlm.ToolCall as LibraryCall

/**
 * Turns the chat into what Google's LiteRT-LM reads, and its answers back into what the agent reads.
 * The same as in the phone app's LocalLlm: a fix in one belongs in the other too.
 */
internal object LocalMessages {
    /** One message for the on-computer library, its rough size, and whether a user turn starts there. */
    class LocalMessage(val message: Message, chars: Int, val startsTurn: Boolean = false) {
        val chars = chars + 16
    }

    /** Turns the chat history (Anthropic shape) into the on-computer library's messages. */
    fun toLocal(messages: List<JsonObject>): List<LocalMessage> {
        val toolNames = mutableMapOf<String, String>()
        val out = mutableListOf<LocalMessage>()
        // Old tool results are cut short so a long chat still fits in the small model's memory.
        val lastResultIndex = messages.indexOfLast { m -> blocks(m).any { str(it, "type") == "tool_result" } }
        messages.forEachIndexed { index, m ->
            val role = str(m, "role")
            val content = m["content"]
            if (content is JsonPrimitive) {
                out += if (role == "assistant") {
                    LocalMessage(Message.model(content.content), content.content.length)
                } else {
                    LocalMessage(Message.user(content.content), content.content.length, startsTurn = true)
                }
                return@forEachIndexed
            }
            val parts = blocks(m)
            val text = parts.filter { str(it, "type") == "text" }.joinToString("\n") { str(it, "text") }.trim()
            if (role == "assistant") {
                val calls = parts.filter { str(it, "type") == "tool_use" }.map { b ->
                    toolNames[str(b, "id")] = str(b, "name")
                    @Suppress("UNCHECKED_CAST")
                    LibraryCall(str(b, "name"), (toAny(b["input"] ?: JsonNull) as? Map<String, Any?>).orEmpty())
                }
                if (text.isNotBlank() || calls.isNotEmpty()) {
                    out += LocalMessage(
                        Message.model(
                            contents = if (text.isBlank()) Contents.of(emptyList<Content>()) else Contents.of(text),
                            toolCalls = calls,
                        ),
                        text.length + parts.sumOf { if (str(it, "type") == "tool_use") it.toString().length else 0 },
                    )
                }
            } else {
                val results = parts.filter { str(it, "type") == "tool_result" }
                if (results.isNotEmpty()) {
                    val limit = if (index == lastResultIndex) 5000 else 500
                    val texts = results.map { r -> (toolNames[str(r, "tool_use_id")] ?: "tool") to textOf(r["content"]).take(limit) }
                    out += LocalMessage(
                        Message.tool(Contents.of(texts.map { (name, body) -> Content.ToolResponse(name, body) })),
                        texts.sumOf { it.first.length + it.second.length + 20 },
                    )
                }
                if (text.isNotBlank()) out += LocalMessage(Message.user(text), text.length, startsTurn = true)
            }
        }
        return out
    }

    private fun blocks(m: JsonObject): List<JsonObject> = (m["content"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }

    private fun str(o: JsonObject, key: String): String = (o[key] as? JsonPrimitive)?.content.orEmpty()

    private fun textOf(e: JsonElement?): String = when (e) {
        null, JsonNull -> ""
        is JsonPrimitive -> e.content
        is JsonArray -> e.joinToString("\n") { b -> (b as? JsonObject)?.let { str(it, "text") } ?: textOf(b) }
        is JsonObject -> e.toString()
    }

    private fun toAny(e: JsonElement): Any? = when (e) {
        JsonNull -> null
        is JsonPrimitive -> if (e.isString) {
            e.content
        } else {
            e.content.toBooleanStrictOrNull() ?: e.content.toLongOrNull()
                ?: e.content.toDoubleOrNull()
                ?: e.content
        }
        is JsonArray -> e.map { toAny(it) }
        is JsonObject -> e.mapValues { toAny(it.value) }
    }

    fun toJson(v: Any?): JsonElement = when (v) {
        null -> JsonNull
        is String -> JsonPrimitive(v)
        is Boolean -> JsonPrimitive(v)
        is Number -> if (v.toDouble() % 1.0 == 0.0) JsonPrimitive(v.toLong()) else JsonPrimitive(v.toDouble())
        is Map<*, *> -> JsonObject(v.entries.associate { it.key.toString() to toJson(it.value) })
        is Iterable<*> -> JsonArray(v.map { toJson(it) })
        else -> JsonPrimitive(v.toString())
    }

    /** Builds the turn in the same shape the cloud clients return. */
    fun turn(text: String, toolCalls: List<Pair<String, JsonObject>>, newId: () -> String): AssistantTurn {
        val calls = toolCalls.map { (name, args) -> ToolCall(newId(), name, args) }
        val raw = buildJsonArray {
            if (text.isNotBlank()) {
                add(
                    buildJsonObject {
                        put("type", "text")
                        put("text", text)
                    },
                )
            }
            calls.forEach { c ->
                add(
                    buildJsonObject {
                        put("type", "tool_use")
                        put("id", c.id)
                        put("name", c.name)
                        put("input", c.input)
                    },
                )
            }
        }
        return AssistantTurn(text, calls, raw, if (calls.isEmpty()) "end_turn" else "tool_use")
    }

    /** Describes one of the app's tools to the model. The model only asks; the app does the work. */
    class SpecTool(private val spec: ToolSpec) : OpenApiTool {
        override fun getToolDescriptionJsonString(): String = buildJsonObject {
            put("name", spec.name)
            put("description", spec.description)
            put("parameters", spec.inputSchema)
        }.toString()

        override fun execute(paramsJsonString: String): String = "{}"
    }

    /**
     * Where to start the history so it fits in [budget] characters. Drops the oldest messages
     * first and starts on a user message, so the model never sees a reply without its question.
     * The newest message, and the latest question, are always kept.
     */
    fun fitFrom(sizes: List<Int>, startsTurn: List<Boolean>, budget: Int): Int {
        if (sizes.isEmpty()) return 0
        var total = sizes.sum()
        var from = 0
        while (from < sizes.lastIndex && (total > budget || !startsTurn[from])) {
            total -= sizes[from]
            from++
        }
        // Never cut away the question the model is working on.
        val question = startsTurn.lastIndexOf(true)
        return if (question in 0 until from) question else from
    }
}
