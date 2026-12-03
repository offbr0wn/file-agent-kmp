package dev.fileagent.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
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
    Column(Modifier.fillMaxWidth().background(c.card)) {
        HorizontalDivider(thickness = 1.dp, color = c.stroke)
        Row(
            Modifier.fillMaxWidth().selectableGroup().padding(horizontal = 24.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Tab(Icons.Outlined.ChatBubbleOutline, stringResource(R.string.tabs_chat), selected == MainTab.Chat) { onSelect(MainTab.Chat) }
            Tab(Icons.Outlined.Folder, stringResource(R.string.chat_files), selected == MainTab.Files) { onSelect(MainTab.Files) }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.Tab(icon: ImageVector, label: String, on: Boolean, onClick: () -> Unit) {
    val c = LocalSui.current
    val ink = if (on) c.brandDark else c.textSub
    Column(
        Modifier.weight(1f).clip(SuiShape.row)
            .selectable(selected = on, role = Role.Tab, onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.width(64.dp).height(32.dp).clip(SuiShape.pill).background(if (on) c.brandLighter else Color.Transparent),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(22.dp)) }
        Spacer(Modifier.height(4.dp))
        Text(label, style = SuiType.sub.copy(fontWeight = FontWeight.SemiBold), color = ink)
    }
}
