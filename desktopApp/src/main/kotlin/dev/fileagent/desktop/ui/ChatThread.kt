package dev.fileagent.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.fileagent.app.Provider
import dev.fileagent.app.chat.ChatErrorKind
import dev.fileagent.app.chat.ChatErrors
import dev.fileagent.app.chat.ChatItem
import dev.fileagent.app.chat.ChatKind
import dev.fileagent.app.chat.ChatStatus
import dev.fileagent.desktop.chat.ChatIntent
import dev.fileagent.desktop.chat.ChatNotes
import dev.fileagent.desktop.chat.ChatState
import dev.fileagent.desktop.res.Res
import dev.fileagent.desktop.res.app_name
import dev.fileagent.desktop.res.err_busy_body
import dev.fileagent.desktop.res.err_busy_title
import dev.fileagent.desktop.res.err_key_body
import dev.fileagent.desktop.res.err_key_title
import dev.fileagent.desktop.res.err_limit_body
import dev.fileagent.desktop.res.err_limit_title
import dev.fileagent.desktop.res.err_limit_wait
import dev.fileagent.desktop.res.err_quota_body
import dev.fileagent.desktop.res.err_quota_title
import dev.fileagent.desktop.res.files_more
import dev.fileagent.desktop.res.hours
import dev.fileagent.desktop.res.keep_using
import dev.fileagent.desktop.res.looking
import dev.fileagent.desktop.res.minutes
import dev.fileagent.desktop.res.stopped
import dev.fileagent.desktop.res.try_again
import dev.fileagent.desktop.res.undo
import dev.fileagent.desktop.res.undoing
import dev.fileagent.desktop.res.worked_in
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** The conversation: what the person asked, what the AI did and said, and its plan. [outOfMessages] is drawn when no AI can answer. */
@Composable
fun ChatThread(
    state: ChatState,
    moveKeys: String,
    actions: ReplyActions,
    onIntent: (ChatIntent) -> Unit,
    outOfMessages: @Composable () -> Unit,
) {
    val last = state.items.lastIndex
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        state.items.forEachIndexed { i, item ->
            when (item.kind) {
                ChatKind.User -> {
                    Asked(item.text, item.images)
                    AnsweredBy()
                }
                ChatKind.Activity -> if (item.status == ChatStatus.Running) StepsCard(stepsOf(item)) else StepsLine(item)
                ChatKind.Assistant -> ReplyView(item.text, actions, canChoose = i == last && !state.busy)
                ChatKind.Files -> FoundFiles(item.text, item.images, actions.onOpenFile)
                // The plan that waits is drawn last, below any question asked about it.
                ChatKind.Plan -> if (item.status != ChatStatus.Pending) PlanWords(state.items, item, i, actions)
                ChatKind.Note -> Note(item, item.undoAt != null && item.undoAt == state.newestChange, state.undoing, onIntent)
                ChatKind.Error -> if (i != last ||
                    !state.outOfMessages
                ) {
                    Problem(item.text, state.provider, i == last && !state.busy) { onIntent(ChatIntent.Retry) }
                }
            }
        }
        if (state.plan != null) {
            state.items.lastOrNull { it.kind == ChatKind.Plan }?.let { PlanWords(state.items, it, last, actions) }
            ChatPlanCard(state.plan, state.applying, state.busy, moveKeys, onIntent)
        }
        state.held?.let {
            Asked(it.text, it.pictures)
            AnsweredBy()
        }
        if (state.outOfMessages) outOfMessages()
    }
}

/** What the AI said about its [plan], unless it already said something in the same turn, which ends at [at]. */
@Composable
private fun PlanWords(items: List<ChatItem>, plan: ChatItem, at: Int, actions: ReplyActions) {
    val turn = items.take(at + 1).takeLastWhile { it.kind != ChatKind.User }
    if (plan.text.isNotBlank() && turn.none { it.kind == ChatKind.Assistant }) ReplyView(plan.text, actions, canChoose = false)
}

/** The person's own words, on the right. */
@Composable
fun ColumnScope.Asked(text: String, pictures: List<String> = emptyList()) {
    val c = Desk.colors
    if (pictures.isNotEmpty()) {
        Row(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            pictures.take(3).forEach { PictureFile(it, Modifier.size(84.dp).clip(RoundedCornerShape(14.dp))) }
        }
    }
    if (text.isNotBlank()) {
        SelectionContainer(Modifier.align(Alignment.End)) {
            Text(
                text,
                Modifier.widthIn(max = 320.dp).background(c.bubble, RoundedCornerShape(18.dp, 18.dp, 6.dp, 18.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                style = deskText(14, FontWeight.Medium, 20),
                color = c.onBubble,
            )
        }
    }
}

/** The app's name above its answer. */
@Composable
fun AnsweredBy() = Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
    Icon(Icons.Logo, null, Modifier.size(18.dp), tint = Desk.colors.primary)
    Line(stringResource(Res.string.app_name), deskText(12, FontWeight.SemiBold), color = Desk.colors.textSub)
}

/** The steps while the AI works: the ones it finished, and the one it is on. */
@Composable
private fun StepsCard(steps: List<String>) {
    val c = Desk.colors
    CardBox {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            steps.dropLast(1).takeLast(MOST_STEPS).forEach { step ->
                StepRow {
                    Icon(Icons.Tick, null, Modifier.size(15.dp), tint = c.textSub)
                    Line(step, deskText(13), color = c.textSub)
                }
            }
            StepRow {
                Spinner()
                Line(steps.lastOrNull() ?: stringResource(Res.string.looking), deskText(13, FontWeight.SemiBold))
            }
        }
    }
    Small(stringResource(Res.string.keep_using), Modifier.padding(horizontal = 4.dp))
}

@Composable
private fun StepRow(content: @Composable () -> Unit) = Row(
    Modifier.height(30.dp),
    horizontalArrangement = Arrangement.spacedBy(10.dp),
    verticalAlignment = Alignment.CenterVertically,
) { content() }

private fun stepsOf(item: ChatItem): List<String> = item.text.lines().filter { it.isNotBlank() }.map(ChatNotes::step)

/** "Worked in 3 steps", which opens to show them. */
@Composable
private fun StepsLine(item: ChatItem) {
    val steps = remember(item.text) { stepsOf(item) }
    if (steps.isEmpty()) return
    val c = Desk.colors
    val failed = item.status == ChatStatus.Failed
    var open by remember { mutableStateOf(false) }
    Row(
        Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { open = !open }.padding(horizontal = 4.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(if (failed) Icons.Close else Icons.Tick, null, Modifier.size(15.dp), tint = c.textSub)
        val words = if (failed) stringResource(Res.string.stopped) else pluralStringResource(Res.plurals.worked_in, steps.size, steps.size)
        Line(words, deskText(13), color = c.textSub)
        Icon(if (open) Icons.Down else Icons.Forward, null, Modifier.size(13.dp), tint = c.textSub)
    }
    if (open) {
        CardBox {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                steps.takeLast(MOST_KEPT).forEach { Small(it) }
            }
        }
    }
}

/** Files the AI showed. A click opens one. */
@Composable
private fun FoundFiles(title: String, paths: List<String>, onOpen: (String) -> Unit) {
    if (paths.isEmpty()) return
    CardBox {
        if (title.isNotBlank()) GroupLabel(title, Modifier.padding(16.dp, 12.dp, 16.dp, 6.dp))
        paths.take(MOST_FILES).forEachIndexed { i, path ->
            if (i > 0) Hairline()
            FileLine(path, "", onOpen)
        }
        if (paths.size > MOST_FILES) {
            Hairline()
            Small(stringResource(Res.string.files_more, paths.size - MOST_FILES), Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
        }
    }
}

/** What happened to the files, with Undo while it is still the newest change. */
@Composable
private fun Note(item: ChatItem, canUndo: Boolean, undoing: Boolean, onIntent: (ChatIntent) -> Unit) {
    val c = Desk.colors
    Row(
        Modifier.padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(if (item.undoAt == null) Icons.Undo else Icons.Tick, null, Modifier.size(15.dp), tint = c.textSub)
        Text(item.text, Modifier.weight(1f), style = deskText(13, FontWeight.Medium, 19), color = c.textSub)
        when {
            canUndo && undoing -> Line(stringResource(Res.string.undoing), deskText(13), color = c.textSub)
            canUndo -> WordButton(stringResource(Res.string.undo), { onIntent(ChatIntent.Undo(item.undoAt ?: 0)) }, c.onChip)
        }
    }
}

/** Why there is no answer, in plain words where the AI's own are not. */
@Composable
private fun Problem(text: String, provider: Provider, canRetry: Boolean, onRetry: () -> Unit) {
    val name = aiName(provider)
    val error = remember(text, provider) { ChatErrors.read(text, provider.ownKey) }
    val wait = error.retryMinutes?.let {
        val hours = (it + 30) / 60
        if (it >= 90) pluralStringResource(Res.plurals.hours, hours, hours) else pluralStringResource(Res.plurals.minutes, it, it)
    }
    val (title, body) = when (error.kind) {
        ChatErrorKind.NoFreeQuota -> stringResource(Res.string.err_quota_title, name) to stringResource(Res.string.err_quota_body, name)
        ChatErrorKind.LimitReached -> stringResource(Res.string.err_limit_title, name) to
            (wait?.let { stringResource(Res.string.err_limit_wait, it) } ?: stringResource(Res.string.err_limit_body))
        ChatErrorKind.KeyRefused -> stringResource(Res.string.err_key_title, name) to stringResource(Res.string.err_key_body)
        ChatErrorKind.Busy -> stringResource(Res.string.err_busy_title, name) to stringResource(Res.string.err_busy_body)
        ChatErrorKind.Other -> null to text
    }
    CardBox {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (title != null) Text(title, style = deskText(14, FontWeight.Bold), color = Desk.colors.text)
            SelectionContainer { Text(body, style = deskText(14, lineHeight = 21), color = Desk.colors.text) }
            if (canRetry) PillButton(stringResource(Res.string.try_again), onRetry, Desk.colors.tile, Desk.colors.text)
        }
    }
}

private const val MOST_STEPS = 5
private const val MOST_KEPT = 60
private const val MOST_FILES = 6
