package dev.fileagent.desktop.ai

import dev.fileagent.llm.AssistantTurn
import dev.fileagent.llm.LlmClient
import dev.fileagent.llm.ToolSpec
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * For a chat about one [folder]. Every path must start with its name, which the small AI on this
 * computer often forgets: "Invoices" for "Downloads/Invoices". It then gave up, though there is only
 * one place it can mean. So the name is put back before anything else sees the path.
 */
class OneFolderLlm(private val ai: LlmClient, private val folder: String) : LlmClient {
    override suspend fun complete(system: String, messages: List<JsonObject>, tools: List<ToolSpec>): AssistantTurn {
        val turn = ai.complete(system, messages, tools)
        return turn.copy(
            toolCalls = turn.toolCalls.map { it.copy(input = inFolder(it.input)) },
            // The AI also reads its own calls back later on.
            rawContent = JsonArray(
                turn.rawContent.map { block ->
                    val input = (block as? JsonObject)?.get("input") as? JsonObject
                    if (input == null) block else JsonObject(block + ("input" to inFolder(input)))
                },
            ),
        )
    }

    private fun inFolder(input: JsonObject) = JsonObject(input.mapValues { (name, value) -> if (name in PATHS) fix(value) else value })

    private fun fix(value: JsonElement): JsonElement = when {
        value is JsonArray -> JsonArray(value.map(::fix))
        value is JsonPrimitive && value.isString -> JsonPrimitive(fix(value.content))
        else -> value
    }

    private fun fix(path: String): String {
        val plain = path.trim().trim('/')
        // Nothing, or a stand-in for nothing, means the top.
        if (plain.none { it.isLetterOrDigit() }) return path
        val first = plain.substringBefore('/')
        return when {
            first == folder -> plain
            first.equals(folder, ignoreCase = true) -> folder + plain.drop(first.length)
            else -> "$folder/$plain"
        }
    }

    private companion object {
        /** What the tools call a file or folder. */
        val PATHS = setOf("path", "paths", "from", "to", "folder", "to_folder")
    }
}
