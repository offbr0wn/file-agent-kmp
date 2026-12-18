package dev.fileagent.app.ui

import dev.fileagent.app.chat.ChatItem
import dev.fileagent.app.chat.ChatStatus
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.KeyboardArrowRight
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.fileagent.app.R

@Composable
internal fun Thinking() {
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
internal fun StepLines(lines: List<String>) {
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
