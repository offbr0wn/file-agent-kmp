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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Refresh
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Where a Google Play update is, as the App section shows it. */
sealed interface PlayUpdateUi {
    data object Idle : PlayUpdateUi

    data object Checking : PlayUpdateUi

    data object UpToDate : PlayUpdateUi

    data class Available(val version: String) : PlayUpdateUi

    data class Downloading(val version: String, val percent: Int) : PlayUpdateUi

    data class Ready(val version: String) : PlayUpdateUi
}

/** The App section of Settings for the Play version: version, a manual check and the auto-check switch. */
@Composable
fun AppUpdateSection(
    version: String,
    update: PlayUpdateUi,
    autoCheck: Boolean,
    onCheck: () -> Unit,
    onUpdate: () -> Unit,
    onRestart: () -> Unit,
    onAutoCheck: (Boolean) -> Unit,
) {
    val c = LocalSui.current
    Column(verticalArrangement = Arrangement.spacedBy(SuiSpace.inner)) {
        when (update) {
            is PlayUpdateUi.Available -> UpdateBanner(
                title = "New version ready",
                meta = update.version,
                note = "Takes about a minute. You can keep using the app while it downloads.",
                button = "Update",
                onClick = onUpdate,
            )
            is PlayUpdateUi.Downloading -> UpdateBanner(
                title = "Downloading update",
                meta = "${update.percent}%",
                note = "You can keep using the app.",
                progress = update.percent / 100f,
            )
            is PlayUpdateUi.Ready -> UpdateBanner(
                title = "Update downloaded",
                meta = update.version,
                note = "Restart File Agent to finish. Your chats stay as they are.",
                button = "Restart to update",
                onClick = onRestart,
            )
            else -> Unit
        }
        ListCard {
            SettingRow("Version", version, chevron = false)
            ListDivider(inset = SuiSpace.pad)
            val busy = update == PlayUpdateUi.Checking
            Row(
                Modifier.fillMaxWidth().heightIn(min = SuiSpace.row)
                    .clickable(enabled = !busy, onClick = onCheck)
                    .padding(horizontal = SuiSpace.pad),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Check for updates", style = SuiType.body, color = c.text, modifier = Modifier.weight(1f))
                when (update) {
                    PlayUpdateUi.Checking -> {
                        CircularProgressIndicator(Modifier.size(16.dp), color = c.textSoft, strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("Checking", style = SuiType.bodySm.copy(fontSize = 15.sp), color = c.textSoft)
                    }
                    PlayUpdateUi.UpToDate -> {
                        Icon(Icons.Outlined.CheckCircle, null, tint = c.successDark, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Up to date", style = SuiType.bodySm.copy(fontSize = 15.sp), color = c.textSub)
                    }
                    else -> Icon(Icons.Outlined.Refresh, null, tint = c.textSoft, modifier = Modifier.size(20.dp))
                }
            }
            ListDivider(inset = SuiSpace.pad)
            Row(
                Modifier.fillMaxWidth().heightIn(min = SuiSpace.row).padding(horizontal = SuiSpace.pad, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Check when the app opens", style = SuiType.body, color = c.text)
                    Text("Tells you when a new version is out.", style = SuiType.bodySm, color = c.textSoft)
                }
                Switch(
                    checked = autoCheck,
                    onCheckedChange = onAutoCheck,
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

/** Shown once over the chat when the app opens and Play has a newer version. */
@Composable
fun UpdateNotice(version: String, onLater: () -> Unit, onUpdate: () -> Unit) {
    val c = LocalSui.current
    Row(
        Modifier.fillMaxWidth().clip(SuiShape.card).background(c.strong).padding(start = SuiSpace.pad, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("New version out", style = SuiType.label, color = c.onStrong)
            Text(version, style = SuiType.bodySm, color = c.onStrong.copy(alpha = 0.7f))
        }
        Text(
            "Later",
            style = SuiType.labelSm,
            color = c.onStrong.copy(alpha = 0.8f),
            modifier = Modifier.clip(SuiShape.pill).clickable(onClick = onLater).padding(horizontal = 14.dp, vertical = 12.dp),
        )
        PillButton("Update", onUpdate, primary = true, small = true)
    }
}
