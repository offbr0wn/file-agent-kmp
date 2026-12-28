package dev.fileagent.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.fileagent.desktop.res.Res
import dev.fileagent.desktop.res.close
import dev.fileagent.desktop.res.mb_of_mb
import dev.fileagent.desktop.res.moving_n_of_n
import dev.fileagent.desktop.res.percent
import dev.fileagent.desktop.res.stop
import dev.fileagent.desktop.res.try_again
import dev.fileagent.desktop.res.update_broke_off
import dev.fileagent.desktop.res.update_done
import dev.fileagent.desktop.res.update_downloading
import dev.fileagent.desktop.res.update_failed
import dev.fileagent.desktop.res.update_get
import dev.fileagent.desktop.res.update_later
import dev.fileagent.desktop.res.update_new
import dev.fileagent.desktop.res.update_new_plain
import dev.fileagent.desktop.res.update_no_room
import dev.fileagent.desktop.res.update_not_allowed
import dev.fileagent.desktop.res.update_not_in_applications
import dev.fileagent.desktop.res.update_not_swapped
import dev.fileagent.desktop.res.update_ready
import dev.fileagent.desktop.res.update_ready_sub
import dev.fileagent.desktop.res.update_restart
import dev.fileagent.desktop.res.update_restarting
import dev.fileagent.desktop.res.update_see_news
import dev.fileagent.desktop.res.update_waiting
import dev.fileagent.desktop.res.update_when_i_quit
import dev.fileagent.desktop.sort.MoveProgress
import dev.fileagent.desktop.update.UpdateCard
import dev.fileagent.desktop.update.UpdateIntent
import dev.fileagent.desktop.update.UpdateProblem
import dev.fileagent.desktop.update.UpdateState
import dev.fileagent.desktop.update.UpdateStep
import org.jetbrains.compose.resources.stringResource

/** The card above Settings in the side list, from "New version" to "Updated". [changing]: files are being moved. */
@Composable
fun UpdateNotice(state: UpdateState, changing: Boolean, moving: MoveProgress?, onIntent: (UpdateIntent) -> Unit, onNews: () -> Unit) {
    val card = state.card ?: return
    val hide = { onIntent(UpdateIntent.HideCard) }
    Column(
        Modifier.padding(bottom = 8.dp).fillMaxWidth().background(Desk.colors.notice, RoundedCornerShape(14.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        when (card) {
            UpdateCard.New -> {
                Heading(stringResource(Res.string.update_new)) { Cross(stringResource(Res.string.update_later), hide) }
                Words(state.found?.news?.firstOrNull() ?: stringResource(Res.string.update_new_plain, state.found?.name.orEmpty()))
                Big(stringResource(Res.string.update_get)) { onIntent(UpdateIntent.Download) }
            }
            UpdateCard.Downloading -> (state.step as? UpdateStep.Downloading)?.let { Downloading(it, onIntent) }
            UpdateCard.Ready -> Ready(state.restarting, changing, moving, onIntent)
            UpdateCard.Failed -> {
                Heading(stringResource(Res.string.update_failed)) { Cross(stringResource(Res.string.close), hide) }
                (state.step as? UpdateStep.Failed)?.let { Words(updateProblem(it.problem)) }
                Big(stringResource(Res.string.try_again)) { onIntent(UpdateIntent.Download) }
            }
            UpdateCard.Done -> {
                Heading(stringResource(Res.string.update_done, state.version)) { Cross(stringResource(Res.string.close), hide) }
                state.news.firstOrNull()?.let {
                    Words(it)
                    Word(stringResource(Res.string.update_see_news), onNews)
                }
            }
        }
    }
}

@Composable
private fun Downloading(step: UpdateStep.Downloading, onIntent: (UpdateIntent) -> Unit) {
    Heading(stringResource(Res.string.update_downloading)) {
        Line(stringResource(Res.string.percent, step.percent), deskText(12, FontWeight.SemiBold), color = Desk.colors.onChip)
    }
    Bar(step.part, Desk.colors.card)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Line(stringResource(Res.string.mb_of_mb, mb(step.done), mb(step.total)), deskText(12), Modifier.weight(1f))
        Word(stringResource(Res.string.stop)) { onIntent(UpdateIntent.Stop) }
    }
}

@Composable
private fun Ready(restarting: Boolean, changing: Boolean, moving: MoveProgress?, onIntent: (UpdateIntent) -> Unit) {
    Heading(stringResource(Res.string.update_ready))
    if (!restarting) {
        Words(stringResource(Res.string.update_ready_sub))
        Big(stringResource(Res.string.update_restart)) { onIntent(UpdateIntent.Restart) }
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Word(stringResource(Res.string.update_when_i_quit)) { onIntent(UpdateIntent.HideCard) }
        }
        return
    }
    if (changing) Words(stringResource(Res.string.update_waiting))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Spinner()
        val label = moving?.let { stringResource(Res.string.moving_n_of_n, it.done, it.total) }
        Line(label ?: stringResource(Res.string.update_restarting), deskText(12, FontWeight.SemiBold))
    }
}

@Composable
fun updateProblem(problem: UpdateProblem): String = stringResource(
    when (problem) {
        UpdateProblem.BrokeOff -> Res.string.update_broke_off
        UpdateProblem.NoRoom -> Res.string.update_no_room
        UpdateProblem.NotInApplications -> Res.string.update_not_in_applications
        UpdateProblem.NotAllowed -> Res.string.update_not_allowed
        UpdateProblem.NotSwapped -> Res.string.update_not_swapped
    },
)

/** Whole megabytes, in the millions of bytes that Finder counts in. */
fun mb(bytes: Long): Int = ((bytes + 500_000) / 1_000_000).toInt()

@Composable
private fun Heading(text: String, end: @Composable () -> Unit = {}) = Row(verticalAlignment = Alignment.CenterVertically) {
    Line(text, deskText(13, FontWeight.Bold), Modifier.weight(1f), Desk.colors.onChip)
    end()
}

@Composable
private fun Words(text: String) = Text(text, style = deskText(12), color = Desk.colors.text)

@Composable
private fun Big(label: String, onClick: () -> Unit) = PillButton(
    label,
    onClick,
    Desk.colors.primary,
    Desk.colors.onPrimary,
    Modifier.fillMaxWidth(),
    height = 34.dp,
    style = deskText(13, FontWeight.SemiBold),
)

/** A word to press, in line with the text above it. */
@Composable
private fun Word(label: String, onClick: () -> Unit) = Line(
    label,
    deskText(13, FontWeight.Bold),
    Modifier.clip(RoundedCornerShape(6.dp)).clickable(role = Role.Button, onClick = onClick).padding(vertical = 4.dp),
    Desk.colors.onChip,
)

@Composable
private fun Cross(label: String, onClick: () -> Unit) = Box(
    Modifier.offset(x = 6.dp, y = (-2).dp).size(24.dp).clip(RoundedCornerShape(6.dp)).clickable(role = Role.Button, onClick = onClick),
    contentAlignment = Alignment.Center,
) { Icon(Icons.Close, label, Modifier.size(13.dp), tint = Desk.colors.onChip) }
