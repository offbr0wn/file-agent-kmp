package dev.fileagent.app.ui

import dev.fileagent.app.account.HostedPlan
import dev.fileagent.app.backup.BackupTask
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.style.TextAlign
import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.fileagent.app.R
import dev.fileagent.app.account.AccountIntent
import dev.fileagent.app.account.SignInReason

/** Cloud backup: on or off, last backup, space used, and restore. Shown in its own sheet from Settings. */
@Composable
internal fun CloudBackupSection(account: AccountUi, onTurnOff: () -> Unit, onDeleteBackup: () -> Unit) {
    val c = LocalSui.current
    val b = account.state.backup
    val plus = account.state.hosted.plan == HostedPlan.Plus
    val signedIn = account.state.hosted.signedIn
    run {
        Column(Modifier.fillMaxWidth().padding(horizontal = SuiSpace.page).padding(bottom = SuiSpace.section), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // Cloud backup is a Plus feature. Without Plus: a Plus badge when it's off, and a
            // Paused card when it's on but the server won't take new files (Plus ended).
            val paused = b.on && !plus && (account.state.hosted.signedIn || b.paused)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.settings_cloud_backup),
                    style = SuiType.title,
                    color = c.text,
                    modifier = Modifier.weight(1f),
                )
                when {
                    paused -> BackupBadge(stringResource(R.string.settings_backup_paused), Icons.Rounded.Pause)
                    !plus && !b.on -> BackupBadge(stringResource(R.string.settings_plus_badge), Icons.Outlined.Lock)
                }
            }
            if (!b.on) {
                Text(
                    stringResource(R.string.settings_chats_and_pictures_encrypted_and),
                    style = SuiType.bodySm,
                    color = c.textSoft,
                )
                val label = when {
                    !signedIn -> stringResource(R.string.settings_sign_in_to_back_up)
                    plus -> stringResource(R.string.settings_turn_on_cloud_backup)
                    else -> stringResource(R.string.settings_get_plus_to_turn_on)
                }
                PillButton(
                    label,
                    {
                        when {
                            !signedIn -> account.onIntent(AccountIntent.AskSignIn(SignInReason.Backup))
                            plus -> account.onIntent(AccountIntent.BackupOn)
                            else -> account.onIntent(AccountIntent.Buy(dev.fileagent.app.account.Product.Plus))
                        }
                    },
                    Modifier.fillMaxWidth(),
                    primary = true,
                    enabled = !b.busy,
                    loading = b.task == BackupTask.TurnOn,
                )
                if (signedIn && !plus) {
                    Text(
                        stringResource(R.string.settings_plus_backup_price),
                        style = SuiType.bodySm,
                        color = c.textSub,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            } else if (paused) {
                val last = if (b.lastSync == 0L) {
                    stringResource(R.string.settings_not_yet)
                } else {
                    android.text.format.DateUtils.getRelativeTimeSpanString(b.lastSync).toString()
                }
                Text(
                    stringResource(R.string.settings_last_backup, last) +
                        (if (b.quota > 0) stringResource(R.string.settings_of, sizeLabel(b.used), sizeLabel(b.quota)) else ""),
                    style = SuiType.bodySm,
                    color = c.textSub,
                )
                Text(stringResource(R.string.settings_backup_paused_body), style = SuiType.bodySm, color = c.textSoft)
                PillButton(
                    stringResource(R.string.settings_get_plus_to_keep_backing_up),
                    { account.onIntent(AccountIntent.Buy(dev.fileagent.app.account.Product.Plus)) },
                    Modifier.fillMaxWidth(),
                    primary = true,
                    enabled = !b.busy,
                )
            } else {
                val last = if (b.lastSync ==
                    0L
                ) {
                    stringResource(R.string.settings_not_yet)
                } else {
                    dev.fileagent.app.backup.BackupNotes.lastBackup(b.lastSync, System.currentTimeMillis()) {
                        android.text.format.DateUtils.getRelativeTimeSpanString(b.lastSync).toString()
                    }
                }
                val idleLine = stringResource(R.string.settings_last_backup, last) +
                    (if (b.quota > 0) stringResource(R.string.settings_of, sizeLabel(b.used), sizeLabel(b.quota)) else "")
                // The cloud fills while a backup or restore runs, then turns green with a tick.
                val filling = b.task == BackupTask.Sync || b.task == BackupTask.Restore
                var wasFilling by remember { mutableStateOf(false) }
                var cloudDone by remember { mutableStateOf(false) }
                LaunchedEffect(b.task) {
                    if (filling) {
                        wasFilling = true
                        cloudDone = false
                    } else if (wasFilling) {
                        wasFilling = false
                        if (b.noteGood) {
                            cloudDone = true
                            kotlinx.coroutines.delay(CLOUD_DONE_SHOW_MS)
                            cloudDone = false
                        }
                    }
                }
                AnimatedVisibility(
                    filling || cloudDone,
                    enter = fadeIn(tween(SuiMotion.FADE)) + expandVertically(tween(SuiMotion.MOVE, easing = SuiMotion.Ease)),
                    exit = fadeOut(tween(SuiMotion.FADE)) + shrinkVertically(tween(SuiMotion.MOVE, easing = SuiMotion.Ease)),
                ) {
                    BackupCloud(filling = filling, done = cloudDone)
                }
                // Fades between "Last backup…" and what it is doing now, with a spinner.
                AnimatedContent(
                    b.task,
                    transitionSpec = { fadeIn(tween(SuiMotion.FADE)) togetherWith fadeOut(tween(SuiMotion.FADE)) },
                    label = "backupLine",
                ) { task ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (task != null) {
                            Spinner(c.textSoft, 14.dp)
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(
                            when (task) {
                                null -> idleLine
                                BackupTask.Restore -> stringResource(R.string.settings_bringing_back_chats)
                                BackupTask.TurnOff -> stringResource(R.string.settings_turning_off)
                                else -> stringResource(R.string.settings_backing_up)
                            },
                            style = SuiType.bodySm,
                            color = c.textSub,
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val syncing = b.task == BackupTask.Sync
                    PillButton(
                        stringResource(if (syncing) R.string.settings_backing_up else R.string.settings_back_up_now),
                        { account.onIntent(AccountIntent.BackupNow) },
                        Modifier.weight(1f),
                        enabled = !b.busy,
                        small = true,
                        loading = syncing,
                    )
                    val stopping = b.task == BackupTask.TurnOff
                    PillButton(
                        stringResource(if (stopping) R.string.settings_turning_off else R.string.settings_turn_off),
                        onTurnOff,
                        Modifier.weight(1f),
                        enabled = !b.busy,
                        small = true,
                        loading = stopping,
                    )
                }
            }
            if (signedIn) {
                val restoring = b.task == BackupTask.Restore
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillButton(
                        stringResource(if (restoring) R.string.settings_restoring else R.string.settings_restore_from_cloud),
                        { account.onIntent(AccountIntent.BackupRestore) },
                        Modifier.weight(1f),
                        enabled = !b.busy,
                        small = true,
                        loading = restoring,
                    )
                    if (paused) {
                        val deleting = b.task == BackupTask.TurnOff
                        PillButton(
                            stringResource(if (deleting) R.string.settings_turning_off else R.string.settings_delete_backup),
                            onDeleteBackup,
                            Modifier.weight(1f),
                            enabled = !b.busy,
                            small = true,
                            loading = deleting,
                        )
                    }
                }
            }
            // The result of the last tap: a green tick when it worked.
            AnimatedVisibility(
                b.note != null && !b.busy,
                enter = fadeIn(tween(SuiMotion.FADE)) + expandVertically(tween(SuiMotion.MOVE, easing = SuiMotion.Ease)),
                exit = fadeOut(tween(SuiMotion.FADE)) + shrinkVertically(tween(SuiMotion.MOVE, easing = SuiMotion.Ease)),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (b.noteGood) {
                        Icon(Icons.Rounded.Check, null, tint = c.successDark, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(b.note.orEmpty(), style = SuiType.bodySm, color = if (b.noteGood) c.successDark else c.textSub)
                }
            }
        }
    }
}

/** A small orange label next to "Cloud backup": Plus (locked) or Paused. */
@Composable
internal fun BackupBadge(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector) {
    val c = LocalSui.current
    Row(
        Modifier.clip(RoundedCornerShape(12.dp)).background(c.brandLighter).padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(icon, null, tint = c.brandDark, modifier = Modifier.size(14.dp))
        Text(label, style = SuiType.bodySm, color = c.brandDark, fontWeight = FontWeight.SemiBold)
    }
}

/** How long the green cloud stays after a backup worked. */
private const val CLOUD_DONE_SHOW_MS = 1800L
