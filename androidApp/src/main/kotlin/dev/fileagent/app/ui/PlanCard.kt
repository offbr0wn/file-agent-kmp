package dev.fileagent.app.ui

import dev.fileagent.app.chat.ChatItem
import dev.fileagent.app.chat.ChatStatus
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Autorenew
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.fileagent.agent.Plan
import dev.fileagent.agent.PlannedAction
import dev.fileagent.agent.destinationFolder
import dev.fileagent.agent.groupByDestination
import dev.fileagent.agent.isRename
import dev.fileagent.app.R
import dev.fileagent.app.chat.ChatIntent

// ---- plan --------------------------------------------------------------------------

internal fun PlannedAction.path(): String = when (this) {
    is PlannedAction.Move -> from
    is PlannedAction.Delete -> path
    is PlannedAction.Mkdir -> path
    is PlannedAction.Zip -> to
    is PlannedAction.Unzip -> path
    is PlannedAction.Copy -> from
}

private fun parentName(path: String): String = path.trim('/').substringBeforeLast('/', "").substringAfterLast('/').ifBlank { "place" }

/** The folder a file goes to. Renames stay where they are, so they have none. */
private fun PlannedAction.destination(): String? = when {
    this is PlannedAction.Move && !isRename() -> to.substringBeforeLast('/', "").substringAfterLast('/')
    this is PlannedAction.Copy -> to.substringBeforeLast('/', "").substringAfterLast('/')
    else -> null
}

/** The name a move or copy gives its file in the new folder. */
private fun PlannedAction.destinationName(): String = when (this) {
    is PlannedAction.Move -> to.substringAfterLast('/')
    is PlannedAction.Copy -> to.substringAfterLast('/')
    else -> path().substringAfterLast('/')
}

/**
 * The whole folder a group of files goes to, "Download › Sorted › Images", shown once above them,
 * with a tag when the plan makes that folder. Long paths wrap instead of being cut.
 */
@Composable
private fun DestinationHeader(folder: String, isNew: Boolean) {
    val c = LocalSui.current
    val label = stringResource(R.string.plan_goes_to, folder.trim('/').split('/').joinToString(" › "))
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}
            .padding(start = SuiSpace.pad, end = SuiSpace.pad, top = SuiSpace.inner + 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        IconTile(Icons.Outlined.Folder, c.brandDark, c.brandLighter, size = 28.dp)
        Text(
            folder.trim('/').split('/').joinToString(" › "),
            style = TextStyle(fontFamily = SuiType.family, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold),
            color = c.text,
            modifier = Modifier.weight(1f).semantics { contentDescription = label },
        )
        if (isNew) {
            Text(
                stringResource(R.string.plan_new_folder_tag),
                style = TextStyle(fontFamily = SuiType.family, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold),
                color = c.brandDark,
                modifier = Modifier.clip(SuiShape.pill).background(c.brandLighter).padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
    }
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
    applyingFraction: Float? = null,
    canStop: Boolean = false,
    updated: Boolean = false,
) {
    val c = LocalSui.current
    val files = plan.actions.withIndex().filter { it.value !is PlannedAction.Mkdir }
    // A plan with only new folders still shows them, so the card is never "0 of 0".
    val foldersOnly = files.isEmpty()
    // Files going to the same folder sit together under that folder's whole path.
    val rows = groupByDestination(if (foldersOnly) plan.actions.withIndex().toList() else files)
    val deletes = rows.count { it.value is PlannedAction.Delete }
    val moves = rows.count { it.value is PlannedAction.Move }
    val renames = rows.count { it.value.isRename() }
    val allRenames = renames > 0 && renames == rows.size
    val zips = rows.count { it.value is PlannedAction.Zip }
    val unzips = rows.count { it.value is PlannedAction.Unzip }
    val allPacking = rows.isNotEmpty() && zips + unzips == rows.size
    val copies = rows.count { it.value is PlannedAction.Copy }
    val allCopies = copies > 0 && copies == rows.size
    // How many folders and files go into the zips, for "2 folders, into 1 zip."
    val packed = rows.mapNotNull { it.value as? PlannedAction.Zip }.flatMap { it.paths }
    val packedFolders = packed.count { p ->
        // Phone folders are checked on disk; a NAS path counts as a folder when its name has no dot.
        chat.localFileFor(p)?.isDirectory ?: ('.' !in p.substringAfterLast('/').drop(1))
    }
    val ticked = rows.count { it.index in selected }
    // "Show 1 more" takes as much room as the row it hides, so one extra row is simply shown.
    val foldable = rows.size > SHORT_PLAN + 1
    val shown = if (expanded || !foldable) rows else rows.take(SHORT_PLAN)
    // Short labels so the button never wraps. The count lives in the card header.
    val verb = when {
        allPacking && unzips == 0 -> if (packed.size == packedFolders) {
            pluralStringResource(R.plurals.plan_zip_folders, packed.size)
        } else {
            pluralStringResource(R.plurals.plan_zip_files, packed.size)
        }
        allPacking && zips == 0 -> stringResource(R.string.plan_unzip)
        allCopies -> pluralStringResource(R.plurals.plan_copy_files, rows.size)
        foldersOnly -> if (rows.size == 1) stringResource(R.string.plan_make_folder) else stringResource(R.string.plan_make_folders)
        deletes > 0 && moves == 0 -> stringResource(R.string.chat_move_to_bin)
        allRenames -> pluralStringResource(R.plurals.plan_rename_files, rows.size)
        deletes == 0 && renames == 0 -> pluralStringResource(R.plurals.plan_move_files, rows.size)
        else -> stringResource(R.string.plan_apply)
    }
    val noun = when {
        !foldersOnly -> pluralStringResource(R.plurals.plan_noun_files, rows.size)
        rows.size == 1 -> stringResource(R.string.plan_noun_folder)
        else -> stringResource(R.string.plan_noun_folders)
    }

    val places = rows.mapNotNull { it.value.destination() }.distinct().size
    val fly = LocalFlyAway.current
    val look = planLook(chat)
    var binAt by remember { mutableStateOf<Offset?>(null) }
    val binLabel = stringResource(R.string.settings_bin)
    // Show more / fewer opens and closes smoothly instead of jumping.
    // A plan a later message changed gets an orange ring, so it reads as the new version.
    val ring = if (updated) Modifier.border(2.dp, c.brand, SuiShape.card) else Modifier
    Column(
        Modifier.fillMaxWidth().cardSurface(c, classicEdge = false).then(ring)
            .animateContentSize(tween(SuiMotion.MOVE, easing = SuiMotion.Ease)),
    ) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionLabel(stringResource(R.string.plan_the_plan))
                if (updated) {
                    Spacer(Modifier.width(SuiSpace.inner))
                    UpdatedTag()
                }
            }
            BoldHeadline(
                when {
                    allPacking && unzips == 0 -> stringResource(
                        R.string.plan_count_noun,
                        packed.size,
                        when {
                            packedFolders == packed.size && packed.size == 1 -> stringResource(R.string.plan_noun_folder)
                            packedFolders == packed.size -> stringResource(R.string.plan_noun_folders)
                            else -> pluralStringResource(R.plurals.plan_noun_files, packed.size)
                        },
                    )
                    allPacking && zips == 0 -> pluralStringResource(R.plurals.plan_n_zips, unzips, unzips)
                    else -> stringResource(R.string.plan_count_noun, rows.size, noun)
                },
                when {
                    allPacking && unzips == 0 -> pluralStringResource(R.plurals.plan_into_zips, zips, zips)
                    allPacking && zips == 0 -> pluralStringResource(R.plurals.plan_into_new_folders, unzips)
                    allCopies && places == 1 -> stringResource(R.string.plan_copied_to, rows.first().value.destination().orEmpty())
                    allCopies -> stringResource(R.string.plan_copied_to_folders, places)
                    foldersOnly -> stringResource(R.string.plan_ready_to_make)
                    deletes > 0 && moves == 0 -> stringResource(R.string.plan_to_the_bin)
                    allRenames || (places == 0 && renames > 0) -> stringResource(R.string.plan_new_names)
                    places > 1 -> stringResource(R.string.plan_folders, places)
                    else -> stringResource(R.string.plan_1_folder)
                },
                size = 30,
            )
        }
        Column {
            ListRow(
                stringResource(R.string.plan_of_picked, ticked, rows.size),
                when {
                    allPacking && unzips == 0 -> stringResource(R.string.plan_will_zip)
                    allPacking && zips == 0 -> stringResource(R.string.plan_will_unzip)
                    allCopies -> stringResource(R.string.plan_will_copy)
                    foldersOnly -> stringResource(R.string.plan_new)
                    deletes > 0 && moves == 0 -> stringResource(R.string.plan_go_to_the_bin)
                    allRenames -> stringResource(R.string.plan_will_rename)
                    else -> stringResource(R.string.plan_will_move)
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
                        if (ticked == rows.size) stringResource(R.string.plan_untick_all) else stringResource(R.string.plan_tick_all),
                        style = SuiType.labelSm,
                        // Faded while files are being moved or the AI is busy: tapping it then does nothing.
                        color = if (enabled) c.textSub else c.textSub.copy(alpha = 0.4f),
                        modifier = Modifier.heightIn(min = SuiSpace.tap).clip(SuiShape.pill).clickable(enabled = enabled, role = Role.Button) {
                            chat.onIntent(ChatIntent.ToggleGroup(rows.map { it.index }))
                        }.wrapContentHeight().padding(horizontal = 8.dp),
                    )
                },
            )
            // New folders the plan makes, so their header can say "New folder".
            val madeFolders = plan.actions.mapNotNull { (it as? PlannedAction.Mkdir)?.path?.trim('/') }.toSet()
            shown.forEachIndexed { at, (i, a) ->
                val path = a.path()
                val name = path.substringAfterLast('/')
                val folder = a.destinationFolder()
                if (folder != null && folder != shown.getOrNull(at - 1)?.value?.destinationFolder()) {
                    ListDivider(inset = 0.dp)
                    DestinationHeader(folder, isNew = folder in madeFolders || remember(folder) { chat.localFileFor(folder)?.exists() == false })
                } else {
                    ListDivider()
                }
                val size = if (folder != null) remember(path) { chat.localFileFor(path)?.takeIf { it.isFile }?.length() } else null
                val meta: String? = if (folder != null) {
                    // The header already says where it goes, so the row says how big it is,
                    // or the new name when a copy can't keep the old one.
                    val newName = a.destinationName()
                    when {
                        newName != name -> stringResource(R.string.plan_saved_as, newName)
                        size != null -> sizeLabel(size)
                        else -> null
                    }
                } else when (a) {
                    is PlannedAction.Delete -> stringResource(R.string.plan_to_bin)
                    is PlannedAction.Move -> if (a.isRename()) {
                        stringResource(R.string.plan_rename_to, a.to.substringAfterLast('/'))
                    } else {
                        a.destination()?.let { stringResource(R.string.plan_to, it) } ?: ""
                    }
                    is PlannedAction.Mkdir -> stringResource(R.string.plan_new_folder_in, parentName(path))
                    is PlannedAction.Zip -> stringResource(
                        R.string.plan_zip_of,
                        a.paths.joinToString(", ") { it.substringAfterLast('/') },
                        parentName(a.to),
                    )
                    is PlannedAction.Unzip -> stringResource(R.string.plan_unzip_into, a.to.substringAfterLast('/'))
                    is PlannedAction.Copy -> if (a.to.substringAfterLast('/') != name) {
                        stringResource(R.string.plan_copy_to_as, a.destination().orEmpty(), a.to.substringAfterLast('/'))
                    } else {
                        stringResource(R.string.plan_copy_to, a.destination().orEmpty())
                    }
                }
                Box(Modifier.flyAwaySource(PLAN_KEY + path)) {
                    ListRow(
                        name,
                        meta,
                        leading = {
                            if (a is PlannedAction.Mkdir) IconTile(Icons.Outlined.Folder) else FileTile(name, remember(path) { chat.localFileFor(path) }, path)
                        },
                        onClick = if (enabled) ({ chat.onIntent(ChatIntent.Toggle(i)) }) else null,
                        trailing = {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                // Check a file before it goes: the eye opens it, the rest of the row ticks.
                                if (a is PlannedAction.Delete) LookButton(name, { look(path) }, enabled = applying == null)
                                RoundTick(i in selected)
                            }
                        },
                    )
                }
            }
            if (foldable) {
                ListDivider(inset = 0.dp)
                Text(
                    if (expanded) stringResource(R.string.chat_show_fewer) else stringResource(R.string.plan_show_more, rows.size - SHORT_PLAN),
                    style = SuiType.labelSm,
                    color = c.textSub,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onExpand)
                        .heightIn(min = SuiSpace.tap).wrapContentHeight(),
                )
            }
        }
        OrangePanel(shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)) {
            if (applying != null) {
                // Big videos to a NAS take a while: show it is working.
                Text(applying, style = SuiType.label, color = Ink)
                if (applyingFraction != null) {
                    LinearProgressIndicator(
                        progress = { applyingFraction },
                        modifier = Modifier.fillMaxWidth().height(5.dp).clip(SuiShape.pill),
                        color = Ink,
                        trackColor = Ink.copy(alpha = 0.18f),
                        drawStopIndicator = {},
                    )
                } else {
                    LinearProgressIndicator(
                        Modifier.fillMaxWidth().height(5.dp).clip(SuiShape.pill),
                        color = Ink,
                        trackColor = Ink.copy(alpha = 0.18f),
                    )
                }
                if (canStop) {
                    // Zips and copies run in the background service, so leaving the app is fine.
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(R.string.plan_keeps_going),
                            style = SuiType.bodySm,
                            color = Ink,
                            modifier = Modifier.weight(1f),
                        )
                        InkTextButton(stringResource(R.string.plan_stop), { chat.onIntent(ChatIntent.StopApply) })
                    }
                } else {
                    Text(stringResource(R.string.plan_keep_the_app_open_until), style = SuiType.bodySm, color = Ink)
                }
            } else {
                InkButton(
                    if (ticked == rows.size ||
                        ticked == 0
                    ) {
                        verb
                    } else {
                        stringResource(R.string.plan_verb_count, verb, ticked)
                    },
                    {
                        // Files going to the bin drop into the bin on this button.
                        val picked = rows.filter { it.index in selected }
                        if (deletes > 0 && moves == 0) {
                            val keys = picked.map { PLAN_KEY + it.value.path() }
                            fly.launch(keys, FlyTo.Bin, binAt) { it.substringAfterLast('/') }
                        } else if (moves > 0 && !foldersOnly) {
                            // Tidying: each file flies into a tile for the folder it goes to.
                            // Renamed files stay put, so they don't fly anywhere.
                            val dest = picked.filter { !it.value.isRename() }.associate { PLAN_KEY + it.value.path() to (it.value.destination() ?: binLabel) }
                            if (dest.isNotEmpty()) fly.launch(dest.keys, FlyTo.Folders, dest = dest) { it.substringAfterLast('/') }
                        }
                        chat.onIntent(ChatIntent.ApplyPlan)
                    },
                    Modifier.onGloballyPositioned { binAt = it.boundsInRoot().center },
                    enabled = enabled && ticked > 0,
                    icon = when {
                        allPacking && zips == 0 -> Icons.Outlined.Unarchive
                        allPacking -> Icons.Outlined.FolderZip
                        allCopies -> Icons.Outlined.ContentCopy
                        deletes > 0 -> Icons.Outlined.DeleteOutline
                        else -> null
                    },
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    InkTextButton(stringResource(R.string.plan_not_now), { chat.onIntent(ChatIntent.DiscardPlan) })
                    Spacer(Modifier.weight(1f))
                    // The bin clears itself after 7 days, so a delete can't be undone for ever.
                    val undo = if (deletes > 0) R.string.plan_undo_for_7_days else R.string.plan_undo_any_time
                    Text(stringResource(undo), style = SuiType.bodySm, color = Ink)
                }
            }
        }
    }
}

@Composable
internal fun PlanClosed(item: ChatItem) {
    val c = LocalSui.current
    val label = when (item.status) {
        ChatStatus.Applied -> stringResource(R.string.plan_applied)
        ChatStatus.Discarded -> stringResource(R.string.plan_discarded)
        else -> stringResource(R.string.plan_pending)
    }
    Row(
        Modifier.fillMaxWidth().clip(SuiShape.card).border(1.dp, c.stroke, SuiShape.card).padding(SuiSpace.pad),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            item.text.ifBlank {
                stringResource(R.string.plan_plan)
            },
            style = SuiType.bodySm,
            color = c.textSub,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(SuiSpace.inner))
        Text(label, style = SuiType.labelSm, color = if (item.status == ChatStatus.Applied) c.successDark else c.textSoft)
    }
}

/** Plan rows fly to the bin under this prefix, so they never clash with Files rows. */
private const val PLAN_KEY = "plan:"

/** How many rows a long plan shows before "Show more". */
private const val SHORT_PLAN = 4

/** Small orange "Updated" tag on a plan card that a later message changed. Dark orange text keeps it readable (WCAG AA). */
@Composable
private fun UpdatedTag() {
    val c = LocalSui.current
    Row(
        Modifier.padding(bottom = SuiSpace.inner).clip(SuiShape.pill).background(c.brandLighter)
            .padding(horizontal = 10.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(Icons.Outlined.Autorenew, contentDescription = null, tint = c.brandDark, modifier = Modifier.size(14.dp))
        Text(
            stringResource(R.string.plan_updated),
            style = TextStyle(fontFamily = SuiType.family, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold),
            color = c.brandDark,
        )
    }
}
