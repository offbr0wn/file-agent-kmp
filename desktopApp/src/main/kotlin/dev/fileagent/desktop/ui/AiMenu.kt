package dev.fileagent.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.fileagent.app.Provider
import dev.fileagent.desktop.ai.AiIntent
import dev.fileagent.desktop.ai.AiState
import dev.fileagent.desktop.res.Res
import dev.fileagent.desktop.res.ai_file_agent_sub
import dev.fileagent.desktop.res.free_left
import dev.fileagent.desktop.res.keys_plan
import dev.fileagent.desktop.res.messages_left
import dev.fileagent.desktop.res.own_key
import dev.fileagent.desktop.res.own_key_sub
import dev.fileagent.desktop.res.who_answers_here
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import java.text.NumberFormat

/** "Who answers in this chat", above the message box. */
@Composable
fun AiMenu(state: AiState, left: Int, free: Boolean, onIntent: (AiIntent) -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val c = Desk.colors
    val shape = RoundedCornerShape(18.dp)
    val hosted = state.provider == Provider.Hosted
    fun pick(intent: AiIntent) {
        onIntent(intent)
        onClose()
    }
    Column(modifier.fillMaxWidth().shadow(20.dp, shape).border(1.dp, c.stroke, shape).clip(shape).background(c.card)) {
        GroupLabel(stringResource(Res.string.who_answers_here), Modifier.padding(16.dp, 14.dp, 16.dp, 6.dp))
        val count = if (free) {
            pluralStringResource(Res.plurals.free_left, left, left)
        } else {
            pluralStringResource(Res.plurals.messages_left, left, NumberFormat.getInstance().format(left))
        }
        AiRow(Icons.Logo, Provider.Hosted.label, stringResource(Res.string.ai_file_agent_sub), count, hosted) {
            pick(AiIntent.UseFileAgent)
        }
        Hairline()
        AiRow(
            Icons.Key,
            stringResource(Res.string.own_key),
            stringResource(Res.string.own_key_sub),
            state.provider.label.takeIf { state.provider.ownKey },
            state.provider.ownKey,
        ) { pick(AiIntent.UseOwnKey) }
        Hairline()
        if (state.localFits) {
            ThisComputerRow(state) { pick(AiIntent.UseComputer) }
            Hairline()
        }
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button) {
                pick(AiIntent.OpenSettings)
            }.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Line(stringResource(Res.string.keys_plan), deskText(13, FontWeight.SemiBold), Modifier.weight(1f), c.onChip)
            Icon(Icons.Forward, null, Modifier.size(14.dp), tint = c.onChip)
        }
    }
}

/** An AI that can answer, ticked when it does. [extra] is a third, bolder line. */
@Composable
fun AiRow(icon: ImageVector, name: String, sub: String, extra: String?, on: Boolean, onClick: () -> Unit) {
    val c = Desk.colors
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.RadioButton, onClick = onClick).semantics { selected = on }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconSquare(icon, on, tint = if (icon == Icons.Logo) c.primary else c.textSub)
        Column(Modifier.weight(1f)) {
            Line(name, deskText(14, FontWeight.SemiBold))
            Line(sub, deskText(12), color = c.textSub)
            if (extra != null) Line(extra, deskText(12, FontWeight.SemiBold), color = if (on) c.onChip else c.textSub)
        }
        Tick(on, 20.dp)
    }
}
