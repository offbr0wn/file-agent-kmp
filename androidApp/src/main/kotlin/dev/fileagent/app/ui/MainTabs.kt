package dev.fileagent.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.offset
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
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.fileagent.app.R

/** The two main places in the app. */
enum class MainTab { Chat, Files }

/** Room a scrolling list leaves at its end so its last row can scroll clear of the floating bar. */
val MainTabsClearance = 96.dp

/** The bar's full height: 8dp above, the 64dp pill, 12dp below. */
private val MainTabsHeight = 84.dp

private val TabWidth = 76.dp
private val TabGap = 8.dp
private val Ease = CubicBezierEasing(0.2f, 0f, 0f, 1f)

/**
 * Chat and Files: a small pill that floats over the bottom of the screen, so lists scroll behind it.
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
    // The orange highlight slides between the two tabs.
    val slide by animateDpAsState(
        if (selected == MainTab.Files) TabWidth + TabGap else 0.dp,
        tween(280, easing = Ease),
        label = "tabHighlight",
    )
    Box(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 12.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .shadow(8.dp, SuiShape.pill, clip = false)
                .clip(SuiShape.pill)
                .background(c.card)
                .border(1.dp, c.stroke, SuiShape.pill)
                .padding(8.dp),
        ) {
            Box(Modifier.offset(x = slide).width(TabWidth).height(48.dp).clip(SuiShape.pill).background(c.brandLighter))
            Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(TabGap)) {
                Tab(Icons.Outlined.ChatBubbleOutline, stringResource(R.string.tabs_chat), selected == MainTab.Chat) { onSelect(MainTab.Chat) }
                Tab(Icons.Outlined.Folder, stringResource(R.string.chat_files), selected == MainTab.Files) { onSelect(MainTab.Files) }
            }
        }
    }
}

/**
 * Keeps room for the bar in a screen that stacks its content above it (the chat's message box).
 * The bar itself is drawn once over every screen, so it stays put while the pages change.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MainTabsSpace() {
    if (WindowInsets.isImeVisible) return
    Spacer(Modifier.fillMaxWidth().height(MainTabsHeight))
}

/** Icon only; the label is read out by TalkBack. */
@Composable
private fun Tab(icon: ImageVector, label: String, on: Boolean, onClick: () -> Unit) {
    val c = LocalSui.current
    val ink by animateColorAsState(if (on) c.brandDark else c.textSub, tween(200), label = "tabInk")
    Box(
        Modifier.width(TabWidth).height(48.dp).clip(SuiShape.pill)
            .selectable(selected = on, role = Role.Tab, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(24.dp)) }
}

/**
 * In a chat the bar is tucked away so the chat gets the whole screen. This small handle under the
 * message box brings it back. A tap, not a swipe: swiping up from the bottom edge goes home on Android.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MainTabsHandle(onShow: () -> Unit) {
    if (WindowInsets.isImeVisible) return
    val c = LocalSui.current
    val label = stringResource(R.string.tabs_show)
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(
            Modifier.width(160.dp).height(36.dp).clip(SuiShape.pill)
                .clickable(onClickLabel = label, onClick = onShow)
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) { Box(Modifier.width(44.dp).height(5.dp).clip(SuiShape.pill).background(c.textSoft)) }
    }
}
