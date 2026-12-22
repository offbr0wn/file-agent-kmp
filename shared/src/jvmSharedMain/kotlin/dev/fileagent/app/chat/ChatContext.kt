package dev.fileagent.app.chat

/**
 * Short notes the AI gets before the user's message, so a short answer like "yes" or "junk"
 * always has something to point at. Only the AI reads them; the chat shows what the user typed.
 */
object ChatContext {
    /**
     * What happened in the chat that the AI didn't take part in: Quick sort, Free up space,
     * Apply, Discard, Undo and the app's own replies. [from] is the first item the AI hasn't seen.
     * "" when there is nothing new.
     */
    fun unseen(items: List<ChatItem>, from: Int): String {
        val lines = items.drop(from.coerceIn(0, items.size)).mapNotNull { item ->
            val text = shown(item.text)
            when (item.kind) {
                ChatKind.User -> text.takeIf { it.isNotBlank() }?.let { "The user tapped: \"$it\"" }
                ChatKind.Assistant -> replyLine(item.text)?.let { "The app replied: $it" }
                ChatKind.Note -> text.takeIf { it.isNotBlank() }?.let { "Note in the chat: $it" }
                ChatKind.Plan -> "The app showed a plan card" + (text.takeIf { it.isNotBlank() }?.let { ": $it" } ?: "") +
                    (if (item.status != ChatStatus.Pending) " (${item.status.key})" else "")
                else -> null
            }
        }.takeLast(MAX_UNSEEN)
        if (lines.isEmpty()) return ""
        return "[In the app since your last reply, without you:\n" + lines.joinToString("\n") { "- ${clip(it, LINE)}" } + "]"
    }

    /**
     * Where the chat stands: its folders, what the last reply asked or offered, and whether a plan
     * is waiting. Tells the AI that a short answer replies to that offer.
     */
    fun whereWeAre(items: List<ChatItem>, places: List<String>, planChanges: Int): String {
        val parts = mutableListOf<String>()
        parts += when (places.size) {
            0 -> "This chat has no folders yet."
            1 -> "This chat's only folder is ${places[0]}: use it, never ask which folder."
            else -> "This chat's folders: ${places.joinToString()}."
        }
        val last = items.lastOrNull { it.kind == ChatKind.Assistant || it.kind == ChatKind.User }
        if (last?.kind == ChatKind.Assistant) {
            val offer = offer(last.text)
            if (offer != null) {
                parts += "The last reply $offer A short answer (yes, ok, sure, do it, that one) means: do it now. " +
                    "If several things were offered, do the first."
            }
        }
        parts += if (planChanges > 0) "A plan with $planChanges changes is waiting for Apply." else "No plan is waiting."
        return "[Where we are: " + parts.joinToString(" ") + "]"
    }

    /** One line per recent chat, for a new chat, so the AI knows what the user asked before. "" for none. */
    fun recentChats(chats: List<SavedChat>): String {
        val lines = chats.mapNotNull { chat ->
            val asked = chat.items.lastOrNull { it.kind == ChatKind.User }?.text?.let(::shown)?.takeIf { it.isNotBlank() }
                ?: return@mapNotNull null
            val answer = chat.items.lastOrNull { it.kind == ChatKind.Assistant || it.kind == ChatKind.Note }?.let { replyLine(it.text) }
            val where = chat.places.takeIf { it.isNotEmpty() }?.joinToString(prefix = " (", postfix = ")").orEmpty()
            "\"${clip(chat.title, TITLE)}\"$where: last asked \"${clip(asked, ASK)}\"" +
                (answer?.let { " → ${clip(it, ANSWER)}" } ?: "")
        }
        if (lines.isEmpty()) return ""
        return "[The user's recent chats, newest first. Use them to understand short or repeated asks and what they " +
            "usually mean; don't redo them unless asked:\n" + lines.joinToString("\n") { "- $it" } + "]"
    }

    /**
     * The saved facts a chat should hear. A fact that names one of the user's other folders (by its
     * exact name) and none of this chat's is left out; everything else stays. Repeats are dropped.
     */
    fun factsFor(facts: List<String>, chatPlaces: List<String>, allPlaces: List<String>): List<String> {
        fun names(fact: String, place: String) =
            place.isNotBlank() && Regex("(?<![\\p{L}\\p{N}])${Regex.escape(place)}(?![\\p{L}\\p{N}])").containsMatchIn(fact)
        val others = allPlaces.filter { it !in chatPlaces }
        return facts.distinctBy { it.trim().lowercase() }.filter { fact ->
            chatPlaces.any { names(fact, it) } || others.none { names(fact, it) }
        }
    }

    /** What the last reply asked or offered, or null when it did neither. */
    internal fun offer(text: String): String? {
        val choices = text.lines().map { it.trim() }.firstOrNull { it.startsWith("::choices") }
            ?.removePrefix("::choices")?.split('|')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
        val question = shown(text).split(Regex("(?<=[.!?])\\s+")).lastOrNull { it.trim().endsWith("?") }?.trim()
        return when {
            question != null && choices.isNotEmpty() ->
                "asked \"${clip(question, ASK)}\" and offered: ${choices.joinToString(" | ")}."
            question != null -> "asked \"${clip(question, ASK)}\"."
            choices.isNotEmpty() -> "offered: ${choices.joinToString(" | ")}."
            else -> null
        }
    }

    /** A reply as one line: its words, then any choices it offered. */
    private fun replyLine(text: String): String? {
        val words = shown(text)
        val choices = text.lines().map { it.trim() }.firstOrNull { it.startsWith("::choices") }?.removePrefix("::choices")?.trim()
        val line = listOfNotNull(words.takeIf { it.isNotBlank() }, choices?.let { "(choices: $it)" }).joinToString(" ")
        return line.takeIf { it.isNotBlank() }
    }

    /** The words a reply shows, without its "::" lines or bold marks, on one line. */
    private fun shown(text: String) = text.lines()
        .filterNot { it.trimStart().startsWith("::") }
        .joinToString(" ") { it.trim() }
        .replace("**", "")
        .replace(Regex("\\s+"), " ")
        .trim()

    private fun clip(text: String, max: Int) = if (text.length <= max) text else text.take(max - 1).trimEnd() + "…"

    private const val MAX_UNSEEN = 12
    private const val LINE = 240
    private const val TITLE = 40
    private const val ASK = 160
    private const val ANSWER = 160

    /** How many recent chats a new chat hears about. */
    const val RECENT_CHATS = 3
}
