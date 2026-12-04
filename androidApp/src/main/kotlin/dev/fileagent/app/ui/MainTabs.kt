package dev.fileagent.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.fileagent.app.R

/** The two main places in the app. */
enum class MainTab { Chat, Files }

/**
 * Chat and Files, always at the bottom so the file manager is one tap away.
 * Hidden while the keyboard is up so it doesn't sit between the message box and the keys.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MainTabs(selected: MainTab, onSelect: (MainTab) -> Unit) {
    if (WindowInsets.isImeVisible) return
    MainTabsBar(selected, onSelect)
}

@Composable
internal fun MainTabsBar(selected: MainTab, onSelect: (MainTab) -> Unit) {
    val c = LocalSui.current
    // A small floating pill, centred above the bottom edge. It takes its own row,
    // so nothing on the screen ever sits behind it.
    Box(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 12.dp), contentAlignment = Alignment.Center) {
        Row(
            Modifier
                .shadow(8.dp, SuiShape.pill, clip = false)
                .clip(SuiShape.pill)
                .background(c.card)
                .border(1.dp, c.stroke, SuiShape.pill)
                .selectableGroup()
                .padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Tab(Icons.Outlined.ChatBubbleOutline, stringResource(R.string.tabs_chat), selected == MainTab.Chat) { onSelect(MainTab.Chat) }
            Tab(Icons.Outlined.Folder, stringResource(R.string.chat_files), selected == MainTab.Files) { onSelect(MainTab.Files) }
        }
    }
}

/** Icon only; the label is read out by TalkBack. The open tab sits in a soft orange pill. */
@Composable
private fun Tab(icon: ImageVector, label: String, on: Boolean, onClick: () -> Unit) {
    val c = LocalSui.current
    Box(
        Modifier.width(76.dp).height(48.dp).clip(SuiShape.pill)
            .background(if (on) c.brandLighter else Color.Transparent)
            .selectable(selected = on, role = Role.Tab, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = null, tint = if (on) c.brandDark else c.textSub, modifier = Modifier.size(24.dp)) }
}
