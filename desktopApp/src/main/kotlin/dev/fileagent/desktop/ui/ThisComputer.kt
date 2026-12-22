package dev.fileagent.desktop.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.fileagent.app.Provider
import dev.fileagent.desktop.ai.AiIntent
import dev.fileagent.desktop.ai.AiState
import dev.fileagent.desktop.ai.LocalModelState
import dev.fileagent.desktop.ai.LocalProblem
import dev.fileagent.desktop.res.Res
import dev.fileagent.desktop.res.answers_until_ready
import dev.fileagent.desktop.res.computer_needs
import dev.fileagent.desktop.res.computer_no_room
import dev.fileagent.desktop.res.computer_stopped
import dev.fileagent.desktop.res.downloading_part
import dev.fileagent.desktop.res.free_and_private
import dev.fileagent.desktop.res.free_and_private_size
import dev.fileagent.desktop.res.gb_download
import dev.fileagent.desktop.res.gb_of_gb
import dev.fileagent.desktop.res.on_this_computer
import dev.fileagent.desktop.res.stop
import dev.fileagent.desktop.res.this_computer
import dev.fileagent.desktop.res.try_again
import dev.fileagent.desktop.res.use_this_computer
import dev.fileagent.desktop.res.works_offline
import org.jetbrains.compose.resources.stringResource

/** The AI's name. The one that runs here is called after the computer. */
@Composable
fun aiName(provider: Provider): String = if (provider == Provider.Local) stringResource(Res.string.this_computer) else provider.label

/** The free AI on this computer, as one of those that can answer. */
@Composable
fun ThisComputerRow(state: AiState, onClick: () -> Unit) {
    val local = state.local
    val extra = when {
        local.ready -> null
        local.downloading -> stringResource(Res.string.downloading_part, local.percent)
        else -> stringResource(Res.string.gb_download, gb(local.total))
    }
    AiRow(
        Icons.Desktop,
        stringResource(Res.string.on_this_computer),
        stringResource(Res.string.works_offline),
        extra,
        state.provider == Provider.Local,
        onClick,
    )
}

/** The same in Settings, where its download can be followed and stopped. */
@Composable
fun ThisComputerSetting(state: AiState, onIntent: (AiIntent) -> Unit) {
    val local = state.local
    if (!local.downloading && local.problem == null) return ThisComputerRow(state) { onIntent(AiIntent.UseComputer) }
    AiRow(Icons.Desktop, stringResource(Res.string.on_this_computer), stringResource(Res.string.works_offline), null, false) {
        onIntent(AiIntent.UseComputer)
    }
    Column(Modifier.padding(64.dp, 0.dp, 16.dp, 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (local.downloading) Progress(local)
        val c = Desk.colors
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            val problem = local.problem
            if (problem == null) {
                Small(stringResource(Res.string.answers_until_ready, aiName(state.provider)), Modifier.weight(1f))
                PillButton(stringResource(Res.string.stop), { onIntent(AiIntent.StopDownload) }, c.tile, c.text, height = 34.dp)
            } else {
                Small(problemText(problem, local), Modifier.weight(1f), c.onChip)
                PillButton(stringResource(Res.string.try_again), { onIntent(AiIntent.UseComputer) }, c.tile, c.text, height = 34.dp)
            }
        }
    }
}

@Composable
private fun Progress(local: LocalModelState) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Line(stringResource(Res.string.downloading_part, local.percent), deskText(13, FontWeight.SemiBold), Modifier.weight(1f))
        Line(stringResource(Res.string.gb_of_gb, gb(local.done), gb(local.total)), deskText(13), color = Desk.colors.textSub)
    }
    Bar(local.part)
}

@Composable
private fun problemText(problem: LocalProblem, local: LocalModelState): String = when (problem) {
    LocalProblem.NoRoom -> stringResource(Res.string.computer_no_room, gb(local.total - local.done + LocalModelState.SPARE))
    LocalProblem.Stopped -> stringResource(Res.string.computer_stopped)
}

/** What it needs, said only while it is this AI that is meant: the others do send what you ask. */
@Composable
fun ThisComputerNote(state: AiState) {
    if (state.provider == Provider.Local || state.local.downloading) {
        Small(stringResource(Res.string.computer_needs), Modifier.padding(horizontal = 4.dp))
    }
}

/** The way out of having no messages left that costs nothing. */
@Composable
fun UseThisComputer(local: LocalModelState, onClick: () -> Unit) = WayRow(
    Icons.Desktop,
    stringResource(Res.string.use_this_computer),
    if (local.ready) stringResource(Res.string.free_and_private) else stringResource(Res.string.free_and_private_size, gb(local.total)),
    onClick,
)

/** "2.6", in the billions of bytes that download pages count in. */
private fun gb(bytes: Long): String = "%.1f".format(bytes / 1e9)
