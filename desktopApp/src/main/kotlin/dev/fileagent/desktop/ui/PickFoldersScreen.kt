package dev.fileagent.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.fileagent.desktop.data.PlaceKind
import dev.fileagent.desktop.places.FolderAccess
import dev.fileagent.desktop.places.PlaceOption
import dev.fileagent.desktop.places.PlacesIntent
import dev.fileagent.desktop.places.PlacesProblem
import dev.fileagent.desktop.places.PlacesState
import dev.fileagent.desktop.res.Res
import dev.fileagent.desktop.res.allow
import dev.fileagent.desktop.res.allowed
import dev.fileagent.desktop.res.already_there
import dev.fileagent.desktop.res.another_folder
import dev.fileagent.desktop.res.asking
import dev.fileagent.desktop.res.cannot_look
import dev.fileagent.desktop.res.done
import dev.fileagent.desktop.res.loose_files
import dev.fileagent.desktop.res.mac_asks_once
import dev.fileagent.desktop.res.not_allowed
import dev.fileagent.desktop.res.not_looked
import dev.fileagent.desktop.res.onedrive_note
import dev.fileagent.desktop.res.only_sees
import dev.fileagent.desktop.res.photos_left_alone
import dev.fileagent.desktop.res.start_tidying
import dev.fileagent.desktop.res.system_folder
import dev.fileagent.desktop.res.tick_as_many
import dev.fileagent.desktop.res.which_folders
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** The first run, and Settings: which folders File Agent may see. */
@Composable
fun PickFoldersScreen(state: PlacesState, onIntent: (PlacesIntent) -> Unit) {
    val c = Desk.colors
    Box(Modifier.fillMaxSize().background(c.page), contentAlignment = Alignment.Center) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(vertical = 40.dp),
            verticalArrangement = Arrangement.spacedBy(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Logo, null, Modifier.size(56.dp), tint = c.primary)
                val title = deskText(30, FontWeight.ExtraBold, 38).copy(letterSpacing = (-0.6).sp)
                Text(stringResource(Res.string.which_folders), Modifier.padding(top = 12.dp), style = title, color = c.text)
                Text(stringResource(Res.string.only_sees), style = deskText(15), color = c.textSub)
            }
            Options(state, onIntent)
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                PillButton(
                    stringResource(if (state.hasSaved) Res.string.done else Res.string.start_tidying),
                    { onIntent(PlacesIntent.Start) },
                    c.primary,
                    c.onPrimary,
                    Modifier.width(280.dp),
                    height = 48.dp,
                    style = deskText(16, FontWeight.SemiBold),
                    enabled = state.canStart,
                )
                val note = when (state.problem) {
                    PlacesProblem.SystemFolder -> Res.string.system_folder
                    PlacesProblem.AlreadyThere -> Res.string.already_there
                    null -> if (state.asksPerFolder) Res.string.mac_asks_once else Res.string.tick_as_many
                }
                Text(stringResource(note), style = deskText(13), color = if (state.problem == null) c.textSub else c.onChip)
            }
        }
    }
}

@Composable
private fun Options(state: PlacesState, onIntent: (PlacesIntent) -> Unit) {
    val c = Desk.colors
    val shape = RoundedCornerShape(20.dp)
    Column(Modifier.width(560.dp).border(1.dp, c.stroke, shape).clip(shape).background(c.card)) {
        state.options.forEach { option ->
            OptionRow(option, state.asksPerFolder) { onIntent(PlacesIntent.Toggle(option.place.path)) }
            Hairline()
        }
        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            WordButton(stringResource(Res.string.another_folder), { onIntent(PlacesIntent.AddFolder) }, c.onChip, Icons.Plus)
        }
    }
}

@Composable
private fun OptionRow(option: PlaceOption, asksPerFolder: Boolean, onToggle: () -> Unit) {
    val c = Desk.colors
    Row(
        Modifier.fillMaxWidth().toggleable(option.picked, role = Role.Checkbox) {
            onToggle()
        }.padding(horizontal = 16.dp, vertical = 11.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(38.dp).background(c.tile, RoundedCornerShape(11.dp)), contentAlignment = Alignment.Center) {
            Icon(option.place.kind.icon(), null, Modifier.size(20.dp), tint = c.textSub)
        }
        Column(Modifier.weight(1f)) {
            Line(option.place.name, deskText(15, FontWeight.SemiBold))
            Line(optionNote(option, asksPerFolder), deskText(13), color = c.textSub)
        }
        when {
            !asksPerFolder -> Tick(option.picked, 24.dp)
            option.picked && option.access == FolderAccess.Allowed -> Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Line(stringResource(Res.string.allowed), deskText(13, FontWeight.SemiBold), color = c.onGreen)
                Tick(true, 22.dp)
            }
            else -> {
                val label = stringResource(if (option.access == FolderAccess.Checking) Res.string.asking else Res.string.allow)
                PillButton(label, onToggle, c.tile, c.text, height = 34.dp, enabled = option.access != FolderAccess.Checking)
            }
        }
    }
}

@Composable
private fun optionNote(option: PlaceOption, asksPerFolder: Boolean): String = when {
    option.access == FolderAccess.Denied -> stringResource(if (asksPerFolder) Res.string.not_allowed else Res.string.cannot_look)
    option.inOneDrive -> stringResource(Res.string.onedrive_note)
    option.place.kind == PlaceKind.Pictures && asksPerFolder -> stringResource(Res.string.photos_left_alone)
    option.looseFiles != null -> pluralStringResource(Res.plurals.loose_files, option.looseFiles, option.looseFiles)
    asksPerFolder && option.access == FolderAccess.NotAsked -> stringResource(Res.string.not_looked)
    else -> ""
}
