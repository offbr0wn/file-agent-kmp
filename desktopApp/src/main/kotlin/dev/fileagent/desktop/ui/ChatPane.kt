package dev.fileagent.desktop.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.fileagent.desktop.ai.AiIntent
import dev.fileagent.desktop.chat.ChatIntent
import dev.fileagent.desktop.chat.ChatState
import dev.fileagent.desktop.data.Place
import dev.fileagent.desktop.files.FilesIntent
import dev.fileagent.desktop.res.Res
import dev.fileagent.desktop.res.chat
import dev.fileagent.desktop.res.could_not_move
import dev.fileagent.desktop.res.could_not_read
import dev.fileagent.desktop.res.files
import dev.fileagent.desktop.res.folders_count
import dev.fileagent.desktop.res.good_afternoon
import dev.fileagent.desktop.res.good_evening
import dev.fileagent.desktop.res.good_morning
import dev.fileagent.desktop.res.last_move
import dev.fileagent.desktop.res.lets_tidy
import dev.fileagent.desktop.res.new_chat
import dev.fileagent.desktop.res.put_back
import dev.fileagent.desktop.res.put_back_stuck
import dev.fileagent.desktop.res.quick_sort
import dev.fileagent.desktop.res.quick_sort_counting
import dev.fileagent.desktop.res.quick_sort_nothing
import dev.fileagent.desktop.res.quick_sort_sub
import dev.fileagent.desktop.res.sort
import dev.fileagent.desktop.res.sort_by_type
import dev.fileagent.desktop.res.sort_these_by_type
import dev.fileagent.desktop.res.undo
import dev.fileagent.desktop.sort.LastMove
import dev.fileagent.desktop.sort.SortIntent
import dev.fileagent.desktop.sort.SortNote
import dev.fileagent.desktop.sort.SortReady
import dev.fileagent.desktop.sort.SortState
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import java.time.LocalTime

/** The right side of the window: the greeting and Quick sort, the plan Quick sort made, or the conversation. */
@Composable
fun ChatPane(ui: AppUi, moveKeys: String, hour: Int = LocalTime.now().hour) {
    val sort = ui.sort
    val chat = ui.chat
    val sorting = sort.preview != null || sort.result != null
    val home = !sorting && chat.isNew
    val changing = sort.busy || chat.changingFiles
    // Opening Settings or another chat puts the list of AIs away.
    var menuOpen by remember(ui.ai.settingsOpen, chat.chatId) { mutableStateOf(false) }
    val scroll = rememberScrollState()
    FollowEnd(scroll, chat, !home && !sorting)
    Row(Modifier.width(368.dp).fillMaxHeight().background(Desk.colors.page)) {
        Box(Modifier.width(1.dp).fillMaxHeight().background(Desk.colors.stroke))
        Box(Modifier.weight(1f)) {
            Column {
                Row(Modifier.height(52.dp).padding(start = 18.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    val title = when {
                        home -> stringResource(Res.string.chat)
                        sorting -> stringResource(Res.string.sort_by_type)
                        else -> chatTitle(chat.title).ifBlank { stringResource(Res.string.chat) }
                    }
                    Line(title, deskText(14, FontWeight.Bold), Modifier.weight(1f))
                    if (!home) {
                        IconButton(Icons.Plus, stringResource(Res.string.new_chat), {
                            ui.onSort(SortIntent.Close)
                            ui.onChat(ChatIntent.NewChat)
                        }, enabled = !changing && !chat.busy)
                    }
                }
                Column(Modifier.weight(1f).verticalScroll(scroll)) {
                    when {
                        home -> Home(sort, ui.files.places, hour, { ui.onFiles(FilesIntent.Open(it)) }, ui.onSort)
                        sorting -> SortPlan(sort, moveKeys, ui.onSort)
                        else -> Conversation(ui, moveKeys)
                    }
                }
                Composer(
                    chat,
                    planning = sort.preview != null || chat.plan != null,
                    paused = sort.busy,
                    menuOpen = menuOpen,
                    onMenu = { menuOpen = !menuOpen },
                    onSend = { text ->
                        ui.onChat(ChatIntent.Send(text, sort.preview?.asPlan()))
                        ui.onSort(SortIntent.Close)
                    },
                    onIntent = ui.onChat,
                )
            }
            if (menuOpen) {
                // So does a click anywhere else in the chat.
                Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { menuOpen = false } })
                AiMenu(
                    ui.ai,
                    chat.messagesLeft,
                    chat.free,
                    ui.onAi,
                    { menuOpen = false },
                    Modifier.align(Alignment.BottomCenter).padding(start = 14.dp, end = 14.dp, bottom = 124.dp),
                )
            }
        }
    }
}

/** Keeps the newest words in view, unless the person scrolled up to read. */
@Composable
private fun FollowEnd(scroll: ScrollState, chat: ChatState, on: Boolean) {
    var follow by remember { mutableStateOf(true) }
    LaunchedEffect(scroll.isScrollInProgress) { if (!scroll.isScrollInProgress) follow = scroll.value >= scroll.maxValue - NEAR_END }
    LaunchedEffect(chat.chatId, chat.items.size, on) { follow = true }
    LaunchedEffect(scroll.maxValue, follow, on) { if (on && follow) scroll.scrollTo(scroll.maxValue) }
}

private const val NEAR_END = 60

@Composable
private fun Conversation(ui: AppUi, moveKeys: String) {
    val actions = ReplyActions(
        onOpenFile = { ui.onFiles(FilesIntent.OpenFile(it)) },
        onOpenFolder = { ui.onFiles(FilesIntent.Open(it)) },
        onChoice = { ui.onChat(ChatIntent.Send(it)) },
    )
    ChatThread(ui.chat, moveKeys, actions, ui.onChat) {
        OutOfMessages(!ui.chat.free, ui.account, ui.onAccount) { ui.onAi(AiIntent.UseOwnKey) }
    }
}

@Composable
private fun Home(state: SortState, places: List<Place>, hour: Int, onOpen: (String) -> Unit, onIntent: (SortIntent) -> Unit) {
    Column(Modifier.padding(horizontal = 18.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Greeting(state.folder, places, hour, onOpen)
        QuickSortCard(state.ready) { onIntent(SortIntent.Preview) }
        state.note?.let { Text(noteText(it), style = deskText(13, FontWeight.Medium), color = Desk.colors.textSub) }
        state.lastMove?.let { LastMoveRow(it, onIntent) }
    }
}

@Composable
private fun Greeting(folder: String, places: List<Place>, hour: Int, onOpen: (String) -> Unit) {
    val c = Desk.colors
    val hello = when (hour) {
        in 5..11 -> Res.string.good_morning
        in 12..17 -> Res.string.good_afternoon
        else -> Res.string.good_evening
    }
    val big = deskText(22, FontWeight.Bold, 29).copy(letterSpacing = (-0.4).sp)
    var choosing by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Line(stringResource(hello), deskText(13, FontWeight.Medium), color = c.textSub)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            Line(stringResource(Res.string.lets_tidy), big)
            Box {
                Line(
                    folder.substringAfterLast('/'),
                    big,
                    Modifier.clickable(role = Role.DropdownList) { choosing = true }.drawBehind {
                        drawLine(c.primary, Offset(0f, size.height), Offset(size.width, size.height), 2.dp.toPx())
                    },
                    c.primary,
                )
                DropdownMenu(choosing, { choosing = false }, containerColor = c.card) {
                    places.forEach { place ->
                        DropdownMenuItem(
                            text = { Line(place.name, deskText(13, FontWeight.Medium)) },
                            leadingIcon = { Icon(place.kind.icon(), null, Modifier.size(17.dp), tint = c.textSub) },
                            onClick = {
                                choosing = false
                                onOpen(place.name)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickSortCard(ready: SortReady?, onSort: () -> Unit) {
    val c = Desk.colors
    Row(
        Modifier.fillMaxWidth().background(c.bubble, RoundedCornerShape(20.dp)).padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).background(c.bubblePatch, CircleShape), contentAlignment = Alignment.Center) {
            Icon(Icons.Folder, null, Modifier.size(20.dp), tint = c.onBubble)
        }
        Column(Modifier.weight(1f)) {
            Line(stringResource(Res.string.quick_sort), deskText(15, FontWeight.Bold), color = c.onBubble)
            val sub = when {
                ready == null -> stringResource(Res.string.quick_sort_counting)
                ready.files == 0 -> stringResource(Res.string.quick_sort_nothing)
                else -> stringResource(
                    Res.string.quick_sort_sub,
                    pluralStringResource(Res.plurals.files, ready.files, ready.files),
                    pluralStringResource(Res.plurals.folders_count, ready.folders, ready.folders),
                )
            }
            Line(sub, deskText(12, FontWeight.Medium), color = c.onBubble)
        }
        PillButton(stringResource(Res.string.sort), onSort, c.ink, c.onInk, enabled = (ready?.files ?: 0) > 0)
    }
}

@Composable
private fun LastMoveRow(last: LastMove, onIntent: (SortIntent) -> Unit) {
    val c = Desk.colors
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Undo, null, Modifier.size(16.dp), tint = c.textSub)
        Line(
            pluralStringResource(Res.plurals.last_move, last.files, last.files),
            deskText(13, FontWeight.Medium),
            Modifier.weight(1f),
            c.textSub,
        )
        WordButton(stringResource(Res.string.undo), { onIntent(SortIntent.Undo(last.at)) }, c.onChip)
    }
}

@Composable
private fun noteText(note: SortNote): String = when (note) {
    SortNote.CouldNotRead -> stringResource(Res.string.could_not_read)
    SortNote.CouldNotMove -> stringResource(Res.string.could_not_move)
    is SortNote.PutBack -> listOfNotNull(
        note.files.takeIf { it > 0 }?.let { pluralStringResource(Res.plurals.put_back, it, it) },
        note.stuck.takeIf { it > 0 }?.let { pluralStringResource(Res.plurals.put_back_stuck, it, it) },
    ).joinToString(". ")
}

@Composable
private fun SortPlan(state: SortState, moveKeys: String, onIntent: (SortIntent) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Asked(stringResource(Res.string.sort_these_by_type))
        AnsweredBy()
        state.preview?.let { PlanCard(it, state.moving, moveKeys, onIntent) }
        state.result?.let { ResultCard(it, state.undoing, onIntent) }
    }
}
