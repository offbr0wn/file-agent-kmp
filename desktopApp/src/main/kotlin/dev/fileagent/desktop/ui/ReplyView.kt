package dev.fileagent.desktop.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.fileagent.app.chat.ReplyBlock
import dev.fileagent.app.chat.ReplyBlocks
import dev.fileagent.app.chat.ReplyPart
import dev.fileagent.desktop.res.Res
import dev.fileagent.desktop.res.done_of
import dev.fileagent.desktop.res.folders_all
import dev.fileagent.desktop.res.percent
import dev.fileagent.desktop.res.under_one_percent
import org.jetbrains.compose.resources.stringResource

/** What can be pressed inside a reply. */
class ReplyActions(val onOpenFile: (String) -> Unit, val onOpenFolder: (String) -> Unit, val onChoice: (String) -> Unit)

/** An answer of the AI: its words, and the small charts and file rows it may write between them. */
@Composable
fun ReplyView(text: String, actions: ReplyActions, canChoose: Boolean) {
    val parts = remember(text) { ReplyBlocks.parse(text) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        parts.forEach { part ->
            when (part) {
                is ReplyPart.Text -> SelectionContainer { Words(part.text) }
                is ReplyPart.Card -> CardBox { Blocks(part.blocks, actions) }
                is ReplyPart.File -> CardBox { FileLine(part.block.path, part.block.meta, actions.onOpenFile) }
                is ReplyPart.Choices -> CardBox { Choices(part.options, canChoose, actions.onChoice) }
            }
        }
    }
}

private val gap = Regex("\n\\s*\n")
private val bullet = Regex("^[-*•]\\s+(.*)")
private val number = Regex("^(\\d+)[.)]\\s+(.*)")
private val marks = Regex("\\*\\*(.+?)\\*\\*|`([^`]+)`")

@Composable
private fun Words(text: String) {
    val style = deskText(14, lineHeight = 21)
    Column(Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        text.trim().split(gap).forEach { block ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                block.lines().filter { it.isNotBlank() }.forEach { raw ->
                    val line = raw.trim().let { if (it.startsWith("#")) "**${it.trimStart('#').trim()}**" else it }
                    val dot = bullet.find(line)
                    val step = number.find(line)
                    val mark = if (dot != null) "•" else step?.let { "${it.groupValues[1]}." }
                    val words = dot?.groupValues?.get(1) ?: step?.groupValues?.get(2) ?: line
                    Row {
                        if (mark !=
                            null
                        ) {
                            Text(
                                mark,
                                Modifier.width(20.dp),
                                style = style.copy(fontWeight = FontWeight.Bold),
                                color = Desk.colors.primary,
                            )
                        }
                        Text(remember(words) { marked(words) }, style = style, color = Desk.colors.text)
                    }
                }
            }
        }
    }
}

/** Turns **this** into bold and `this` into code. */
private fun marked(text: String) = buildAnnotatedString {
    var at = 0
    marks.findAll(text).forEach { mark ->
        append(text.substring(at, mark.range.first))
        val bold = mark.groups[1]?.value
        if (bold != null) {
            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(bold) }
        } else {
            withStyle(SpanStyle(fontFamily = FontFamily.Monospace)) { append(mark.groupValues[2]) }
        }
        at = mark.range.last + 1
    }
    append(text.substring(at))
}

@Composable
private fun Blocks(blocks: List<ReplyBlock>, actions: ReplyActions) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        blocks.forEach { block ->
            when (block) {
                is ReplyBlock.Stat -> Headline(block.big, block.small)
                is ReplyBlock.Bar -> KindsBar(block)
                is ReplyBlock.Sizes -> Sizes(block)
                is ReplyBlock.Folders -> Folders(block, actions.onOpenFolder)
                is ReplyBlock.Done -> DoneRing(block)
                is ReplyBlock.Warn -> Column {
                    Text(block.title, style = deskText(15, FontWeight.Bold), color = Desk.colors.onChip)
                    if (block.small.isNotEmpty()) Small(block.small)
                }
                is ReplyBlock.Tags -> Tags(block.tags)
                is ReplyBlock.File, is ReplyBlock.Choices -> Unit
            }
        }
    }
}

@Composable
private fun Headline(big: String, small: String) = Column {
    Text(big, style = deskText(22, FontWeight.ExtraBold, 28).copy(letterSpacing = (-0.4).sp), color = Desk.colors.text)
    if (small.isNotEmpty()) Small(small)
}

/** The colours of a bar, told apart by lightness as well as hue. */
@Composable
private fun barColors(): List<Color> = with(Desk.colors) { listOf(primary, onBlue, onGreen, textSub, onChip, stroke) }

/** One bar cut into parts by size. */
@Composable
private fun SplitBar(parts: List<Float>) {
    val colors = barColors()
    Row(Modifier.fillMaxWidth().height(12.dp).clip(CircleShape), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        parts.forEachIndexed { i, part -> Box(Modifier.weight(part).fillMaxHeight().background(colors[i % colors.size])) }
    }
}

@Composable
private fun KindsBar(block: ReplyBlock.Bar) {
    val colors = barColors()
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SplitBar(block.items.map { it.second.toFloat() })
        block.items.forEachIndexed { i, (label, count) ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).background(colors[i % colors.size], RoundedCornerShape(3.dp)))
                Line(label, deskText(13), Modifier.weight(1f))
                Line("$count", deskText(13, FontWeight.SemiBold))
            }
        }
    }
}

@Composable
private fun Sizes(block: ReplyBlock.Sizes) {
    val most = block.items.maxOf { it.bytes }.coerceAtLeast(1.0)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        block.items.forEach { item ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                FileTile(FileKind.of(item.name), 30.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Line(item.name, deskText(13, FontWeight.Medium), Modifier.weight(1f))
                        Line(item.size, deskText(13, FontWeight.SemiBold))
                    }
                    Bar((item.bytes / most).toFloat().coerceAtLeast(0.02f))
                }
            }
        }
    }
}

@Composable
private fun Folders(block: ReplyBlock.Folders, onOpen: (String) -> Unit) {
    val total = block.rows.sumOf { it.bytes }.coerceAtLeast(1.0)
    val colors = barColors()
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Headline(block.total, block.small)
        // A sliver for tiny folders, so every colour in the list shows in the bar.
        SplitBar(block.rows.map { (it.bytes / total).toFloat().coerceAtLeast(0.012f) })
        block.rows.forEachIndexed { i, row ->
            val path = row.path
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                    .then(if (path == null) Modifier else Modifier.clickable(role = Role.Button) { onOpen(path) }),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(10.dp).background(colors[i % colors.size], RoundedCornerShape(3.dp)))
                Column(Modifier.weight(1f)) {
                    Line(row.name, deskText(14, FontWeight.Medium))
                    if (row.small.isNotEmpty()) Line(row.small, deskText(12), color = Desk.colors.textSub)
                }
                Column(horizontalAlignment = Alignment.End) {
                    val share = (row.bytes / total * 100).toInt()
                    Line(row.size, deskText(14, FontWeight.SemiBold))
                    val words = if (share >= 1) stringResource(Res.string.percent, share) else stringResource(Res.string.under_one_percent)
                    Line(words, deskText(12), color = Desk.colors.textSub)
                }
            }
        }
        Hairline()
        Small(block.problem.ifEmpty { stringResource(Res.string.folders_all) })
    }
}

@Composable
private fun DoneRing(block: ReplyBlock.Done) {
    val c = Desk.colors
    val label = stringResource(Res.string.done_of, block.done, block.total)
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(48.dp).semantics { contentDescription = label }) {
            val line = 5.dp.toPx()
            val ring = Size(size.width - line, size.height - line)
            drawArc(c.tile, 0f, 360f, false, Offset(line / 2, line / 2), ring, style = Stroke(line))
            val part = 360f * block.done / block.total
            drawArc(c.primary, -90f, part, false, Offset(line / 2, line / 2), ring, style = Stroke(line, cap = StrokeCap.Round))
        }
        Headline(block.title, block.small)
    }
}

@Composable
private fun Tags(tags: List<String>) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        tags.forEach {
            Box(Modifier.background(Desk.colors.tile, CircleShape).padding(horizontal = 10.dp, vertical = 4.dp)) {
                Line(it, deskText(12, FontWeight.Medium), color = Desk.colors.textSub)
            }
        }
    }
}

/** A file the AI found. A click opens it. */
@Composable
fun FileLine(path: String, meta: String, onOpen: (String) -> Unit) {
    val name = path.substringAfterLast('/')
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button) { onOpen(path) }.padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FileTile(FileKind.of(name), 30.dp)
        Column(Modifier.weight(1f)) {
            Line(name, deskText(14, FontWeight.SemiBold))
            Line(
                listOf(pathLabel(path.substringBeforeLast('/', "")), meta).filter {
                    it.isNotEmpty()
                }.joinToString(", "),
                deskText(12),
                color = Desk.colors.textSub,
            )
        }
        Icon(Icons.Forward, null, Modifier.size(15.dp), tint = Desk.colors.textSub)
    }
}

@Composable
private fun Choices(options: List<String>, enabled: Boolean, onChoice: (String) -> Unit) {
    options.forEachIndexed { i, option ->
        if (i > 0) Hairline()
        Row(
            Modifier.fillMaxWidth().clickable(enabled, role = Role.Button) {
                onChoice(option)
            }.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                option,
                Modifier.weight(1f),
                style = deskText(14, FontWeight.SemiBold),
                color = if (enabled) Desk.colors.text else Desk.colors.textSub,
            )
            Icon(Icons.Forward, null, Modifier.size(15.dp), tint = if (enabled) Desk.colors.primary else Desk.colors.textSub)
        }
    }
}
