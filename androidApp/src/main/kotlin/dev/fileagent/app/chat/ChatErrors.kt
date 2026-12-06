package dev.fileagent.app.chat

/** What kind of problem a failed AI message hit, so the chat can say it plainly and offer the fix. */
enum class ChatErrorKind {
    /** The key's free plan has no quota at all for this model ("free_tier ... limit: 0"). */
    NoFreeQuota,

    /** A usage limit was hit (429). [ChatError.retryMinutes] says when it resets, if the AI said. */
    LimitReached,

    /** The AI refused the key (401/403). */
    KeyRefused,

    /** The AI's servers are busy or down (5xx). */
    Busy,

    /** Anything else: shown as before, with the full text under Details. */
    Other,
}

data class ChatError(val kind: ChatErrorKind, val retryMinutes: Int? = null)

object ChatErrors {
    private val STATUS = Regex("""^AI error (\d{3}):""")
    private val NO_QUOTA = Regex("""limit:\s*0\b""")
    private val RETRY = Regex("""retry in (?:(\d+)h)?(?:(\d+)m(?!s))?(?:([\d.]+)s)?""", RegexOption.IGNORE_CASE)

    /** Reads the saved error text ("AI error 429: ..."). Our own server's errors stay [ChatErrorKind.Other]. */
    fun read(text: String, ownKey: Boolean = true): ChatError {
        val status = STATUS.find(text)?.groupValues?.get(1)?.toIntOrNull() ?: return ChatError(ChatErrorKind.Other)
        if (!ownKey) return ChatError(ChatErrorKind.Other)
        return when {
            status == 429 && "free_tier" in text && NO_QUOTA.containsMatchIn(text) -> ChatError(ChatErrorKind.NoFreeQuota)
            status == 429 -> ChatError(ChatErrorKind.LimitReached, retryMinutes(text))
            status == 401 || status == 403 -> ChatError(ChatErrorKind.KeyRefused)
            status in 500..599 -> ChatError(ChatErrorKind.Busy)
            else -> ChatError(ChatErrorKind.Other)
        }
    }

    /** "Please retry in 10h2m15.7s" -> 603 minutes, rounded up. Null when the AI didn't say. */
    fun retryMinutes(text: String): Int? {
        val m = RETRY.find(text) ?: return null
        val h = m.groupValues[1].toIntOrNull() ?: 0
        val min = m.groupValues[2].toIntOrNull() ?: 0
        val s = m.groupValues[3].toDoubleOrNull() ?: 0.0
        val total = h * 3600 + min * 60 + s
        if (total <= 0.0) return null
        return kotlin.math.ceil(total / 60).toInt()
    }
}
