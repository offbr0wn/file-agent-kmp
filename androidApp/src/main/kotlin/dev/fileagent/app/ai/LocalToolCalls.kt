package dev.fileagent.app.ai

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Reads Gemma's tool calls ourselves when LiteRT-LM's own reader gives up on them.
 *
 * Gemma writes a call as `<|tool_call>call:list_dir{path:<|"|>Download<|"|>}<tool_call|>`, with
 * `<|"|>` around strings. The library rejects some of these, for example an empty string
 * (`path:<|"|><|"|>`), and the whole reply is lost. Its error text carries the model's full
 * reply, so the calls can still be read from there. A string the model opened but never closed
 * (`path:<|"|>}`) is read up to the end of its value.
 */
object LocalToolCalls {
    /** A model reply read back from a parse error: any text, and the calls in it. */
    data class Recovered(val text: String, val calls: List<Pair<String, JsonObject>>)

    private const val QUOTE = "<|\"|>"
    private const val CALL_END = "<tool_call|>"
    private val CALL = Regex("""call:([A-Za-z_][A-Za-z0-9_]*)\s*\{""")
    private val CALL_BLOCK = Regex("""<\|tool_call>.*?(<tool_call\|>|$)""", RegexOption.DOT_MATCHES_ALL)

    /** Gemma's own markers, like `<end_of_turn>` or `<|"|>`, which can leak into a reply and show as odd text. */
    private val MARKERS = Regex("""<\|[^<>\s]{0,24}>|<[a-z_]{1,24}\|>|<(?:start_of_turn|end_of_turn|eos|bos|pad)>(?:model|user)?""")

    /** A reply's text with Gemma's markers taken out. */
    fun cleanText(text: String): String = text.replace(MARKERS, "").trim()

    /** True when [error] is LiteRT-LM failing to read the model's tool calls. */
    fun isParseError(error: Throwable): Boolean = generateSequence(error) { it.cause }
        .any { it.message.orEmpty().contains("parse tool calls", ignoreCase = true) }

    /** The calls in a LiteRT-LM parse error, or null when none can be read. */
    fun recover(error: Throwable): Recovered? = generateSequence(error) { it.cause }
        .firstNotNullOfOrNull { e -> e.message?.let(::recover) }

    fun recover(message: String): Recovered? {
        val reply = message.substringAfter("full response:", message).substringBefore("\nerror:")
        val calls = CALL.findAll(reply).mapNotNull { m ->
            val body = runCatching { Reader(reply, m.range.last + 1).readObjectBody() }.getOrNull() ?: return@mapNotNull null
            m.groupValues[1] to body
        }.toList()
        if (calls.isEmpty()) return null
        val text = if ("full response:" in message) reply.replace(CALL_BLOCK, "").trim() else ""
        return Recovered(text, calls)
    }

    /** A forgiving reader for the inside of `{...}` in Gemma's call syntax. */
    private class Reader(private val s: String, private var i: Int) {
        fun readObjectBody(): JsonObject {
            val out = linkedMapOf<String, JsonElement>()
            while (true) {
                skipSpace()
                if (i >= s.length) error("unclosed")
                if (s[i] == '}') {
                    i++
                    return JsonObject(out)
                }
                if (s[i] == ',') {
                    i++
                    continue
                }
                val colon = s.indexOf(':', i)
                if (colon < 0) error("no value")
                val key = s.substring(i, colon).trim().removeSurrounding(QUOTE).trim('"', '\'', ' ')
                i = colon + 1
                out[key] = readValue()
            }
        }

        private fun readValue(): JsonElement {
            skipSpace()
            return when {
                s.startsWith(QUOTE, i) -> JsonPrimitive(readStrings())
                i < s.length && s[i] == '{' -> {
                    i++
                    readObjectBody()
                }
                i < s.length && s[i] == '[' -> readArray()
                else -> bare()
            }
        }

        /**
         * One string, or several in a row with nothing between them, which Gemma writes when it
         * means the literal text `""`. Those are joined, and quote marks inside are dropped.
         */
        private fun readStrings(): String {
            val sb = StringBuilder()
            while (s.startsWith(QUOTE, i)) {
                val start = i + QUOTE.length
                val callEnd = s.indexOf(CALL_END, start).let { if (it < 0) s.length else it }
                val end = s.indexOf(QUOTE, start)
                if (end < 0 || end > callEnd) {
                    // Gemma sometimes opens a string and never closes it (`path:<|"|>Download}`).
                    // Take the text up to where the value would end instead of losing the call.
                    var stop = start
                    while (stop < callEnd && s[stop] !in ",}]") stop++
                    sb.append(s, start, stop)
                    i = stop
                    break
                }
                sb.append(s, start, end)
                i = end + QUOTE.length
            }
            val v = sb.toString()
            return if (v.isNotEmpty() && v.all { it == '"' || it == '\'' }) "" else v
        }

        private fun readArray(): JsonArray {
            i++
            val items = mutableListOf<JsonElement>()
            while (true) {
                skipSpace()
                if (i >= s.length) error("unclosed")
                when (s[i]) {
                    ']' -> {
                        i++
                        return JsonArray(items)
                    }
                    // Gemma sometimes closes a list with `}`. End the list there and leave the `}`
                    // to close the call; reading on would add empty items for ever.
                    '}' -> return JsonArray(items)
                    ',' -> i++
                    else -> {
                        val at = i
                        items += readValue()
                        if (i == at) error("stuck")
                    }
                }
            }
        }

        private fun bare(): JsonElement {
            val start = i
            while (i < s.length && s[i] !in ",}]") i++
            val raw = s.substring(start, i).trim()
            return when {
                raw == "null" -> JsonNull
                raw == "true" || raw == "false" -> JsonPrimitive(raw.toBoolean())
                raw.toLongOrNull() != null -> JsonPrimitive(raw.toLong())
                raw.toDoubleOrNull() != null -> JsonPrimitive(raw.toDouble())
                else -> JsonPrimitive(raw.trim('"', '\''))
            }
        }

        private fun skipSpace() {
            while (i < s.length && s[i].isWhitespace()) i++
        }
    }
}

/** The on-phone AI could not finish a reply. Its message is safe to show; the library's own text is in [cause]. */
class LocalAiException(cause: Throwable) : Exception("The on-phone AI got mixed up. Send your message again, or start a new chat.", cause)
