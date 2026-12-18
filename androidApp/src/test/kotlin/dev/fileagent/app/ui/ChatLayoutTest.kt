package dev.fileagent.app.ui

import dev.fileagent.app.chat.ChatItem
import dev.fileagent.app.chat.ChatKind
import dev.fileagent.app.chat.ChatStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class ChatLayoutTest {
    private fun item(kind: ChatKind, text: String = "", status: ChatStatus = ChatStatus.None) = ChatItem(kind, text, status)

    @Test
    fun replyCardTakesItsStepsAndPlan() {
        val items = listOf(
            item(ChatKind.User, "tidy"),
            item(ChatKind.Activity, "list Download", ChatStatus.Done),
            item(ChatKind.Assistant, "Here is a plan"),
            item(ChatKind.Plan, "Move 2", ChatStatus.Discarded),
            item(ChatKind.Note, "Discarded the plan"),
        )
        val l = ChatLayout.of(items, pendingIndex = -1, reviewingOpenPlan = false)
        assertEquals(mapOf(2 to "Here is a plan"), l.replyAt)
        assertEquals(items[1], l.stepsFor[2])
        assertEquals(mapOf(2 to 3), l.planFor)
        assertEquals(setOf(1, 3, 4), l.hidden)
        assertEquals(2, l.lastReply)
    }

    @Test
    fun keysDontShiftWhenAnEarlierRowGoes() {
        val before = listOf(
            item(ChatKind.User, "a"),
            item(ChatKind.Assistant, "first"),
            item(ChatKind.Activity, "x", ChatStatus.Running),
        )
        val after = listOf(item(ChatKind.User, "a"), item(ChatKind.Activity, "x", ChatStatus.Running), item(ChatKind.Assistant, "second"))
        val k1 = ChatLayout.of(before, -1, false).keys
        val k2 = ChatLayout.of(after, -1, false).keys
        // The steps row keeps its key though it moved up one place.
        assertEquals(k1[2], k2[1])
        assertEquals(k2.size, k2.toSet().size)
    }

    /** Same answers as the layout code it replaced, on many random chats. */
    @Test
    fun matchesTheOldLayout() {
        val rnd = Random(7)
        val kinds = ChatKind.entries
        val statuses = ChatStatus.entries
        val notes = listOf("Moved 3", "Discarded the plan", "2 files in bin", "Bin emptied", "")
        repeat(3000) {
            val items = List(rnd.nextInt(0, 30)) {
                val k = kinds[rnd.nextInt(kinds.size)]
                val text = when (k) {
                    ChatKind.Note -> notes[rnd.nextInt(notes.size)]
                    ChatKind.Assistant -> if (rnd.nextInt(5) == 0) " " else "reply $it"
                    else -> "t$it"
                }
                ChatItem(k, text, statuses[rnd.nextInt(statuses.size)], undoAt = if (rnd.nextBoolean()) null else 1L)
            }
            val pending = items.indexOfLast { it.kind == ChatKind.Plan && it.status == ChatStatus.Pending }
            val reviewing = rnd.nextBoolean()
            val got = ChatLayout.of(items, pending, reviewing)
            val want = oldLayout(items, pending, reviewing)
            assertEquals(want.replyAt, got.replyAt)
            assertEquals(want.stepsFor, got.stepsFor)
            assertEquals(want.planFor, got.planFor)
            assertEquals(want.hidden, got.hidden)
            assertEquals(want.lastReply, got.lastReply)
            assertEquals(want.lastUser, got.lastUser)
            assertEquals(want.lastBinNote, got.lastBinNote)
            assertEquals(want.binEmptiedAfter, got.binEmptiedAfter)
            assertTrue(got.keys.size == items.size && got.keys.toSet().size == items.size)
        }
    }

    private class Old(
        val replyAt: Map<Int, String>,
        val stepsFor: Map<Int, ChatItem>,
        val planFor: Map<Int, Int>,
        val hidden: Set<Int>,
        val lastReply: Int?,
        val lastUser: Int,
        val lastBinNote: Int,
        val binEmptiedAfter: Boolean,
    )

    /** The code that used to run in the chat list on every redraw. */
    private fun oldLayout(items: List<ChatItem>, pendingIndex: Int, reviewing: Boolean): Old {
        val lastBinNote = items.indexOfLast { it.kind == ChatKind.Note && "in bin" in it.text }
        val binEmptiedAfter = lastBinNote >= 0 && items.drop(lastBinNote + 1).any { it.kind == ChatKind.Note && it.text.startsWith("Bin emptied") }
        val replyAt = HashMap<Int, String>()
        var latest = ""
        var last = -1
        fun flush() {
            if (last >= 0) replyAt[last] = latest
            latest = ""
            last = -1
        }
        items.forEachIndexed { i, it ->
            when (it.kind) {
                ChatKind.Assistant -> if (it.text.isNotBlank()) {
                    latest = it.text.trim()
                    last = i
                }
                ChatKind.User, ChatKind.Plan, ChatKind.Files, ChatKind.Error -> flush()
                else -> {}
            }
        }
        flush()
        val stepsFor = HashMap<Int, ChatItem>()
        val planFor = HashMap<Int, Int>()
        val hidden = HashSet<Int>()
        replyAt.keys.forEach { r ->
            val turnStart = (r - 1 downTo 0).firstOrNull { items[it].kind == ChatKind.User } ?: -1
            val turnEnd = (r + 1 until items.size).firstOrNull { items[it].kind == ChatKind.User } ?: items.size
            (r - 1 downTo turnStart + 1).firstOrNull { items[it].kind == ChatKind.Activity }?.let { a ->
                if (items[a].status != ChatStatus.Running) {
                    stepsFor[r] = items[a]
                    hidden += a
                }
            }
            (r + 1 until turnEnd).firstOrNull { items[it].kind == ChatKind.Plan }?.let { p ->
                planFor[r] = p
                if (!(p == pendingIndex && reviewing)) hidden += p
                if (items[p].status == ChatStatus.Discarded) {
                    items.getOrNull(p + 1)?.takeIf { it.kind == ChatKind.Note && it.undoAt == null && it.text.startsWith("Discarded") }
                        ?.let { hidden += p + 1 }
                }
            }
        }
        return Old(
            replyAt, stepsFor, planFor, hidden, replyAt.keys.maxOrNull(),
            items.indexOfLast { it.kind == ChatKind.User }, lastBinNote, binEmptiedAfter,
        )
    }
}
