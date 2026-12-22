package dev.fileagent.app.chat

/**
 * Visual blocks inside an AI reply. The AI writes a line like `::stat 4.2 GB | in 4 big files`
 * and the app draws it. Fields are split by " | ". Unknown or broken lines show as text.
 */
sealed interface ReplyBlock {
    /** A big headline number or phrase, with a short line under it. */
    data class Stat(val big: String, val small: String) : ReplyBlock

    /** Counts by kind, drawn as one coloured bar with a legend. */
    data class Bar(val items: List<Pair<String, Int>>) : ReplyBlock

    /** Files with their sizes, drawn as size bars. */
    data class Sizes(val items: List<SizeItem>) : ReplyBlock

    /**
     * How much space each folder takes, with real totals from the folder_sizes tool.
     * [problem] is set when some folders couldn't be counted.
     */
    data class Folders(val total: String, val small: String, val rows: List<FolderRow>, val problem: String) : ReplyBlock

    /** One file the user can tap to open. */
    data class File(val path: String, val meta: String) : ReplyBlock

    /** A finished job: [done] of [total], a title like "38 moved" and a short line. */
    data class Done(val done: Int, val total: Int, val title: String, val small: String) : ReplyBlock

    /** Something went wrong. */
    data class Warn(val title: String, val small: String) : ReplyBlock

    /** Small labels, like "Nothing deleted". */
    data class Tags(val tags: List<String>) : ReplyBlock

    /** Answers the user can tap instead of typing. */
    data class Choices(val options: List<String>) : ReplyBlock
}

data class SizeItem(val name: String, val size: String, val bytes: Double)

/** A row of the folder sizes card. [path] is null for rows that aren't one folder ("Loose files"). */
data class FolderRow(val name: String, val path: String?, val size: String, val bytes: Double, val small: String)

/** A piece of a reply: plain text, a card of visual blocks, a file card, or choices. */
sealed interface ReplyPart {
    data class Text(val text: String) : ReplyPart

    /** Blocks written one after another share one card. */
    data class Card(val blocks: List<ReplyBlock>) : ReplyPart

    data class File(val block: ReplyBlock.File) : ReplyPart

    data class Choices(val options: List<String>) : ReplyPart
}

object ReplyBlocks {
    private val sizeRe = Regex("^(.*\\S)\\s+([\\d.,]+)\\s*(B|KB|MB|GB|TB)$", RegexOption.IGNORE_CASE)
    private val folderRe = Regex("^(\\+?)(.*\\S)\\s+([\\d.,]+)\\s*(B|KB|MB|GB|TB)(?:\\s*·\\s*(.*))?$", RegexOption.IGNORE_CASE)
    private val countRe = Regex("^(.*\\S)\\s+(\\d[\\d,]*)$")
    private val doneRe = Regex("^(\\d[\\d,]*)\\s*(?:of|/)\\s*(\\d[\\d,]*)\\s*(.*)$", RegexOption.IGNORE_CASE)

    /** The block a line stands for, or null if it is ordinary text. */
    fun block(line: String): ReplyBlock? {
        val t = line.trim()
        if (!t.startsWith("::")) return null
        val name = t.drop(2).substringBefore(' ').lowercase()
        val fields = t.drop(2).substringAfter(' ', "").split("|").map { it.trim() }.filter { it.isNotEmpty() }
        if (fields.isEmpty()) return null
        return when (name) {
            "stat" -> ReplyBlock.Stat(fields[0], fields.getOrElse(1) { "" })
            "bar" -> fields.mapNotNull { f ->
                countRe.find(f)?.let { it.groupValues[1] to (it.groupValues[2].replace(",", "").toIntOrNull() ?: return@let null) }
            }.filter { it.second > 0 }.takeIf { it.isNotEmpty() }?.let { ReplyBlock.Bar(it) }
            "sizes" -> fields.mapNotNull { f ->
                sizeRe.find(f)?.let {
                    val n = it.groupValues[2].replace(",", "").toDoubleOrNull() ?: return@let null
                    val unit = it.groupValues[3].uppercase()
                    SizeItem(it.groupValues[1], "${it.groupValues[2]} $unit", n * unitBytes(unit))
                }
            }.takeIf { it.isNotEmpty() }?.let { ReplyBlock.Sizes(it) }
            "folders" -> folders(fields)
            "file" -> ReplyBlock.File(fields[0], fields.getOrElse(1) { "" })
            "done" -> doneRe.find(fields[0])?.let {
                val done = it.groupValues[1].replace(",", "").toInt()
                val total = it.groupValues[2].replace(",", "").toInt()
                val rest = it.groupValues[3].trim()
                if (total <= 0) return@let null
                ReplyBlock.Done(
                    done.coerceAtMost(total),
                    total,
                    if (rest.isEmpty()) "$done of $total" else "$done $rest",
                    fields.getOrElse(1) { "" },
                )
            }
            "warn" -> ReplyBlock.Warn(fields[0], fields.getOrElse(1) { "" })
            "tags" -> ReplyBlock.Tags(fields)
            "choices" -> ReplyBlock.Choices(fields.take(4))
            else -> null
        }
    }

    /** `::folders 6.3 GB · in Download · 858 files | Download/Seal 3.6 GB · 412 files | +Loose files 2 MB · 5 files | !problem` */
    private fun folders(fields: List<String>): ReplyBlock? {
        val head = fields[0]
        val rows = fields.drop(1).filter { !it.startsWith("!") }.mapNotNull { f ->
            folderRe.find(f)?.let {
                val n = it.groupValues[3].replace(",", "").toDoubleOrNull() ?: return@let null
                val unit = it.groupValues[4].uppercase()
                val other = it.groupValues[1] == "+"
                val label = it.groupValues[2]
                FolderRow(
                    name = if (other) label else label.trimEnd('/').substringAfterLast('/'),
                    path = if (other) null else label.trim('/'),
                    size = "${it.groupValues[3]} $unit",
                    bytes = n * unitBytes(unit),
                    small = it.groupValues[5].trim(),
                )
            }
        }
        if (rows.isEmpty()) return null
        val problem = fields.drop(1).firstOrNull { it.startsWith("!") }?.drop(1)?.trim().orEmpty()
        return ReplyBlock.Folders(head.substringBefore(" · ").trim(), head.substringAfter(" · ", "").trim(), rows, problem)
    }

    /** Splits a reply into text and blocks, in order. */
    fun parse(text: String): List<ReplyPart> {
        val out = mutableListOf<ReplyPart>()
        val buf = mutableListOf<String>()
        val card = mutableListOf<ReplyBlock>()
        fun flushText() {
            val s = buf.joinToString("\n").trim()
            if (s.isNotEmpty()) out += ReplyPart.Text(s)
            buf.clear()
        }
        fun flushCard() {
            if (card.isNotEmpty()) out += ReplyPart.Card(card.toList())
            card.clear()
        }
        text.lines().forEach { raw ->
            val b = block(raw)
            when {
                b == null && raw.trim().startsWith("::") -> {
                    // A block we can't draw: keep its words, drop the marker.
                    flushCard()
                    buf += raw.trim().drop(2).substringAfter(' ', "").replace(" | ", ", ")
                }
                b == null -> {
                    if (raw.isBlank() && card.isNotEmpty()) return@forEach
                    flushCard()
                    buf += raw
                }
                b is ReplyBlock.File -> {
                    flushText()
                    flushCard()
                    out += ReplyPart.File(b)
                }
                b is ReplyBlock.Choices -> {
                    flushText()
                    flushCard()
                    out += ReplyPart.Choices(b.options)
                }
                else -> {
                    flushText()
                    card += b
                }
            }
        }
        flushText()
        flushCard()
        return out
    }

    /** A label written while the plan was waiting, like "Nothing moved yet" or "Not applied". */
    private val waitingTag = Regex("\\b(yet|not applied|waiting|pending|to review)\\b", RegexOption.IGNORE_CASE)

    /** A sentence telling the user to tap the plan's buttons, like "Tap apply to make the move." */
    private val tapSentence = Regex(
        "[^.!?\\n]*\\b(tap|press|hit)\\b[^.!?\\n]*\\b(apply|review|move files|rename files|delete files)\\b[^.!?\\n]*[.!?]?",
        RegexOption.IGNORE_CASE,
    )

    /**
     * The reply once its plan is applied or discarded. The AI writes the reply while the plan
     * still waits, so labels like "Nothing moved yet" and "Tap apply to make the move" go stale;
     * they are dropped here. The plan line under the reply says what happened.
     */
    fun settled(text: String): String = text.lines().mapNotNull { raw ->
        when (val b = block(raw)) {
            is ReplyBlock.Tags -> b.tags.filterNot { waitingTag.containsMatchIn(it) }
                .takeIf { it.isNotEmpty() }?.let { "::tags " + it.joinToString(" | ") }
            null -> if (raw.trim().startsWith("::")) {
                raw
            } else {
                val kept = tapSentence.replace(raw, "").replace(Regex(" {2,}"), " ").trimEnd()
                if (kept.isBlank() && raw.isNotBlank()) null else kept
            }
            else -> raw
        }
    }.joinToString("\n")

    /** The reply as plain words, for copying and reading aloud. */
    fun plain(text: String): String = text.lines().joinToString("\n") { raw ->
        when (val b = block(raw)) {
            null -> raw.trim().let { if (it.startsWith("::")) it.drop(2).substringAfter(' ', "").replace(" | ", ", ") else raw }
            is ReplyBlock.Stat -> listOf(b.big, b.small).filter { it.isNotEmpty() }.joinToString(", ")
            is ReplyBlock.Bar -> b.items.joinToString(", ") { "${it.first} ${it.second}" }
            is ReplyBlock.Sizes -> b.items.joinToString(", ") { "${it.name} ${it.size}" }
            is ReplyBlock.Folders -> (listOf("${b.total} ${b.small}".trim()) + b.rows.map { "${it.name} ${it.size}" }).joinToString(", ")
            is ReplyBlock.File -> listOf(b.path.substringAfterLast('/'), b.meta).filter { it.isNotEmpty() }.joinToString(", ")
            is ReplyBlock.Done -> listOf(b.title, b.small).filter { it.isNotEmpty() }.joinToString(", ")
            is ReplyBlock.Warn -> listOf(b.title, b.small).filter { it.isNotEmpty() }.joinToString(", ")
            is ReplyBlock.Tags -> b.tags.joinToString(", ")
            is ReplyBlock.Choices -> b.options.joinToString(", ")
        }
    }.replace("**", "").replace("`", "")

    private fun unitBytes(unit: String): Double = when (unit) {
        "KB" -> 1e3
        "MB" -> 1e6
        "GB" -> 1e9
        "TB" -> 1e12
        else -> 1.0
    }
}
