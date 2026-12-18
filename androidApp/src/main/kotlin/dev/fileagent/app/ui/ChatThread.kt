package dev.fileagent.app.ui

import android.net.Uri
import android.speech.tts.TextToSpeech
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.Undo
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.fileagent.app.ChatItem
import dev.fileagent.app.ChatKind
import dev.fileagent.app.ChatStatus
import dev.fileagent.app.R
import dev.fileagent.app.account.AccountIntent
import dev.fileagent.app.chat.ChatError
import dev.fileagent.app.chat.ChatErrorKind
import dev.fileagent.app.chat.ChatErrors
import dev.fileagent.app.chat.ChatIntent
import dev.fileagent.app.chat.ChatState
import dev.fileagent.app.chat.ChatViewModel
import dev.fileagent.app.chat.SpaceItem
import dev.fileagent.app.chat.undoableChange
import dev.fileagent.app.settings.SettingsIntent

// ---- thread --------------------------------------------------------------------------

@Composable
internal fun Thread(
    chat: ChatUi,
    s: ChatState,
    account: AccountUi,
    settings: SettingsUi,
    speak: ((String) -> Unit)?,
    /** Room under the last message for the message box floating over the chat. */
    bottom: Dp = 0.dp,
    /** Room above the first message for a top bar floating over the chat (Glass). */
    top: Dp = 0.dp,
) {
    val list = rememberLazyListState()
    val pendingIndex = s.items.indexOfLast { it.kind == ChatKind.Plan && it.status == ChatStatus.Pending }
    val openPlan = s.plan
    var expanded by remember(openPlan) { mutableStateOf(false) }
    var reviewing by remember(openPlan) { mutableStateOf(false) }
    // Worked out again only when the rows change, not on every redraw (applying a plan redraws many times a second).
    val layout = remember(s.items, pendingIndex, openPlan != null && reviewing) {
        ChatLayout.of(s.items, pendingIndex, openPlan != null && reviewing)
    }
    val lastBinNote = layout.lastBinNote
    val binEmptiedAfter = layout.binEmptiedAfter

    // A new message (or the AI starting/stopping) glides to the end once.
    LaunchedEffect(s.items.size, s.busy, s.spaceCheck != null) {
        // Wait one frame so the list has laid out the new rows: read now, the count is still the
        // old one and the scroll stops short of them (a picked-files "Move to bin" card stayed
        // hidden below a tall picture grid, so the button seemed to do nothing).
        androidx.compose.runtime.withFrameNanos { }
        val total = list.layoutInfo.totalItemsCount
        if (total > 0) list.animateScrollToItem(total - 1)
    }
    // While a reply streams in, follow it without restarting a scroll animation on every word,
    // and only if the person hasn't scrolled up to read something else.
    val streamed = s.items.lastOrNull()?.text?.length ?: 0
    LaunchedEffect(streamed) {
        val info = list.layoutInfo
        val total = info.totalItemsCount
        val atEnd = (info.visibleItemsInfo.lastOrNull()?.index ?: -1) >= total - 1
        if (total > 0 && atEnd && !list.isScrollInProgress) list.scrollToItem(total - 1)
    }

    // Messages sent from now on lift from the box into place; ones already here when the chat opened don't.
    var liftFrom by remember { mutableIntStateOf(s.items.size) }
    SideEffect { if (s.items.size < liftFrom) liftFrom = s.items.size }

    LazyColumn(
        state = list,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = SuiSpace.page, end = SuiSpace.page, top = SuiSpace.inner + top, bottom = SuiSpace.inner + bottom),
        verticalArrangement = Arrangement.spacedBy(SuiSpace.pad),
    ) {
        val replyAt = layout.replyAt
        val lastReply = layout.lastReply
        val lastUser = layout.lastUser
        val stepsFor = layout.stepsFor
        val planFor = layout.planFor
        val hidden = layout.hidden
        s.items.forEachIndexed { index, item ->
            if (index in hidden) return@forEachIndexed
            val key = layout.keys[index]
            when (item.kind) {
                ChatKind.User -> softItem(key = key, contentType = item.kind) {
                    Box(Modifier.liftIn(index >= liftFrom)) { UserBubble(item.text, item.images) }
                }
                ChatKind.Assistant -> replyAt[index]?.let { text ->
                    val canChoose = index == lastReply && index > lastUser && !s.busy
                    softItem(key = key, contentType = item.kind) {
                        val planItem = planFor[index]?.let { s.items[it] }
                        val planOpen = planFor[index] == pendingIndex && openPlan != null
                        AssistantText(
                            text,
                            speak,
                            onReport = { text, done -> chat.onIntent(ChatIntent.Report(text, done)) },
                            onChoice = if (canChoose) ({ chat.onIntent(ChatIntent.Choose(it)) }) else null,
                            steps = stepsFor[index],
                            plan = planItem?.let {
                                ReplyPlan(
                                    status = if (planOpen) ChatStatus.Pending else it.status,
                                    reviewing = planOpen && reviewing,
                                    enabled = !s.busy && s.applying == null,
                                    onReview = { reviewing = !reviewing },
                                    onDiscard = { chat.onIntent(ChatIntent.DiscardPlan) },
                                )
                            },
                        )
                    }
                }
                ChatKind.Activity -> softItem(key = key, contentType = item.kind, fadeOut = false) { Steps(item) }
                ChatKind.Error -> softItem(key = key, contentType = item.kind) {
                    ErrorRow(
                        item.text,
                        onNewChat = { chat.onIntent(ChatIntent.NewChat) },
                        onGetMessages = { account.onIntent(AccountIntent.OpenUsage) },
                        providerName = s.provider.label,
                        ownKey = s.provider.ownKey,
                        onRetry = { chat.onIntent(ChatIntent.Retry) },
                    )
                }
                ChatKind.Files -> softItem(key = key, contentType = item.kind) {
                    FilesGrid(chat, item.text, item.images, item.picked.toSet(), enabled = !s.busy) {
                        chat.onIntent(ChatIntent.SetPicked(index, it.toList()))
                    }
                }
                ChatKind.Note -> softItem(key = key, contentType = item.kind) {
                    val canEmpty = "in bin" in item.text && index == lastBinNote && !binEmptiedAfter
                    val undoAt = undoableChange(item.undoAt, s.undo)
                    NoteRow(
                        item.text,
                        onEmptyBin = if (canEmpty) ({ settings.onIntent(SettingsIntent.EmptyBin) }) else null,
                        onUndo = if (undoAt != null && !s.busy && s.applying == null) ({ chat.onIntent(ChatIntent.UndoChange(undoAt)) }) else null,
                    )
                }
                // A plan that came with a reply opens from that reply's Review button.
                ChatKind.Plan -> if (index == pendingIndex && openPlan != null && SpaceItem.isSpacePlan(openPlan)) {
                    softItem(key = key, contentType = "spaceOpen", fadeOut = false) {
                        FreeSpaceCard(chat, openPlan, s.selected, enabled = !s.busy && s.applying == null, applying = s.applying)
                    }
                } else if (index == pendingIndex && openPlan != null) {
                    softItem(key = key, contentType = "planOpen", fadeOut = false) {
                        PlanCard(
                            chat,
                            openPlan,
                            s.selected,
                            enabled = !s.busy && s.applying == null,
                            applying = s.applying,
                            expanded = expanded,
                            onExpand = { expanded = !expanded },
                            applyingFraction = s.applyingFraction,
                            canStop = s.applyingCanStop,
                            updated = item.updated,
                        )
                    }
                } else {
                    softItem(key = key, contentType = item.kind, fadeOut = false) { PlanClosed(item) }
                }
            }
        }
        s.spaceCheck?.let { check ->
            // No fade out: the result takes their place while the list scrolls to it, and a fading
            // card there could stay half drawn over the reply.
            softItem(key = "spaceAsk", contentType = ChatKind.User, fadeOut = false) { UserBubble(ChatViewModel.spaceRequest(check.kinds)) }
            softItem(key = "spaceCheck", contentType = "spaceCheck", fadeOut = false) { SpaceChecking(check) }
        }
        if (s.busy && s.items.lastOrNull()?.kind != ChatKind.Assistant) softItem(key = "thinking", contentType = "thinking") { Thinking() }
    }
}

@Composable
internal fun UserBubble(text: String, images: List<String> = emptyList()) {
    val c = LocalSui.current
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (images.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                images.forEach { PictureThumb(java.io.File(it), 120.dp) }
            }
        }
        if (text.isNotBlank()) {
            Box(
                Modifier.widthIn(
                    max = 300.dp,
                ).clip(UserBubbleShape).background(c.bubble).padding(horizontal = SuiSpace.pad, vertical = SuiSpace.inner),
            ) {
                Text(text, style = SuiType.body, color = c.onBubble)
            }
        }
    }
}

/** A sent picture, from the app's storage. */
@Composable
private fun PictureThumb(file: java.io.File, size: androidx.compose.ui.unit.Dp) {
    val c = LocalSui.current
    val ctx = LocalContext.current
    val px = with(LocalDensity.current) { size.roundToPx() }
    val bmp by produceState(peekFileThumb(file, px), file) { value = loadFileThumb(ctx, file, px) }
    Box(Modifier.size(size).clip(SuiShape.row).background(c.tile), contentAlignment = Alignment.Center) {
        bmp?.let {
            Image(
                it,
                contentDescription = stringResource(R.string.chat_picture),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
            ?: Icon(Icons.Outlined.Image, null, tint = c.textSoft)
    }
}

/** A picked picture waiting to be sent, with a small x to remove it. */
@Composable
internal fun PickedThumb(uri: Uri, onRemove: () -> Unit) {
    val c = LocalSui.current
    val ctx = LocalContext.current
    val bmp by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, uri) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { ctx.contentResolver.loadThumbnail(uri, android.util.Size(240, 240), null).asImageBitmap() }.getOrNull()
        }
    }
    Box(Modifier.size(64.dp)) {
        Box(Modifier.fillMaxSize().clip(SuiShape.row).background(c.tile), contentAlignment = Alignment.Center) {
            bmp?.let {
                Image(
                    it,
                    contentDescription = stringResource(R.string.chat_picked_picture),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
                ?: Icon(Icons.Outlined.Image, null, tint = c.textSoft)
        }
        // The x looks small, but the whole top corner (48dp) is the button, so it's easy to hit.
        Box(
            Modifier.align(Alignment.TopEnd).size(SuiSpace.tap).clip(SuiShape.control)
                .clickable(onClickLabel = stringResource(R.string.chat_remove_picture), onClick = onRemove),
            contentAlignment = Alignment.TopEnd,
        ) {
            Box(
                Modifier.padding(4.dp).size(22.dp).clip(CircleShape).background(c.text),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Outlined.Close, stringResource(R.string.chat_remove_picture), tint = c.page, modifier = Modifier.size(14.dp)) }
        }
    }
}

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
private fun ReplyPlanLine(plan: ReplyPlan) {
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
private fun ReplyDivider() {
    val c = LocalSui.current
    Box(Modifier.fillMaxWidth().padding(horizontal = 0.dp).height(1.dp).background(c.stroke))
}

@Composable
private fun FooterButton(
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
private val UserBubbleShape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomEnd = 6.dp, bottomStart = 20.dp)

/** File Agent's reply: a card bubble with its top-left corner tucked in, under the logo. */
internal val ReplyBubbleShape = RoundedCornerShape(topStart = 6.dp, topEnd = 20.dp, bottomEnd = 20.dp, bottomStart = 20.dp)

/** The reply as plain words (no ** marks or block lines), for reading aloud and copying. */
private fun plainText(text: String) = ReplyBlocks.plain(text)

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
private fun ListLine(mark: String, body: String) {
    val c = LocalSui.current
    Row(Modifier.fillMaxWidth()) {
        Text(mark, style = SuiType.body.copy(fontWeight = FontWeight.ExtraBold), color = c.primary, modifier = Modifier.width(22.dp))
        Text(remember(body, c.text) { boldMarks(body, c.text) }, style = SuiType.body, color = c.text, modifier = Modifier.weight(1f))
    }
}

// Compiled once: RichText runs them for every line of every reply on screen.
private val ParagraphGap = Regex("\n\\s*\n")
private val BulletLine = Regex("^[-*•]\\s+(.*)")
private val NumberLine = Regex("^(\\d+)[.)]\\s+(.*)")
private val InlineMarks = Regex("\\*\\*(.+?)\\*\\*|`([^`]+)`")

/** Turns **this** into bold and `this` into a quiet code look. */
private fun boldMarks(s: String, color: androidx.compose.ui.graphics.Color) = androidx.compose.ui.text.buildAnnotatedString {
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

@Composable
private fun Thinking() {
    val c = LocalSui.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        ThinkingDots(c.brand)
        Spacer(Modifier.width(10.dp))
        Text(stringResource(R.string.chat_thinking), style = SuiType.bodySm, color = c.textSoft)
    }
}

/** The AI's tool steps: one quiet line, open on tap. */
@Composable
internal fun Steps(item: ChatItem) {
    val c = LocalSui.current
    var open by remember { mutableStateOf(false) }
    val lines = remember(item.text) { item.text.lines().filter { it.isNotBlank() } }
    val label = when (item.status) {
        ChatStatus.Running -> lines.lastOrNull() ?: stringResource(R.string.chat_working)
        ChatStatus.Failed -> pluralStringResource(R.plurals.chat_stopped_after_steps, lines.size, lines.size)
        else -> pluralStringResource(R.plurals.chat_worked_in_steps, lines.size, lines.size)
    }
    Column(Modifier.fillMaxWidth()) {
        Row(
            // The whole line is the button, full height, so it's easy to hit.
            Modifier.fillMaxWidth().heightIn(min = SuiSpace.tap).clip(SuiShape.control)
                .clickable(enabled = lines.isNotEmpty(), role = Role.Button) { open = !open }.padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when (item.status) {
                // The AI is looking through files: a small glass sweeps over them.
                ChatStatus.Running -> MiniSearchGlass()
                ChatStatus.Failed -> Icon(Icons.Outlined.Close, null, tint = c.errorDark, modifier = Modifier.size(16.dp))
                else -> Icon(Icons.Outlined.Check, null, tint = c.textSoft, modifier = Modifier.size(16.dp))
            }
            Spacer(Modifier.width(8.dp))
            Text(
                label,
                style = SuiType.bodySm,
                color = c.textSoft,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (lines.isNotEmpty()) {
                Icon(
                    if (open) Icons.Outlined.ExpandMore else Icons.Outlined.KeyboardArrowRight,
                    null,
                    tint = c.textSoft,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        AnimatedVisibility(open, enter = OpenEnter, exit = OpenExit) {
            Box(
                Modifier.padding(top = 8.dp),
            ) {
            StepLines(lines)
            }
        }
    }
}

/** The list behind a steps line: the newest 60 steps, scrolling if long. */
@Composable
private fun StepLines(lines: List<String>) {
    val c = LocalSui.current
    Box(
        Modifier.fillMaxWidth().clip(SuiShape.row).background(c.tile).heightIn(max = 240.dp)
            .verticalScroll(rememberScrollState()).padding(SuiSpace.inner),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            lines.takeLast(60).forEach { Text(it, style = SuiType.bodySm, color = c.textSub) }
        }
    }
}

/**
 * Files the AI showed, as a picture grid. Tap a picture to open or play it,
 * tick the round mark to pick it, then move the picked ones to the bin.
 */
@Composable
private fun FilesGrid(
    chat: ChatUi,
    title: String,
    paths: List<String>,
    picks: Set<String>,
    enabled: Boolean,
    onPicked: (Set<String>) -> Unit,
) {
    val c = LocalSui.current
    val viewFile = LocalFileViewer.current
    val ctx = LocalContext.current
    // Ticks live in the chat (saved, and sent to the AI), not just on screen.
    val picked = picks
    fun pick(v: Set<String>) = onPicked(paths.filter { it in v }.toSet())
    var all by remember(paths) { mutableStateOf(false) }
    val shown = if (all) paths else paths.take(12)

    Column(
        Modifier.fillMaxWidth().cardSurface(c, classicEdge = false).padding(SuiSpace.inner),
        verticalArrangement = Arrangement.spacedBy(SuiSpace.inner),
    ) {
        Row(Modifier.padding(start = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    title.ifBlank {
                        stringResource(R.string.chat_n_files, paths.size)
                    },
                    style = SuiType.label,
                    color = c.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    if (picked.isEmpty()) {
                        stringResource(
                            R.string.chat_tap_to_open_tick_to,
                        )
                    } else {
                        stringResource(R.string.chat_picked_ask_me_to_move, picked.size)
                    },
                    style = SuiType.bodySm,
                    color = c.textSoft,
                )
            }
            Text(
                if (picked.size == paths.size) stringResource(R.string.chat_none) else stringResource(R.string.chat_all),
                style = SuiType.labelSm,
                color = c.textSub,
                modifier = Modifier.heightIn(min = SuiSpace.tap).clip(SuiShape.pill).clickable(enabled = enabled, role = Role.Button) {
                    pick(if (picked.size == paths.size) emptySet() else paths.toSet())
                }.wrapContentHeight().padding(horizontal = 12.dp),
            )
        }
        shown.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { path ->
                    FileCell(
                        chat,
                        path,
                        on = path in picked,
                        modifier = Modifier.weight(1f),
                        onOpen = { viewFile(path) },
                        onTick = { if (enabled) pick(if (path in picked) picked - path else picked + path) },
                    )
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        if (paths.size > 12) {
            Text(
                if (all) stringResource(R.string.chat_show_fewer) else stringResource(R.string.chat_show_all, paths.size),
                style = SuiType.labelSm,
                color = c.textSub,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().clip(SuiShape.pill).clickable(role = Role.Button) { all = !all }
                    .heightIn(min = SuiSpace.tap).wrapContentHeight(),
            )
        }
        if (picked.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().clip(
                    RoundedCornerShape(24.dp),
                ).background(c.primary).padding(start = 18.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.chat_picked, picked.size),
                    style = SuiType.label.copy(fontWeight = FontWeight.ExtraBold),
                    color = Ink,
                    modifier = Modifier.weight(1f),
                )
                InkButton(stringResource(R.string.chat_move_to_bin), {
                    chat.onIntent(ChatIntent.BinPicked(paths.filter { it in picked }))
                }, Modifier.width(170.dp), enabled = enabled, arrow = false)
            }
        }
    }
}

@Composable
private fun FileCell(chat: ChatUi, path: String, on: Boolean, modifier: Modifier, onOpen: () -> Unit, onTick: () -> Unit) {
    val c = LocalSui.current
    val ctx = LocalContext.current
    val name = path.substringAfterLast('/')
    val ext = name.substringAfterLast('.', "").lowercase()
    val file = remember(path) { chat.localFileFor(path) }
    val px = with(LocalDensity.current) { 160.dp.roundToPx() }
    val bmp by produceState(peekFileThumb(file, px), path) {
        value = file?.let { loadFileThumb(ctx, it, px) }
    }
    val video = ext in setOf("mp4", "mkv", "mov", "webm", "3gp", "avi", "m4v")
    val pickLabel = stringResource(R.string.a11y_pick_name, name)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(1f).clip(SuiShape.row).background(c.tile)
                .border(if (on) 3.dp else 0.dp, if (on) c.brand else Color.Transparent, SuiShape.row)
                .clickable(onClickLabel = stringResource(R.string.chat_open, name), onClick = onOpen),
            contentAlignment = Alignment.Center,
        ) {
            val img = bmp
            if (img != null) {
                Image(img, contentDescription = name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                Icon(iconForExtension(ext), null, tint = c.textSoft, modifier = Modifier.size(32.dp))
            }
            if (video) {
                Box(
                    Modifier.size(36.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Outlined.PlayArrow, stringResource(R.string.chat_play), tint = Color.White, modifier = Modifier.size(22.dp))
                }
            }
            Box(
                Modifier.align(
                    Alignment.TopEnd,
                ).size(
                    SuiSpace.tapSm,
                ).toggleable(value = on, role = Role.Checkbox, onValueChange = { onTick() })
                    .semantics { contentDescription = pickLabel },
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.clearAndSetSemantics {}.clip(CircleShape).background(if (on) Color.Transparent else Color.Black.copy(alpha = 0.35f))) { RoundTick(on) }
            }
        }
        Text(name, style = SuiType.bodySm, color = c.textSub, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun ErrorRow(
    text: String,
    onNewChat: () -> Unit,
    onGetMessages: () -> Unit = {},
    /** Who answered: names the AI in the plain line. Null shows the old card. */
    providerName: String? = null,
    ownKey: Boolean = true,
    onRetry: () -> Unit = {},
) {
    val c = LocalSui.current
    // Out of messages: the orange panel, not an error.
    if ("no AI messages left" in text) {
        OrangePanel {
            Text(
                stringResource(R.string.chat_out_of_messages),
                style = TextStyle(fontFamily = SuiType.family, fontSize = 30.sp, lineHeight = 34.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.8).sp),
                color = Ink,
            )
            Text(stringResource(R.string.chat_get_plus_or_a_top), style = SuiType.body, color = Ink)
            InkButton(stringResource(R.string.chat_get_plus_or_top_up), onGetMessages)
        }
        return
    }
    val err = if (providerName == null) ChatError(ChatErrorKind.Other) else ChatErrors.read(text, ownKey)
    val name = providerName.orEmpty()
    val wait = err.retryMinutes?.let { m ->
        if (m >= 90) {
            pluralStringResource(R.plurals.chat_err_hours, (m + 30) / 60, (m + 30) / 60)
        } else {
            pluralStringResource(R.plurals.chat_err_minutes, m, m)
        }
    }
    val (title, body) = when (err.kind) {
        ChatErrorKind.NoFreeQuota -> stringResource(R.string.chat_err_no_free_quota_title, name) to
            stringResource(R.string.chat_err_no_free_quota_body, name)
        ChatErrorKind.LimitReached -> stringResource(R.string.chat_err_limit_title, name) to
            (wait?.let { stringResource(R.string.chat_err_limit_body_wait, it) } ?: stringResource(R.string.chat_err_limit_body))
        ChatErrorKind.KeyRefused -> stringResource(R.string.chat_err_key_title, name) to stringResource(R.string.chat_err_key_body)
        ChatErrorKind.Busy -> stringResource(R.string.chat_err_busy_title, name) to stringResource(R.string.chat_err_busy_body)
        ChatErrorKind.Other -> stringResource(R.string.chat_stopped) to null
    }
    var open by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().clip(SuiShape.card).background(c.errorLighter).padding(SuiSpace.pad),
        verticalArrangement = Arrangement.spacedBy(SuiSpace.inner),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // A warning mark, not an X: an X at the start read like a close button.
            Icon(Icons.Outlined.ErrorOutline, null, tint = c.errorDark, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(SuiSpace.inner))
            Text(title, style = SuiType.label.copy(fontWeight = FontWeight.SemiBold), color = c.errorDark, modifier = Modifier.weight(1f))
            Row(
                Modifier.heightIn(min = SuiSpace.tap).clip(SuiShape.pill).clickable(role = Role.Button) { open = !open }
                    .padding(start = 12.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    if (open) stringResource(R.string.chat_hide) else stringResource(R.string.chat_details),
                    style = SuiType.labelSm,
                    color = c.errorDark,
                )
                Icon(if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null, tint = c.errorDark, modifier = Modifier.size(18.dp))
            }
        }
        if (body != null) Text(body, style = SuiType.body, color = c.text)
        // Full message in its own box, selectable so it can be copied.
        if (open) {
            Box(Modifier.fillMaxWidth().clip(SuiShape.row).background(c.card).padding(horizontal = 12.dp, vertical = 10.dp)) {
                androidx.compose.foundation.text.selection.SelectionContainer {
                    Text(text, style = SuiType.mono.copy(fontSize = 12.sp, lineHeight = 18.sp), color = c.textSub)
                }
            }
        }
        when (err.kind) {
            ChatErrorKind.NoFreeQuota -> Row(horizontalArrangement = Arrangement.spacedBy(SuiSpace.inner)) {
                ErrorButton(stringResource(R.string.chat_err_change_ai), onGetMessages, filled = true, icon = Icons.Outlined.SwapHoriz)
            }
            ChatErrorKind.LimitReached -> Row(horizontalArrangement = Arrangement.spacedBy(SuiSpace.inner)) {
                ErrorButton(stringResource(R.string.chat_err_change_ai), onGetMessages, filled = true, icon = Icons.Outlined.SwapHoriz)
                ErrorButton(stringResource(R.string.chat_err_try_again), onRetry)
            }
            ChatErrorKind.KeyRefused -> Row(horizontalArrangement = Arrangement.spacedBy(SuiSpace.inner)) {
                ErrorButton(stringResource(R.string.chat_err_ai_settings), onGetMessages, filled = true, icon = Icons.Outlined.Key)
            }
            ChatErrorKind.Busy -> Row(horizontalArrangement = Arrangement.spacedBy(SuiSpace.inner)) {
                ErrorButton(stringResource(R.string.chat_err_try_again), onRetry, filled = true)
            }
            ChatErrorKind.Other -> Row(horizontalArrangement = Arrangement.spacedBy(SuiSpace.inner)) {
                Text(
                    stringResource(R.string.chat_send_again_to_retry_or),
                    style = SuiType.bodySm,
                    color = c.errorDark,
                    modifier = Modifier.align(Alignment.CenterVertically),
                )
                PillButton(stringResource(R.string.chat_new_chat), onNewChat, small = true, icon = Icons.Outlined.Edit)
            }
        }
    }
}

/** A button on the red error card: filled red for the fix, outlined red for the other choice. */
@Composable
private fun ErrorButton(label: String, onClick: () -> Unit, filled: Boolean = false, icon: androidx.compose.ui.graphics.vector.ImageVector? = null) {
    val c = LocalSui.current
    val fg = if (filled) c.page else c.errorDark
    var m = Modifier.height(SuiSpace.tapSm).clip(SuiShape.pill)
    m = if (filled) m.background(c.errorDark) else m.border(1.dp, c.errorDark, SuiShape.pill)
    Row(
        m.clickable(onClick = onClick).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (icon != null) Icon(icon, null, tint = fg, modifier = Modifier.size(18.dp))
        Text(label, style = SuiType.labelSm, color = fg)
    }
}

/** Status after Apply / Discard / Undo, with the "Delete for good" card when files are in the bin. */
@Composable
internal fun NoteRow(text: String, onEmptyBin: (() -> Unit)? = null, onUndo: (() -> Unit)? = null) {
    val c = LocalSui.current
    var confirm by remember { mutableStateOf(false) }
    // Emptying a big bin takes a moment: show it running from the tap until the card goes.
    var emptying by remember { mutableStateOf(false) }
    val (icon, tint) = when {
        "failed" in text -> Icons.Outlined.Close to c.errorDark
        text.startsWith("Applied") || text.startsWith("Moved") || text.startsWith("Renamed") || "in bin" in text -> Icons.Outlined.Check to c.successDark
        text.startsWith("Undid") -> Icons.Outlined.Undo to c.textSub
        text.startsWith("Bin emptied") -> Icons.Outlined.DeleteOutline to c.errorDark
        else -> Icons.Outlined.Close to c.textSoft
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(SuiSpace.inner)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            Row(
                // Glass: a frosted pill with a light edge, like the cards around it.
                (if (LocalFrostedCards.current) Modifier.cardSurface(c, SuiShape.pill) else Modifier.clip(SuiShape.pill).background(c.tile))
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(icon, null, tint = tint, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text(text.removeSuffix("."), style = SuiType.labelSm, color = c.textSub)
                if (onUndo != null) {
                    Spacer(Modifier.width(12.dp))
                    Box(Modifier.width(1.dp).height(16.dp).background(c.stroke))
                    Row(
                        Modifier.clip(SuiShape.pill).clickable(onClick = onUndo).padding(start = 12.dp, end = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Outlined.Undo, null, tint = c.text, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.chat_undo), style = SuiType.labelSm, color = c.text, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                    }
                }
            }
        }
        if (onEmptyBin != null) {
            Column(
                Modifier.fillMaxWidth().cardSurface(c, classicEdge = false).padding(SuiSpace.pad),
                verticalArrangement = Arrangement.spacedBy(SuiSpace.inner),
            ) {
                Text(stringResource(R.string.chat_space_you_can_free), style = SuiType.label, color = c.text)
                Text(stringResource(R.string.chat_the_bin_clears_itself_in), style = SuiType.bodySm, color = c.textSoft)
                PillButton(
                    stringResource(if (emptying) R.string.bin_deleting else R.string.chat_delete_for_good),
                    { confirm = true },
                    Modifier.fillMaxWidth(),
                    icon = Icons.Outlined.DeleteOutline,
                    danger = true,
                    loading = emptying,
                )
            }
        }
    }
    if (confirm && onEmptyBin != null) {
        AppDialog(
            onDismissRequest = { confirm = false },
            containerColor = c.card,
            title = { Text(stringResource(R.string.chat_delete_for_good_title), style = SuiType.title, color = c.text) },
            text = { Text(stringResource(R.string.chat_empties_the_bin_you_can), style = SuiType.body, color = c.textSub) },
            confirmButton = {
                PillButton(stringResource(R.string.model_delete), {
                    emptying = true
                    onEmptyBin()
                    confirm = false
                }, primary = true, small = true)
            },
            dismissButton = { PillButton(stringResource(R.string.model_cancel), { confirm = false }, small = true) },
        )
    }
}
