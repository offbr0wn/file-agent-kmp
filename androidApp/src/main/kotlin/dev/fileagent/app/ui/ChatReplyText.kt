package dev.fileagent.app.ui

import dev.fileagent.app.chat.ReplyBlocks
import dev.fileagent.app.chat.ReplyPart
import dev.fileagent.app.chat.ChatItem
import dev.fileagent.app.chat.ChatStatus
import android.speech.tts.TextToSpeech
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.fileagent.app.R

@Composable
internal fun AssistantText(
    text: String,
    speak: ((String) -> Unit)?,
    onReport: ((String, (Boolean) -> Unit) -> Unit)? = null,
    onChoice: ((String) -> Unit)? = null,
    /** The finished steps behind this reply, shown as a small line in the card's footer. */
    steps: ChatItem? = null,
    /** The plan this reply made, shown as a line with its buttons inside the card. */
    plan: ReplyPlan? = null,
) {
    val c = LocalSui.current
    val ctx = LocalContext.current
    var reported by remember(text) { mutableStateOf(false) }
    var ask by remember { mutableStateOf(false) }
    if (ask) {
        AppDialog(
            onDismissRequest = { ask = false },
            containerColor = c.card,
            title = { Text(stringResource(R.string.chat_report_this_reply), style = SuiType.title, color = c.text) },
            text = {
                Text(
                    stringResource(R.string.chat_send_it_to_file_agent),
                    style = SuiType.body,
                    color = c.textSub,
                )
            },
            confirmButton = {
                PillButton(stringResource(R.string.chat_report), {
                    ask = false
                    onReport?.invoke(plainText(text)) { ok ->
                        reported = ok
                        android.widget.Toast.makeText(
                            ctx,
                            ctx.getString(if (ok) R.string.chat_report_sent else R.string.chat_report_failed),
                            android.widget.Toast.LENGTH_SHORT,
                        ).show()
                    }
                }, primary = true, small = true)
            },
            dismissButton = { PillButton(stringResource(R.string.model_cancel), { ask = false }, small = true) },
        )
    }
    val clip = androidx.compose.ui.platform.LocalClipboardManager.current
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                painterResource(R.drawable.ic_logo),
                contentDescription = null,
                tint = Color.Unspecified,
                modifier = Modifier.size(20.dp),
            )
            Text(
                stringResource(R.string.app_name),
                style = SuiType.body.copy(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold),
                color = c.textSub,
            )
        }
        // The whole reply is one flat card: words and blocks, then the plan line, then a quiet
        // footer with the steps and the read aloud / copy / report buttons. No cards inside cards.
        var stepsOpen by remember(steps) { mutableStateOf(false) }
        val stepLines = remember(steps?.text) { steps?.text?.lines()?.filter { it.isNotBlank() }.orEmpty() }
        Column(
            Modifier.fillMaxWidth()
                .cardSurface(c, ReplyBubbleShape, classicEdge = false)
                .padding(start = 16.dp, end = 16.dp, top = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Once the plan is applied or discarded, words written while it waited ("Nothing moved yet") are stale.
            val settled = plan != null && (plan.status == ChatStatus.Applied || plan.status == ChatStatus.Discarded)
            val shown = remember(text, settled) { if (settled) ReplyBlocks.settled(text) else text }
            ReplyContent(shown, onChoice)
            // Choices at the end already close with their own line, so it isn't drawn twice.
            val endsWithChoices = remember(text) { ReplyBlocks.parse(text).lastOrNull() is ReplyPart.Choices }
            if (plan != null) {
                if (!endsWithChoices) ReplyDivider()
                ReplyPlanLine(plan)
                ReplyDivider()
            } else if (!endsWithChoices) {
                ReplyDivider()
            }
            Row(Modifier.fillMaxWidth().padding(bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                if (steps != null && stepLines.isNotEmpty()) {
                    Row(
                        Modifier.heightIn(min = SuiSpace.tapSm).clip(SuiShape.pill).clickable { stepsOpen = !stepsOpen }
                            .padding(end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            if (steps.status == ChatStatus.Failed) Icons.Outlined.Close else Icons.Outlined.Check,
                            null,
                            tint = if (steps.status == ChatStatus.Failed) c.errorDark else c.textSoft,
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            pluralStringResource(R.plurals.chat_n_steps, stepLines.size, stepLines.size),
                            style = SuiType.bodySm.copy(fontSize = 13.sp),
                            color = c.textSoft,
                        )
                        Icon(
                            if (stepsOpen) Icons.Outlined.ExpandMore else Icons.Outlined.KeyboardArrowRight,
                            null,
                            tint = c.textSoft,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                if (speak != null) {
                    FooterButton(Icons.Outlined.VolumeUp, stringResource(R.string.chat_read_aloud), c.textSoft) { speak(plainText(text)) }
                }
                FooterButton(Icons.Outlined.ContentCopy, stringResource(R.string.chat_copy), c.textSoft) {
                    clip.setText(androidx.compose.ui.text.AnnotatedString(plainText(text)))
                }
                if (onReport != null) {
                    FooterButton(
                        Icons.Outlined.Flag,
                        if (reported) stringResource(R.string.chat_reported) else stringResource(R.string.chat_report_reply),
                        if (reported) c.primary else c.textSoft,
                        enabled = !reported,
                    ) { ask = true }
                }
            }
            AnimatedVisibility(stepsOpen, enter = OpenEnter, exit = OpenExit) {
                Box(Modifier.padding(bottom = 14.dp)) { StepLines(stepLines) }
            }
        }
    }
}

/** A plan that came with a reply: what state it is in, and its buttons while it waits. */
internal data class ReplyPlan(
    val status: ChatStatus,
    val reviewing: Boolean,
    val enabled: Boolean,
    val onReview: () -> Unit,
    val onDiscard: () -> Unit,
)

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun ReplyPlanLine(plan: ReplyPlan) {
    val c = LocalSui.current
    // The buttons sit beside the label, or drop under it with big text, never squeezing it.
    androidx.compose.foundation.layout.FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        val (label, color) = when (plan.status) {
            ChatStatus.Applied -> stringResource(R.string.plan_line_done) to c.successDark
            ChatStatus.Discarded -> stringResource(R.string.plan_line_discarded) to c.textSoft
            else -> stringResource(R.string.plan_line_ready) to c.textSub
        }
        Text(label, style = SuiType.bodySm, color = color, modifier = Modifier.padding(end = SuiSpace.inner))
        if (plan.status == ChatStatus.Pending) Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.plan_discard),
                style = SuiType.labelSm,
                color = c.textSub,
                modifier = Modifier.heightIn(min = SuiSpace.tapSm).clip(SuiShape.pill).clickable(enabled = plan.enabled, onClick = plan.onDiscard)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            )
            Spacer(Modifier.width(4.dp))
            PillButton(
                if (plan.reviewing) stringResource(R.string.plan_hide_plan) else stringResource(R.string.plan_review_plan),
                plan.onReview,
                primary = true,
                small = true,
            )
        }
    }
}

@Composable
internal fun ReplyDivider() {
    val c = LocalSui.current
    Box(Modifier.fillMaxWidth().padding(horizontal = 0.dp).height(1.dp).background(c.stroke))
}

@Composable
internal fun FooterButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        Modifier.size(SuiSpace.tapSm).clip(CircleShape).clickable(enabled = enabled, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, tint = tint, modifier = Modifier.size(17.dp)) }
}

/** Your message: an orange bubble with its bottom-right corner tucked in, toward you. */
internal val UserBubbleShape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomEnd = 6.dp, bottomStart = 20.dp)

/** File Agent's reply: a card bubble with its top-left corner tucked in, under the logo. */
internal val ReplyBubbleShape = RoundedCornerShape(topStart = 6.dp, topEnd = 20.dp, bottomEnd = 20.dp, bottomStart = 20.dp)

/** The reply as plain words (no ** marks or block lines), for reading aloud and copying. */
internal fun plainText(text: String) = ReplyBlocks.plain(text)

/**
 * The AI's reply, drawn nicely: paragraphs with space between, "- " and "1." lists with a
 * hanging indent, and **bold** words. Anything else shows as plain text.
 */
@Composable
internal fun RichText(text: String) {
    val c = LocalSui.current
    // Split once per text, not on every redraw (a streaming reply recomposes for each new word).
    val blocks = remember(text) { text.trim().split(ParagraphGap) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        blocks.forEach { block ->
            val lines = block.lines().filter { it.isNotBlank() }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                lines.forEach { raw ->
                    val line = raw.trim().removePrefix("#").removePrefix("#").removePrefix("#").trim().let {
                        if (raw.trim().startsWith("#")) "**$it**" else it
                    }
                    val bullet = BulletLine.find(line)
                    val number = NumberLine.find(line)
                    when {
                        bullet != null -> ListLine("•", bullet.groupValues[1])
                        number != null -> ListLine(number.groupValues[1] + ".", number.groupValues[2])
                        else -> Text(remember(line, c.text) { boldMarks(line, c.text) }, style = SuiType.body, color = c.text)
                    }
                }
            }
        }
    }
}

@Composable
internal fun ListLine(mark: String, body: String) {
    val c = LocalSui.current
    Row(Modifier.fillMaxWidth()) {
        Text(mark, style = SuiType.body.copy(fontWeight = FontWeight.ExtraBold), color = c.primary, modifier = Modifier.width(22.dp))
        Text(remember(body, c.text) { boldMarks(body, c.text) }, style = SuiType.body, color = c.text, modifier = Modifier.weight(1f))
    }
}

// Compiled once: RichText runs them for every line of every reply on screen.
internal val ParagraphGap = Regex("\n\\s*\n")
internal val BulletLine = Regex("^[-*•]\\s+(.*)")
internal val NumberLine = Regex("^(\\d+)[.)]\\s+(.*)")
internal val InlineMarks = Regex("\\*\\*(.+?)\\*\\*|`([^`]+)`")

/** Turns **this** into bold and `this` into a quiet code look. */
internal fun boldMarks(s: String, color: androidx.compose.ui.graphics.Color) = androidx.compose.ui.text.buildAnnotatedString {
    var i = 0
    InlineMarks.findAll(s).forEach { m ->
        append(s.substring(i, m.range.first))
        val bold = m.groups[1]?.value
        if (bold != null) {
            pushStyle(androidx.compose.ui.text.SpanStyle(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, color = color))
            append(bold)
            pop()
        } else {
            pushStyle(androidx.compose.ui.text.SpanStyle(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace))
            append(m.groups[2]!!.value)
            pop()
        }
        i = m.range.last + 1
    }
    append(s.substring(i))
}

/** Phone's text-to-speech, for reading replies aloud. Null until it is ready. */
@Composable
internal fun rememberSpeaker(): ((String) -> Unit)? {
    val ctx = LocalContext.current
    var ready by remember { mutableStateOf(false) }
    val tts = remember { TextToSpeech(ctx.applicationContext) { ready = it == TextToSpeech.SUCCESS } }
    DisposableEffect(Unit) {
        onDispose {
            tts.stop()
            tts.shutdown()
        }
    }
    return if (ready) { text -> tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "reply") } else null
}
