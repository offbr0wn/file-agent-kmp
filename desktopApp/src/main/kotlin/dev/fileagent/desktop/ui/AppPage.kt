package dev.fileagent.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.fileagent.desktop.res.Res
import dev.fileagent.desktop.res.check_now
import dev.fileagent.desktop.res.checked_on
import dev.fileagent.desktop.res.checked_today
import dev.fileagent.desktop.res.checking_key
import dev.fileagent.desktop.res.could_not_check
import dev.fileagent.desktop.res.keep_working
import dev.fileagent.desktop.res.look_by_itself
import dev.fileagent.desktop.res.look_by_itself_sub
import dev.fileagent.desktop.res.mb
import dev.fileagent.desktop.res.mb_of_mb
import dev.fileagent.desktop.res.newer_is_out
import dev.fileagent.desktop.res.news_in_this_version
import dev.fileagent.desktop.res.not_checked
import dev.fileagent.desktop.res.stop
import dev.fileagent.desktop.res.this_app
import dev.fileagent.desktop.res.try_again
import dev.fileagent.desktop.res.up_to_date
import dev.fileagent.desktop.res.update_get
import dev.fileagent.desktop.res.update_new
import dev.fileagent.desktop.res.update_ready_sub
import dev.fileagent.desktop.res.update_restart
import dev.fileagent.desktop.res.version_n
import dev.fileagent.desktop.update.NewVersion
import dev.fileagent.desktop.update.UpdateIntent
import dev.fileagent.desktop.update.UpdateState
import dev.fileagent.desktop.update.UpdateStep
import org.jetbrains.compose.resources.stringResource
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Settings › App: which version this is, and getting the next one. */
@Composable
fun AppPage(state: UpdateState, onIntent: (UpdateIntent) -> Unit) {
    val found = state.found
    if (found != null) {
        Section(stringResource(Res.string.update_new)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { Found(found, state, onIntent) }
        }
    }
    Section(stringResource(Res.string.this_app)) {
        SettingRow(Icons.Info, stringResource(Res.string.version_n, state.version), lastLook(state)) { Look(state, onIntent) }
        Hairline()
        SettingRow(
            Icons.Clock,
            stringResource(Res.string.look_by_itself),
            stringResource(Res.string.look_by_itself_sub),
            Modifier.toggleable(state.byItself, role = Role.Switch) { onIntent(UpdateIntent.LookByItself(it)) },
        ) { Switch(state.byItself) }
    }
    if (found == null && state.news.isNotEmpty()) {
        Section(stringResource(Res.string.news_in_this_version)) { Box(Modifier.padding(16.dp)) { News(state.news) } }
    }
}

@Composable
private fun Found(found: NewVersion, state: UpdateState, onIntent: (UpdateIntent) -> Unit) {
    val c = Desk.colors
    Row(verticalAlignment = Alignment.CenterVertically) {
        Line(stringResource(Res.string.version_n, found.name), deskText(16, FontWeight.Bold), Modifier.weight(1f))
        Small(stringResource(Res.string.mb, mb(found.bytes)))
    }
    if (found.news.isNotEmpty()) News(found.news)
    val step = state.step
    if (step is UpdateStep.Downloading) Bar(step.part)
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        when (step) {
            is UpdateStep.Downloading -> {
                Small(stringResource(Res.string.mb_of_mb, mb(step.done), mb(step.total)), Modifier.weight(1f))
                PillButton(stringResource(Res.string.stop), { onIntent(UpdateIntent.Stop) }, c.tile, c.text, height = 34.dp)
            }
            UpdateStep.Ready -> {
                Main(stringResource(Res.string.update_restart), !state.restarting) { onIntent(UpdateIntent.Restart) }
                Small(stringResource(Res.string.update_ready_sub))
            }
            is UpdateStep.Failed -> {
                Main(stringResource(Res.string.try_again)) { onIntent(UpdateIntent.Download) }
                Small(updateProblem(step.problem), color = c.onChip)
            }
            else -> {
                Main(stringResource(Res.string.update_get)) { onIntent(UpdateIntent.Download) }
                Small(stringResource(Res.string.keep_working))
            }
        }
    }
}

@Composable
private fun Main(label: String, enabled: Boolean = true, onClick: () -> Unit) =
    PillButton(label, onClick, Desk.colors.primary, Desk.colors.onPrimary, height = 40.dp, enabled = enabled)

/** "Up to date" and the button that looks again. Not needed once there is something to get. */
@Composable
private fun Look(state: UpdateState, onIntent: (UpdateIntent) -> Unit) {
    if (state.found != null) return
    val c = Desk.colors
    val checking = state.step == UpdateStep.Checking
    if (state.step == UpdateStep.Idle && state.checkedAt != null) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Tick, null, Modifier.size(16.dp), tint = c.onGreen)
            Line(stringResource(Res.string.up_to_date), deskText(13, FontWeight.SemiBold), color = c.onGreen)
        }
    }
    PillButton(
        stringResource(if (checking) Res.string.checking_key else Res.string.check_now),
        { onIntent(UpdateIntent.Check) },
        c.tile,
        c.text,
        height = 34.dp,
        style = deskText(13, FontWeight.SemiBold),
        enabled = !checking,
    )
}

private val clock = DateTimeFormatter.ofPattern("HH:mm")

@Composable
private fun lastLook(state: UpdateState): String {
    val at = state.checkedAt
    return when {
        state.found != null -> stringResource(Res.string.newer_is_out)
        state.step == UpdateStep.CouldNotCheck -> stringResource(Res.string.could_not_check)
        at == null -> stringResource(Res.string.not_checked)
        else -> {
            val time = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault())
            if (time.toLocalDate() == LocalDate.now()) {
                stringResource(Res.string.checked_today, clock.format(time))
            } else {
                stringResource(Res.string.checked_on, dayLabel(at))
            }
        }
    }
}

@Composable
private fun News(lines: List<String>) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    lines.forEach {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.padding(top = 7.dp).size(6.dp).background(Desk.colors.primary, CircleShape))
            Text(it, style = deskText(14), color = Desk.colors.text)
        }
    }
}

@Composable
private fun SettingRow(icon: ImageVector, title: String, sub: String, modifier: Modifier = Modifier, end: @Composable () -> Unit) = Row(
    modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    IconSquare(icon)
    Column(Modifier.weight(1f)) {
        Line(title, deskText(14, FontWeight.SemiBold))
        Line(sub, deskText(12), color = Desk.colors.textSub)
    }
    end()
}

@Composable
private fun Switch(on: Boolean) = Box(
    Modifier.width(40.dp).clip(CircleShape).background(if (on) Desk.colors.primary else Desk.colors.tile).padding(3.dp),
    contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart,
) { Box(Modifier.size(18.dp).background(if (on) Color.White else Desk.colors.textSub, CircleShape)) }
