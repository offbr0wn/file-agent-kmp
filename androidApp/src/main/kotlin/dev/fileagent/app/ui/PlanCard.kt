package dev.fileagent.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.fileagent.agent.Plan
import dev.fileagent.agent.PlannedAction
import dev.fileagent.app.ChatItem
import dev.fileagent.app.chat.ChatIntent

// ---- plan --------------------------------------------------------------------------

internal fun PlannedAction.path(): String = when (this) {
    is PlannedAction.Move -> from
    is PlannedAction.Delete -> path
    is PlannedAction.Mkdir -> path
}

private fun parentName(path: String): String = path.trim('/').substringBeforeLast('/', "").substringAfterLast('/').ifBlank { "place" }

private fun PlannedAction.destination(): String? = when (this) {
    is PlannedAction.Move -> to.substringBeforeLast('/', "").substringAfterLast('/')
    else -> null
}

/**
 * The plan as a real file list: each file with its own icon or logo, where it goes,
 * and a tick. One big button that says exactly what will happen.
 */
@Composable
internal fun PlanCard(
    chat: ChatUi,
    plan: Plan,
    selected: Set<Int>,
    enabled: Boolean,
    applying: String?,
    expanded: Boolean,
    onExpand: () -> Unit,
) {
    val c = LocalSui.current
    val files = plan.actions.withIndex().filter { it.value !is PlannedAction.Mkdir }
    // A plan with only new folders still shows them, so the card is never "0 of 0".
    val foldersOnly = files.isEmpty()
    val rows = if (foldersOnly) plan.actions.withIndex().toList() else files
    val deletes = rows.count { it.value is PlannedAction.Delete }
    val moves = rows.size - deletes
    val ticked = rows.count { it.index in selected }
    val shown = if (expanded) rows else rows.take(4)
    // Short labels so the button never wraps. The count lives in the card header.
    val verb = when {
        foldersOnly -> if (rows.size == 1) "Make folder" else "Make folders"
        deletes > 0 && moves == 0 -> "Move to bin"
        deletes == 0 -> "Move files"
        else -> "Apply"
    }
    val noun = if (foldersOnly) (if (rows.size == 1) "folder" else "folders") else "files"

    val places = rows.mapNotNull { it.value.destination() }.distinct().size
    Column(Modifier.fillMaxWidth().clip(SuiShape.card).background(c.card)) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SectionLabel("The plan")
            BoldHeadline(
                "${rows.size} $noun,",
                when {
                    foldersOnly -> "ready to make."
                    deletes > 0 && moves == 0 -> "to the bin."
                    places > 1 -> "$places folders."
                    else -> "1 folder."
                },
                size = 30,
            )
        }
        Column {
            ListRow(
                "$ticked of ${rows.size} picked",
                when {
                    foldersOnly -> "New"
                    deletes > 0 && moves == 0 -> "Go to the bin, undo any time"
                    else -> "Will move"
                },
                leading = {
                    IconTile(
                        if (deletes >
                            0
                        ) {
                            Icons.Outlined.DeleteOutline
                        } else {
                            Icons.Outlined.FolderOpen
                        },
                        if (deletes >
                            0
                        ) {
                            c.errorDark
                        } else {
                            c.textSub
                        },
                        if (deletes > 0) c.errorLighter else c.tile,
                    )
                },
                trailing = {
                    Text(
                        if (ticked == rows.size) "None" else "All",
                        style = SuiType.labelSm,
                        color = c.textSub,
                        modifier = Modifier.clip(SuiShape.pill).clickable(enabled = enabled) {
                            chat.onIntent(ChatIntent.ToggleGroup(rows.map { it.index }))
                        }.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                },
            )
            shown.forEach { (i, a) ->
                ListDivider()
                val path = a.path()
                val name = path.substringAfterLast('/')
                val meta = when (a) {
                    is PlannedAction.Delete -> "To bin"
                    is PlannedAction.Move -> a.destination()?.let { "To $it" } ?: ""
                    is PlannedAction.Mkdir -> "New folder in ${parentName(path)}"
                }
                ListRow(
                    name,
                    meta,
                    leading = {
                        if (a is PlannedAction.Mkdir) IconTile(Icons.Outlined.Folder) else FileTile(name, chat.localFileFor(path))
                    },
                    onClick = if (enabled) ({ chat.onIntent(ChatIntent.Toggle(i)) }) else null,
                    trailing = { RoundTick(i in selected) },
                )
            }
            if (rows.size > 4) {
                ListDivider(inset = 0.dp)
                Text(
                    if (expanded) "Show fewer" else "Show ${rows.size - 4} more",
                    style = SuiType.labelSm,
                    color = c.textSub,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().clickable(onClick = onExpand).padding(vertical = SuiSpace.inner + 2.dp),
                )
            }
        }
        OrangePanel(shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)) {
            if (applying != null) {
                // Big videos to a NAS take a while: show it is working.
                Text(applying, style = SuiType.label, color = Ink)
                LinearProgressIndicator(
                    Modifier.fillMaxWidth().height(5.dp).clip(SuiShape.pill),
                    color = Ink,
                    trackColor = Ink.copy(alpha = 0.18f),
                )
                Text("Keep the app open until it's done.", style = SuiType.bodySm, color = Ink.copy(alpha = 0.8f))
            } else {
                InkButton(
                    if (ticked == rows.size ||
                        ticked == 0
                    ) {
                        verb
                    } else {
                        "$verb ($ticked)"
                    },
                    { chat.onIntent(ChatIntent.ApplyPlan) },
                    enabled = enabled && ticked > 0,
                    icon = if (deletes > 0) Icons.Outlined.DeleteOutline else null,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    InkTextButton("Not now", { chat.onIntent(ChatIntent.DiscardPlan) })
                    Spacer(Modifier.weight(1f))
                    Text("Undo any time", style = SuiType.bodySm, color = Ink.copy(alpha = 0.75f))
                }
            }
        }
    }
}

@Composable
internal fun PlanClosed(item: ChatItem) {
    val c = LocalSui.current
    val label = when (item.status) {
        "applied" -> "Applied"
        "discarded" -> "Discarded"
        else -> "Pending"
    }
    Row(
        Modifier.fillMaxWidth().clip(SuiShape.card).border(1.dp, c.stroke, SuiShape.card).padding(SuiSpace.pad),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            item.text.ifBlank {
                "Plan"
            },
            style = SuiType.bodySm,
            color = c.textSub,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(SuiSpace.inner))
        Text(label, style = SuiType.labelSm, color = if (item.status == "applied") c.successDark else c.textSoft)
    }
}
