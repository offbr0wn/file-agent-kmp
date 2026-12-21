package dev.fileagent.app.ui

import dev.fileagent.app.account.HostedPlan
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.unit.IntOffset
import android.net.Uri
import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.fileagent.app.Provider
import dev.fileagent.app.R
import dev.fileagent.app.account.AccountIntent
import dev.fileagent.app.ai.AiIntent
import dev.fileagent.app.chat.ChatIntent
import dev.fileagent.app.chat.ChatState
import dev.fileagent.app.chat.HomeStats
import dev.fileagent.app.chat.SpaceKind
import kotlinx.coroutines.launch

/**
 * File Agent AI: messages left, always in view. Turns orange when running low and red at zero,
 * where it reads "Get more". Tap to see the plan and buy more.
 */
@Composable
internal fun UsagePill(hosted: dev.fileagent.app.account.HostedState, onClick: () -> Unit) {
    val c = LocalSui.current
    val h = hosted
    val left = h.left
    val (fg, bg) = when {
        left <= 0 -> c.errorDark to c.errorLighter
        left <= 25 -> c.brandDark to c.brandLighter
        else -> c.textSub to c.tile
    }
    val label = when {
        left <= 0 -> stringResource(R.string.chat_get_more)
        h.plan == HostedPlan.Plus -> stringResource(R.string.chat_plus_left, left)
        else -> stringResource(R.string.chat_left, left)
    }
    val spoken = if (left <= 0) {
        stringResource(R.string.chat_no_file_agent_ai_messages)
    } else {
        stringResource(R.string.chat_file_agent_ai_messages_left, left)
    }
    Row(
        Modifier.clip(SuiShape.pill).background(bg).clickable(onClick = onClick)
            .semantics { contentDescription = spoken }
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.AutoAwesome, null, tint = fg, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, style = SuiType.sub, color = fg, maxLines = 1)
    }
}

// ---- home (empty chat) ----------------------------------------------------------------

@Composable
internal fun Home(
    chat: ChatUi,
    s: ChatState,
    settings: SettingsUi,
    tidy: AutoTidyUi,
    onQuick: () -> Unit,
    onFolders: () -> Unit,
    /** Free up space, looking for these kinds. */
    onSpace: (Set<SpaceKind>) -> Unit,
    /** Room at the end for the message box floating over the screen. */
    bottom: Dp = 0.dp,
    /** Room at the top for a top bar floating over the screen (Glass). */
    top: Dp = 0.dp,
) {
    val c = LocalSui.current
    val place = s.chatPlaces.firstOrNull()

    // Counts for the orange panel and Quick tidy. Again after an undo, since files moved back.
    LaunchedEffect(place, s.undo.size) {
        if (s.homeStats != null) kotlinx.coroutines.delay(PAGE_MS.toLong())
        chat.onIntent(ChatIntent.LoadHomeStats)
    }
    val stats = s.homeStats?.takeIf { place != null }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = SuiSpace.page, end = SuiSpace.page, top = 8.dp + top, bottom = 8.dp + bottom),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        // Hello, and where we are: the folder name is the button that changes it.
        val hour = remember { java.time.LocalTime.now().hour }
        HomeGreeting(s.chatPlaces, hour, onFolders)

        // What the evening Auto-tidy moved, until it's seen or undone.
        AutoTidyCard(tidy) { chat.onIntent(ChatIntent.ShowFiles(true, it)) }

        // The one big action, kept to one compact row: sort this folder now, free, no AI.
        QuickSortRow(
            title = stringResource(R.string.chat_sort_place, place ?: stringResource(R.string.chat_a_folder)),
            detail = if (stats != null && stats.toSort > 0) {
                stringResource(
                    R.string.chat_files_free_no_ai,
                    pluralStringResource(R.plurals.chat_files_to_sort, stats.toSort, stats.toSort),
                )
            } else {
                stringResource(R.string.chat_free_no_ai_needed)
            },
            onQuick = onQuick,
        )

        // Free up space, free and with no AI: all three at once on top, or one kind from its row.
        QuickTidyList(stats, onSpace)

        if (!s.hasApiKey) {
            PillButton(stringResource(R.string.chat_set_up_ai_to_chat), {
                chat.onIntent(ChatIntent.ShowSettings(true))
            }, icon = Icons.Outlined.ChatBubbleOutline)
        }
    }
}

/** The Quick tidy list: Free up space (all three, with their total) and one row per kind, each count in its row's colours. */
@Composable
internal fun QuickTidyList(stats: HomeStats?, onSpace: (Set<SpaceKind>) -> Unit) {
    val c = LocalSui.current
    Column {
        SectionLabel(stringResource(R.string.chat_quick_tidy))
        ListCard {
            // The top row does all three: orange broom, and the total of what the rows below found.
            val total = stats?.let { it.duplicates + it.bigFiles + it.installers }
            ListRow(
                stringResource(R.string.chat_free_up_space),
                stringResource(R.string.chat_free_up_space_detail),
                leading = { IconTile(Icons.Outlined.CleaningServices, Ink, c.primary) },
                onClick = { onSpace(SpaceKind.entries.toSet()) },
                trailing = { TidyCount(total, c.primary, Ink) },
            )
            ListDivider()
            ListRow(
                stringResource(R.string.space_copies),
                stringResource(R.string.chat_same_file_saved_twice),
                leading = { IconTile(Icons.Outlined.ContentCopy, c.brandDark, c.brandLighter) },
                onClick = { onSpace(setOf(SpaceKind.Copies)) },
                trailing = { TidyCount(stats?.duplicates, c.brandLighter, c.brandDark) },
            )
            ListDivider()
            ListRow(
                stringResource(R.string.space_big_old),
                stringResource(R.string.chat_big_old_detail),
                leading = { IconTile(Icons.Outlined.BarChart, c.infoDark, c.infoLighter) },
                onClick = { onSpace(setOf(SpaceKind.BigOld)) },
                trailing = { TidyCount(stats?.bigFiles, c.infoLighter, c.infoDark) },
            )
            ListDivider()
            ListRow(
                stringResource(R.string.space_installers),
                stringResource(R.string.chat_installers_detail),
                leading = { IconTile(iconForExtension("apk"), c.successDark, c.successLighter) },
                onClick = { onSpace(setOf(SpaceKind.Installers)) },
                trailing = { TidyCount(stats?.installers, c.successLighter, c.successDark) },
            )
        }
    }
}

/** A Quick tidy row's end: how many were found (when known and not zero) in the row's own colours, then an arrow. */
@Composable
private fun TidyCount(count: Int?, bg: Color, fg: Color) {
    val c = LocalSui.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (count != null && count > 0) {
            val found = pluralStringResource(R.plurals.chat_found_count, count, count)
            Text(
                count.toString(),
                style = SuiType.sub.copy(fontWeight = FontWeight.Bold),
                color = fg,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { contentDescription = found }
                    .clip(SuiShape.pill).background(bg).widthIn(min = 28.dp).padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = c.textSoft, modifier = Modifier.size(20.dp))
    }
}

/** Quick sort as one peach (light) or orange (dark) row: what it sorts on the left, a small dark Quick sort button on the right. */
@Composable
internal fun QuickSortRow(title: String, detail: String, onQuick: () -> Unit) {
    val c = LocalSui.current
    val quick = stringResource(R.string.chat_quick_sort)
    val titleStyle = TextStyle(fontFamily = SuiType.family, fontSize = 18.sp, lineHeight = 22.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.2).sp)
    val buttonStyle = SuiType.label.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val density = LocalDensity.current
    androidx.compose.foundation.layout.BoxWithConstraints(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(c.bubble),
    ) {
        // The button sits beside the words while the title fits on one line; on a small phone or
        // with big text it goes under them, so "Sort Downloads" is never cut short.
        val beside = with(density) {
            val titleW = measurer.measure(title, titleStyle).size.width.toDp()
            val buttonW = measurer.measure(quick, buttonStyle).size.width.toDp() + 16.dp + 12.dp + 4.dp + 18.dp
            18.dp + titleW + 12.dp + buttonW + 12.dp <= maxWidth
        }
        val words: @Composable (Modifier) -> Unit = { m ->
            Column(m, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = titleStyle, color = Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    detail,
                    style = SuiType.sub.copy(fontWeight = FontWeight.SemiBold),
                    color = Ink,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        val button: @Composable () -> Unit = {
            Row(
                Modifier.heightIn(min = SuiSpace.tap).clip(SuiShape.pill).background(Ink)
                    .clickable(onClickLabel = quick, onClick = onQuick).padding(start = 16.dp, end = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(quick, style = buttonStyle, color = Color.White)
                Icon(Icons.Rounded.ArrowForward, null, tint = Color.White, modifier = Modifier.size(18.dp))
            }
        }
        if (beside) {
            Row(
                Modifier.fillMaxWidth().padding(start = 18.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                words(Modifier.weight(1f))
                button()
            }
        } else {
            Column(
                Modifier.fillMaxWidth().padding(start = 18.dp, end = 12.dp, top = 14.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                words(Modifier)
                button()
            }
        }
    }
}
