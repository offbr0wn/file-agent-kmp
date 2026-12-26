package dev.fileagent.desktop.ai

import dev.fileagent.llm.AssistantTurn
import dev.fileagent.llm.LlmClient
import dev.fileagent.llm.ToolSpec
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Puts right two slips the small AI on this computer makes with paths, before anything else sees them:
 * - It leaves out the name every path starts with: "Invoices" for "Downloads/Invoices". Where a chat is
 *   about one [folder], that can only mean inside it. (Null: the chat is about several.)
 * - It moves a file "to" a folder without the file's name, which would rename contract.pdf to "Invoices".
 */
class SmallAiPaths(private val ai: LlmClient, private val folder: String?) : LlmClient {
    override suspend fun complete(system: String, messages: List<JsonObject>, tools: List<ToolSpec>): AssistantTurn {
        val turn = ai.complete(system, messages, tools)
        return turn.copy(
            toolCalls = turn.toolCalls.map { it.copy(input = right(it.input)) },
            // The AI also reads its own calls back later on.
            rawContent = JsonArray(
                turn.rawContent.map { block ->
                    val input = (block as? JsonObject)?.get("input") as? JsonObject
                    if (input == null) block else JsonObject(block + ("input" to right(input)))
                },
            ),
        )
    }

    private fun right(input: JsonObject): JsonObject {
        val inside = JsonObject(input.mapValues { (name, value) -> fix(name, value) })
        val file = inside.text("from")?.trimEnd('/')?.substringAfterLast('/') ?: return inside
        val to = inside.text("to")?.trimEnd('/') ?: return inside
        val losesItsEnding = ENDING.containsMatchIn(file) && '.' !in to.substringAfterLast('/')
        return if (losesItsEnding) JsonObject(inside + ("to" to JsonPrimitive("$to/$file"))) else inside
    }

    private fun JsonObject.text(name: String) = (get(name) as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun fix(name: String, value: JsonElement): JsonElement = when {
        name !in PATHS || folder == null -> value
        // Several paths in one text, split where the tools split it.
        name == LIST && value is JsonPrimitive && value.isString ->
            JsonPrimitive(value.content.split(',', '\n').filter { it.isNotBlank() }.joinToString("\n") { fix(it) })
        else -> fix(value)
    }

    private fun fix(value: JsonElement): JsonElement = when {
        value is JsonArray -> JsonArray(value.map(::fix))
        value is JsonPrimitive && value.isString -> JsonPrimitive(fix(value.content))
        else -> value
    }

    private fun fix(path: String): String {
        if (folder == null) return path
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
        const val LIST = "paths"

        /** What the tools call a file or folder. */
        val PATHS = setOf("path", LIST, "from", "to", "folder", "to_folder")

        /** ".pdf" or ".mp4", but not the ".2024" of a folder called Photos.2024. */
        val ENDING = Regex("""\.(?=\w*[A-Za-z])\w{1,5}$""")
    }
}
