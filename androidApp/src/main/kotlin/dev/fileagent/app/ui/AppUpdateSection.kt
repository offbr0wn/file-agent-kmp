package dev.fileagent.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.fileagent.app.R
import dev.fileagent.app.update.UpdateIntent
import dev.fileagent.app.update.UpdateStep

/**
 * Settings > App: the version, a manual "Check for updates", and the switch that checks each
 * time the app opens. When there is a newer version, a card above gets it.
 * [restartsToInstall]: Play finishes with a restart, the GitHub version with Android's install screen.
 */
@Composable
fun AppUpdateSection(
    version: String,
    step: UpdateStep,
    autoCheck: Boolean,
    restartsToInstall: Boolean,
    onIntent: (UpdateIntent) -> Unit,
    /** Opens the Google Play page. Null (the GitHub version) leaves the row out. */
    onRate: (() -> Unit)? = null,
) {
    val c = LocalSui.current
    Column(verticalArrangement = Arrangement.spacedBy(SuiSpace.inner)) {
        when (step) {
            is UpdateStep.Available -> UpdateBanner(
                title = stringResource(R.string.update_new_version_ready),
                meta = step.info.version,
                note = stringResource(R.string.update_new_version_note),
                button = stringResource(R.string.settings_update),
                onClick = { onIntent(UpdateIntent.Install) },
            )
            is UpdateStep.Downloading -> UpdateBanner(
                title = stringResource(R.string.update_downloading),
                meta = "${step.percent}%",
                note = stringResource(R.string.update_keep_using),
                progress = step.percent / 100f,
            )
            is UpdateStep.Ready -> UpdateBanner(
                title = stringResource(R.string.update_downloaded),
                meta = step.info.version,
                note = stringResource(if (restartsToInstall) R.string.update_restart_note else R.string.update_install_note),
                button = stringResource(if (restartsToInstall) R.string.update_restart else R.string.update_install),
                onClick = { onIntent(UpdateIntent.Finish) },
            )
            else -> Unit
        }
        ListCard {
            SettingRow(stringResource(R.string.settings_version), version, chevron = false, icon = Icons.Outlined.Info)
            ListDivider()
            if (onRate != null) {
                SettingRow(
                    stringResource(R.string.settings_rate),
                    "",
                    icon = Icons.Outlined.StarBorder,
                    sub = stringResource(R.string.settings_rate_sub),
                    onClick = onRate,
                )
                ListDivider()
            }
            val busy = step is UpdateStep.Checking || step is UpdateStep.Downloading
            Row(
                Modifier.fillMaxWidth().heightIn(min = SuiSpace.row)
                    .clickable(enabled = !busy) { onIntent(UpdateIntent.Check()) }
                    .padding(horizontal = SuiSpace.pad, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SettingIcon(Icons.Outlined.SystemUpdate)
                Spacer(Modifier.width(SuiSpace.inner))
                Text(stringResource(R.string.settings_check_for_updates), style = SuiType.body, color = c.text)
                Spacer(Modifier.width(SuiSpace.inner))
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    val status = SuiType.bodySm.copy(fontSize = 15.sp)
                    when (step) {
                        UpdateStep.Checking -> {
                            CircularProgressIndicator(Modifier.size(16.dp), color = c.textSoft, strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.update_checking), style = status, color = c.textSoft)
                        }
                        UpdateStep.UpToDate -> {
                            Icon(Icons.Outlined.CheckCircle, null, tint = c.successDark, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.update_up_to_date), style = status, color = c.textSub)
                        }
                        is UpdateStep.Failed ->
                            Text(
                                step.reason ?: stringResource(if (step.whileChecking) R.string.update_cant_check else R.string.update_failed),
                                style = status, color = c.textSoft, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        else -> Icon(Icons.Outlined.Refresh, null, tint = c.textSoft, modifier = Modifier.size(20.dp))
                    }
                }
            }
            ListDivider()
            Row(
                Modifier.fillMaxWidth().heightIn(min = SuiSpace.row).semantics(mergeDescendants = true) {}
                    .padding(horizontal = SuiSpace.pad, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SettingIcon(Icons.Outlined.Schedule)
                Spacer(Modifier.width(SuiSpace.inner))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.update_check_on_open), style = SuiType.body, color = c.text)
                    Text(stringResource(R.string.update_check_on_open_note), style = SuiType.bodySm, color = c.textSoft)
                }
                Switch(
                    checked = autoCheck,
                    onCheckedChange = { onIntent(UpdateIntent.SetAutoCheck(it)) },
                    colors = SwitchDefaults.colors(
                        checkedTrackColor = c.brand,
                        checkedThumbColor = Color.White,
                        checkedBorderColor = c.brand,
                        uncheckedTrackColor = c.tile,
                        uncheckedThumbColor = c.textSoft,
                        uncheckedBorderColor = c.stroke,
                    ),
                )
            }
        }
    }
}

@Composable
private fun UpdateBanner(
    title: String,
    meta: String,
    note: String,
    button: String? = null,
    onClick: () -> Unit = {},
    progress: Float? = null,
) {
    val c = LocalSui.current
    Column(
        Modifier.fillMaxWidth().clip(SuiShape.card).background(c.brandLighter).padding(SuiSpace.pad),
        verticalArrangement = Arrangement.spacedBy(SuiSpace.inner),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.ArrowUpward, null, tint = c.brandDark, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(title, style = SuiType.label, color = c.brandDark, modifier = Modifier.weight(1f))
            Text(meta, style = SuiType.bodySm, color = c.brandDark)
        }
        Text(note, style = SuiType.bodySm, color = c.text)
        if (progress != null) {
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(SuiShape.pill),
                color = c.brand,
                trackColor = c.tile,
                drawStopIndicator = {},
            )
        }
        if (button != null) PillButton(button, onClick, Modifier.fillMaxWidth(), primary = true)
    }
}

/** Shown once over the chat when the app opens and a newer version is out. */
@Composable
fun UpdateNotice(version: String, onLater: () -> Unit, onUpdate: () -> Unit, modifier: Modifier = Modifier) {
    val c = LocalSui.current
    Row(
        modifier.fillMaxWidth().clip(SuiShape.card).background(c.strong)
            .padding(start = SuiSpace.pad, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.update_new_version_out), style = SuiType.label, color = c.onStrong)
            Text(version, style = SuiType.bodySm, color = c.onStrong.copy(alpha = 0.7f))
        }
        Text(
            stringResource(R.string.update_later),
            style = SuiType.labelSm,
            color = c.onStrong.copy(alpha = 0.8f),
            modifier = Modifier.clip(SuiShape.pill).clickable(role = Role.Button, onClick = onLater)
                .heightIn(min = SuiSpace.tap).wrapContentHeight().padding(horizontal = 14.dp),
        )
        PillButton(stringResource(R.string.settings_update), onUpdate, primary = true, small = true)
    }
}
