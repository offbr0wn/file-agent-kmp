package dev.fileagent.app.ui

import dev.fileagent.app.chat.ChatKind
import dev.fileagent.app.chat.ChatStatus
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.fileagent.app.R
import dev.fileagent.app.account.AccountIntent
import dev.fileagent.app.chat.ChatIntent
import dev.fileagent.app.chat.ChatState
import dev.fileagent.app.chat.ResourceChatText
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
    val words = rememberChatText()
    val applying = s.applying?.let(words::progress)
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
                    val canChoose = index == lastReply && index > lastUser && !s.working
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
                    FilesGrid(chat, item.text, item.images, item.picked.toSet(), enabled = !s.working) {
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
                        FreeSpaceCard(chat, openPlan, s.selected, enabled = !s.busy && s.applying == null, applying = applying)
                    }
                } else if (index == pendingIndex && openPlan != null) {
                    softItem(key = key, contentType = "planOpen", fadeOut = false) {
                        PlanCard(
                            chat,
                            openPlan,
                            s.selected,
                            enabled = !s.busy && s.applying == null,
                            applying = applying,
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

/** The chat's words from strings.xml, shared with the "working" notification. */
@Composable
internal fun rememberChatText(): ResourceChatText {
    val res = LocalContext.current.resources
    return remember(res) { ResourceChatText(res) }
}
