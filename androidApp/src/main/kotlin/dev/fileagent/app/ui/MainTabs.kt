package dev.fileagent.app.ui

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.runtime.compositionLocalOf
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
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

/** Lets the chat's round Files button and the pill share bounds, so one grows into the other. */
@OptIn(ExperimentalSharedTransitionApi::class)
class TabsMorph(val shared: SharedTransitionScope, val scope: AnimatedVisibilityScope)

val LocalTabsMorph = compositionLocalOf<TabsMorph?> { null }

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun Modifier.tabsMorph(): Modifier {
    val m = LocalTabsMorph.current ?: return this
    return with(m.shared) {
        this@tabsMorph.sharedBounds(
            rememberSharedContentState("main-tabs"),
            m.scope,
            boundsTransform = { _, _ -> tween(280, easing = Ease) },
            clipInOverlayDuringTransition = OverlayClip(SuiShape.pill),
        )
    }
}

/** The two main places in the app. */
enum class MainTab { Chat, Files }

/** Room a scrolling list leaves at its end so its last row can scroll clear of the floating bar. */
val MainTabsClearance = 96.dp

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
                .tabsMorph()
                .shadow(8.dp, SuiShape.pill, clip = false)
                .clip(SuiShape.pill)
                .background(c.card)
                .border(1.dp, c.stroke, SuiShape.pill)
                .padding(8.dp),
        ) {
            Box(Modifier.offset { IntOffset(slide.roundToPx(), 0) }.width(TabWidth).height(48.dp).clip(SuiShape.pill).background(c.brandLighter))
            Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(TabGap)) {
                Tab(Icons.Outlined.ChatBubbleOutline, stringResource(R.string.tabs_chat), selected == MainTab.Chat) { onSelect(MainTab.Chat) }
                Tab(Icons.Outlined.Folder, stringResource(R.string.chat_files), selected == MainTab.Files) { onSelect(MainTab.Files) }
            }
        }
    }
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
 * In the chat the pill shrinks to this one round button beside the message box, so the chat keeps
 * its room and Files is still one tap away. Hidden while the keyboard is up, like the pill.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MainTabsButton(onFiles: () -> Unit) {
    if (WindowInsets.isImeVisible) return
    val c = LocalSui.current
    val label = stringResource(R.string.chat_files)
    Box(
        Modifier
            .tabsMorph()
            .size(56.dp)
            .shadow(8.dp, CircleShape, clip = false)
            .clip(CircleShape)
            .background(c.card)
            .border(1.dp, c.stroke, CircleShape)
            .clickable(role = Role.Tab, onClickLabel = label, onClick = onFiles)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Icon(Icons.Outlined.Folder, contentDescription = null, tint = c.textSub, modifier = Modifier.size(24.dp)) }
}
