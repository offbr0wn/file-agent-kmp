package dev.fileagent.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.fileagent.app.R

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

// ---- drawing ---------------------------------------------------------------------------

/**
 * A whole AI reply: text, cards of blocks, file cards and choices.
 * [onChoice] sends a tapped choice as the user's message; null shows choices greyed out.
 */
@Composable
internal fun ReplyContent(text: String, onChoice: ((String) -> Unit)? = null) {
    val parts = remember(text) { ReplyBlocks.parse(text) }
    Column(verticalArrangement = Arrangement.spacedBy(SuiSpace.inner)) {
        parts.forEach { part ->
            when (part) {
                is ReplyPart.Text -> RichText(part.text)
                is ReplyPart.Card -> BlockCard(part.blocks)
                is ReplyPart.File -> FileBlock(part.block)
                is ReplyPart.Choices -> ChoiceButtons(part.options, onChoice, closed = part == parts.last())
            }
        }
    }
}

@Composable
private fun BlockCard(blocks: List<ReplyBlock>) {
    val c = LocalSui.current
    Column(
        // Blocks sit straight in the reply card: no box of their own.
        Modifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        blocks.forEach { b ->
            when (b) {
                is ReplyBlock.Stat -> StatBlock(b)
                is ReplyBlock.Bar -> BarBlock(b)
                is ReplyBlock.Sizes -> SizesBlock(b)
                is ReplyBlock.Folders -> FoldersBlock(b)
                is ReplyBlock.Done -> DoneBlock(b)
                is ReplyBlock.Warn -> WarnBlock(b)
                is ReplyBlock.Tags -> TagsBlock(b)
                is ReplyBlock.File, is ReplyBlock.Choices -> Unit
            }
        }
    }
}

@Composable
private fun Headline(big: String, small: String) {
    val c = LocalSui.current
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            big,
            style = SuiType.display.copy(fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold),
            color = c.text,
        )
        if (small.isNotEmpty()) Text(small, style = SuiType.bodySm, color = c.textSub)
    }
}

@Composable
private fun StatBlock(b: ReplyBlock.Stat) = Headline(b.big, b.small)

/** Colours for the kinds in a bar, told apart by lightness as well as hue. */
@Composable
private fun barColors(): List<Color> {
    val c = LocalSui.current
    val dark = c.page.luminance() < 0.5f
    return listOf(
        c.primary,
        c.accent,
        if (dark) c.successDark else Color(0xFF1FA463),
        if (dark) Color(0xFF6B6B6B) else Color(0xFFA3A19C),
        c.brandDark,
        c.infoDark,
    )
}

@Composable
private fun BarBlock(b: ReplyBlock.Bar) {
    val c = LocalSui.current
    val colors = barColors()
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(6.dp)), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            b.items.forEachIndexed { i, (_, n) ->
                Box(Modifier.weight(n.toFloat()).fillMaxHeight().background(colors[i % colors.size]))
            }
        }
        b.items.chunked(2).forEachIndexed { row, pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                pair.forEachIndexed { j, (label, n) ->
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(colors[(row * 2 + j) % colors.size]))
                        Text(
                            label,
                            style = SuiType.bodySm,
                            color = c.text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).padding(start = 8.dp),
                        )
                        Text("$n", style = SuiType.bodySm.copy(fontWeight = FontWeight.SemiBold), color = c.text)
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun SizesBlock(b: ReplyBlock.Sizes) {
    val c = LocalSui.current
    val max = b.items.maxOf { it.bytes }.coerceAtLeast(1.0)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        b.items.forEachIndexed { i, item ->
            val ext = item.name.substringAfterLast('.', "")
            val grow = rememberGrowOnce(i * GROW_STAGGER_MS)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(36.dp).clip(SuiShape.control).background(c.tile), contentAlignment = Alignment.Center) {
                    Icon(iconForExtension(ext), null, tint = c.textSub, modifier = Modifier.size(20.dp))
                }
                Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row {
                        Text(
                            item.name,
                            style = SuiType.bodySm.copy(fontWeight = FontWeight.Medium),
                            color = c.text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            item.size,
                            style = SuiType.bodySm.copy(fontWeight = FontWeight.SemiBold),
                            color = c.text,
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                    Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(c.tile)) {
                        Box(
                            Modifier.fillMaxWidth((item.bytes / max).toFloat().coerceIn(0.02f, 1f) * grow).height(6.dp)
                                .clip(CircleShape).background(c.primary),
                        )
                    }
                }
            }
        }
    }
}

/** Opens a folder in the Files tab. */
val LocalFolderOpener = compositionLocalOf<((String) -> Unit)?> { null }

@Composable
private fun FoldersBlock(b: ReplyBlock.Folders) {
    val c = LocalSui.current
    val colors = barColors()
    val openFolder = LocalFolderOpener.current
    val total = b.rows.sumOf { it.bytes }.coerceAtLeast(1.0)
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Headline(b.total, b.small)
        val grow = rememberGrowOnce()
        Row(
            Modifier.fillMaxWidth().height(14.dp).revealFromStart(grow).clip(RoundedCornerShape(7.dp)),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            b.rows.forEachIndexed { i, row ->
                // A sliver for tiny folders, so every colour in the list shows up in the bar.
                Box(Modifier.weight((row.bytes / total).toFloat().coerceAtLeast(0.012f)).fillMaxHeight().background(colors[i % colors.size]))
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            b.rows.forEachIndexed { i, row ->
                val share = row.bytes / total * 100
                val canOpen = row.path != null && openFolder != null
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(SuiShape.control)
                        .then(
                            if (canOpen) {
                                Modifier.clickable(onClickLabel = stringResource(R.string.chat_open, row.name)) { openFolder?.invoke(row.path!!) }
                            } else {
                                Modifier
                            },
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(36.dp).clip(SuiShape.control).background(c.tile), contentAlignment = Alignment.Center) {
                        Icon(
                            if (row.path != null) Icons.Outlined.Folder else Icons.Outlined.InsertDriveFile,
                            null,
                            tint = colors[i % colors.size],
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(
                            row.name,
                            style = SuiType.bodySm.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium),
                            color = c.text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (row.small.isNotEmpty()) Text(row.small, style = SuiType.bodySm, color = c.textSub, maxLines = 1)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(row.size, style = SuiType.bodySm.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold), color = c.text)
                        Text(if (share >= 1) "${share.toInt()}%" else "<1%", style = SuiType.bodySm, color = c.textSub)
                    }
                    Box(Modifier.width(24.dp), contentAlignment = Alignment.CenterEnd) {
                        if (canOpen) Icon(Icons.Outlined.KeyboardArrowRight, null, tint = c.textSub, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(c.stroke))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val warn = b.problem.isNotEmpty()
            Icon(
                if (warn) Icons.Outlined.ErrorOutline else Icons.Outlined.Check,
                null,
                tint = if (warn) c.errorDark else c.textSub,
                modifier = Modifier.size(16.dp),
            )
            Text(
                if (warn) b.problem else stringResource(R.string.chat_block_folders_all),
                style = SuiType.bodySm.copy(fontSize = 13.sp),
                color = c.textSub,
            )
        }
    }
}

@Composable
private fun DoneBlock(b: ReplyBlock.Done) {
    val c = LocalSui.current
    val green = if (c.page.luminance() < 0.5f) c.successDark else Color(0xFF15803D)
    val track = c.tile
    val label = stringResource(R.string.chat_block_done, b.done, b.total)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(56.dp).semantics { contentDescription = label }) {
            val w = 6.dp.toPx()
            val inset = w / 2
            val arc = Size(size.width - w, size.height - w)
            drawArc(track, 0f, 360f, false, Offset(inset, inset), arc, style = Stroke(w))
            drawArc(green, -90f, 360f * b.done / b.total, false, Offset(inset, inset), arc, style = Stroke(w, cap = StrokeCap.Round))
            if (b.done == b.total) {
                val s = size.width
                val path = androidx.compose.ui.graphics.Path().apply {
                    moveTo(s * 0.36f, s * 0.51f)
                    lineTo(s * 0.46f, s * 0.61f)
                    lineTo(s * 0.65f, s * 0.41f)
                }
                drawPath(path, green, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
            }
        }
        Spacer(Modifier.width(14.dp))
        Headline(b.title, b.small)
    }
}

@Composable
private fun WarnBlock(b: ReplyBlock.Warn) {
    val c = LocalSui.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(44.dp).clip(SuiShape.control).background(c.errorLighter), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.ErrorOutline, null, tint = c.errorDark, modifier = Modifier.size(22.dp))
        }
        Column(Modifier.padding(start = 12.dp)) {
            Text(b.title, style = SuiType.label.copy(fontWeight = FontWeight.Bold, fontSize = 18.sp), color = c.text)
            if (b.small.isNotEmpty()) Text(b.small, style = SuiType.bodySm, color = c.textSub)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TagsBlock(b: ReplyBlock.Tags) {
    val c = LocalSui.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        b.tags.forEach { tag ->
            Text(
                tag,
                style = SuiType.bodySm.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
                color = c.textSub,
                modifier = Modifier.clip(SuiShape.pill).background(c.tile).padding(horizontal = 10.dp, vertical = 3.dp),
            )
        }
    }
}

@Composable
private fun FileBlock(b: ReplyBlock.File) {
    val c = LocalSui.current
    val viewFile = LocalFileViewer.current
    val name = b.path.substringAfterLast('/')
    val place = b.path.substringBefore('/', "")
    val ext = name.substringAfterLast('.', "")
    Row(
        Modifier.fillMaxWidth().clip(SuiShape.row).background(c.tile)
            .clickable(onClickLabel = stringResource(R.string.chat_open, name)) { viewFile(b.path) }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).clip(SuiShape.control).background(c.tile), contentAlignment = Alignment.Center) {
            Icon(iconForExtension(ext), null, tint = c.textSub, modifier = Modifier.size(20.dp))
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(name, style = SuiType.labelSm, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val meta = listOf(place, b.meta).filter { it.isNotEmpty() }.joinToString(" · ")
            if (meta.isNotEmpty()) Text(meta, style = SuiType.bodySm, color = c.textSub, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, tint = c.textSub, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun ChoiceButtons(options: List<String>, onChoice: ((String) -> Unit)?, closed: Boolean = false) {
    val c = LocalSui.current
    // Answers as plain rows split by thin lines, each with an orange arrow, inside the reply card.
    // [closed]: the choices end the reply, so a line sits right under the last row too (the reply
    // card leaves out its own line then); otherwise the gap below the last row looked doubled.
    Column(Modifier.fillMaxWidth()) {
        options.forEach { option ->
            Box(Modifier.fillMaxWidth().height(1.dp).background(c.stroke))
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .clickable(enabled = onChoice != null) { onChoice?.invoke(option) }
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    option,
                    style = SuiType.labelSm,
                    color = if (onChoice != null) c.text else c.textSoft,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    Icons.AutoMirrored.Outlined.ArrowForward,
                    null,
                    tint = if (onChoice != null) c.brand else c.textSoft,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        if (closed) Box(Modifier.fillMaxWidth().height(1.dp).background(c.stroke))
    }
}

/** Size bars grow one after another, this far apart. */
private const val GROW_STAGGER_MS = 90
