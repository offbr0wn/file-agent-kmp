package dev.fileagent.app.ui

import dev.fileagent.app.chat.ChatItem
import dev.fileagent.app.chat.ChatKind
import dev.fileagent.app.chat.ChatStatus

/**
 * How the chat's saved rows group into turns on screen: which AI text is each turn's reply, which
 * steps line and plan sit inside that reply's card, and which rows aren't drawn on their own.
 *
 * Worked out once per change to the rows (not on every redraw: a plan being applied redraws the
 * chat many times a second), in one pass over the rows.
 */
internal class ChatLayout(
    /** Index of each turn's reply -> its text. Of the AI's texts between two user messages, only the newest is shown. */
    val replyAt: Map<Int, String>,
    /** Reply index -> its finished steps line. */
    val stepsFor: Map<Int, ChatItem>,
    /** Reply index -> index of the plan that came with it. */
    val planFor: Map<Int, Int>,
    /** Rows drawn inside a reply card (or repeating it), so not as rows of their own. */
    val hidden: Set<Int>,
    /** The newest reply: only its choices can be tapped. */
    val lastReply: Int?,
    val lastUser: Int,
    /** The newest "in bin" note, and whether the bin was emptied after it. */
    val lastBinNote: Int,
    val binEmptiedAfter: Boolean,
    /** A key per row that stays the same when an earlier row is dropped, so rows below aren't rebuilt. */
    val keys: List<String>,
) {
    companion object {
        fun of(items: List<ChatItem>, pendingIndex: Int, reviewingOpenPlan: Boolean): ChatLayout {
            val n = items.size
            val keys = ArrayList<String>(n)
            val seen = IntArray(ChatKind.entries.size)
            // For each row: the nearest steps row above it in the same turn.
            val actBefore = IntArray(n)
            var lastUser = -1
            var lastBinNote = -1
            var binEmptiedAfter = false
            val replyAt = HashMap<Int, String>()
            var latest = -1
            var act = -1
            items.forEachIndexed { i, it ->
                keys += "${it.kind.ordinal}:${seen[it.kind.ordinal]++}"
                actBefore[i] = act
                when (it.kind) {
                    ChatKind.Assistant -> if (it.text.isNotBlank()) latest = i
                    ChatKind.User, ChatKind.Plan, ChatKind.Files, ChatKind.Error -> {
                        if (latest >= 0) replyAt[latest] = items[latest].text.trim()
                        latest = -1
                    }
                    else -> {}
                }
                when (it.kind) {
                    ChatKind.User -> {
                        lastUser = i
                        act = -1
                    }
                    ChatKind.Activity -> act = i
                    ChatKind.Note -> if ("in bin" in it.text) {
                        lastBinNote = i
                        binEmptiedAfter = false
                    } else if (lastBinNote >= 0 && it.text.startsWith("Bin emptied")) {
                        binEmptiedAfter = true
                    }
                    else -> {}
                }
            }
            if (latest >= 0) replyAt[latest] = items[latest].text.trim()

            // For each row: the first plan below it in the same turn.
            val planAfter = IntArray(n)
            var plan = -1
            for (i in n - 1 downTo 0) {
                planAfter[i] = plan
                when (items[i].kind) {
                    ChatKind.User -> plan = -1
                    ChatKind.Plan -> plan = i
                    else -> {}
                }
            }

            // Each reply is one card: its finished steps line and its plan's buttons sit inside it,
            // so they aren't drawn again as rows of their own.
            val stepsFor = HashMap<Int, ChatItem>()
            val planFor = HashMap<Int, Int>()
            val hidden = HashSet<Int>()
            replyAt.keys.forEach { r ->
                actBefore[r].takeIf { it >= 0 }?.let { a ->
                    if (items[a].status != ChatStatus.Running) {
                        stepsFor[r] = items[a]
                        hidden += a
                    }
                }
                planAfter[r].takeIf { it >= 0 }?.let { p ->
                    planFor[r] = p
                    // An open plan's full list shows only after Review is tapped.
                    if (!(p == pendingIndex && reviewingOpenPlan)) hidden += p
                    // The "Discarded" note repeats what the reply's plan line already says.
                    if (items[p].status == ChatStatus.Discarded) {
                        items.getOrNull(p + 1)
                            ?.takeIf { it.kind == ChatKind.Note && it.undoAt == null && it.text.startsWith("Discarded") }
                            ?.let { hidden += p + 1 }
                    }
                }
            }
            return ChatLayout(
                replyAt = replyAt,
                stepsFor = stepsFor,
                planFor = planFor,
                hidden = hidden,
                lastReply = replyAt.keys.maxOrNull(),
                lastUser = lastUser,
                lastBinNote = lastBinNote,
                binEmptiedAfter = binEmptiedAfter,
                keys = keys,
            )
        }
    }
}
