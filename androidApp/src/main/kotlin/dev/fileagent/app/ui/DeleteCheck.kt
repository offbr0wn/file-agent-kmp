package dev.fileagent.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.fileagent.agent.PlannedAction
import dev.fileagent.app.R
import dev.fileagent.app.chat.ChatIntent
import dev.fileagent.app.chat.ChatState

// Looking at a file before it is deleted: the eye on each row, and the bar under the opened file.

/** Opens a file from an open delete plan, so the viewer can offer to keep it. */
val LocalPlanFileViewer = compositionLocalOf<(String) -> Unit> { {} }

/** What the eye on a plan row does: a file opens in the viewer, a folder opens in Files. */
@Composable
internal fun planLook(chat: ChatUi): (String) -> Unit {
    val view = LocalPlanFileViewer.current
    val openFolder = LocalFolderOpener.current
    return { path ->
        // Phone folders are checked on disk; a NAS path counts as a folder when its name has no dot.
        val folder = chat.localFileFor(path)?.isDirectory ?: ('.' !in path.substringAfterLast('/').drop(1))
        if (folder && openFolder != null) openFolder(path) else view(path)
    }
}

/** The eye next to a file that is about to be deleted. The rest of the row still ticks. */
@Composable
internal fun LookButton(name: String, onClick: () -> Unit, tile: Color = LocalSui.current.tile, enabled: Boolean = true) {
    val c = LocalSui.current
    Box(
        Modifier.size(SuiSpace.tap).clip(CircleShape).clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(tile), contentAlignment = Alignment.Center) {
            Icon(
                Icons.Outlined.Visibility,
                contentDescription = stringResource(R.string.a11y_look_at_name, name),
                tint = if (enabled) c.text else c.textSoft,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** The tick of the file being looked at, in the plan it was opened from. */
internal class BinPick(val ticked: Boolean, val enabled: Boolean, val onToggle: () -> Unit)

/** The tick for [path] in the open plan, or null when the plan doesn't delete it (a copy that stays). */
internal fun binPick(s: ChatState, path: String, onIntent: (ChatIntent) -> Unit): BinPick? {
    val index = s.plan?.actions.orEmpty().indexOfFirst { it is PlannedAction.Delete && it.path == path }
    if (index < 0) return null
    return BinPick(index in s.selected, enabled = !s.busy && s.applying == null) { onIntent(ChatIntent.Toggle(index)) }
}

/** Under a file opened from a delete plan: is it ticked for the Bin, and one button to change that. */
@Composable
internal fun BinPickBar(pick: BinPick) {
    // The viewer is always dark, so its bar is too.
    CompositionLocalProvider(LocalSui provides SuiDark) {
        val c = LocalSui.current
        Row(
            Modifier.fillMaxWidth().padding(12.dp).clip(RoundedCornerShape(28.dp)).background(c.card).padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            RoundTick(pick.ticked)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    stringResource(if (pick.ticked) R.string.viewer_ticked_for_bin else R.string.viewer_keeping_file),
                    style = SuiType.label,
                    color = c.text,
                )
                Text(
                    stringResource(if (pick.ticked) R.string.viewer_nothing_deleted_yet else R.string.viewer_unticked_in_list),
                    style = SuiType.bodySm,
                    color = c.textSub,
                )
            }
            PillButton(
                stringResource(if (pick.ticked) R.string.viewer_keep_it else R.string.viewer_tick_again),
                pick.onToggle,
                primary = pick.ticked,
                enabled = pick.enabled,
            )
        }
    }
}
