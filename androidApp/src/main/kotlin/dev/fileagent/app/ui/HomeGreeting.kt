package dev.fileagent.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.fileagent.app.R

/** Which hello to show for an hour of the day (0-23). */
internal enum class DayPart { Morning, Afternoon, Evening }

internal fun dayPart(hour: Int): DayPart = when (hour) {
    in 5..11 -> DayPart.Morning
    in 12..17 -> DayPart.Afternoon
    else -> DayPart.Evening
}

/**
 * The top of the new chat screen: a small hello for the time of day, then "Let's tidy" and the
 * chat's folder in orange on one line. The folder name is the button that changes the folder.
 * A long folder name moves to its own line. With several folders ticked it says how many
 * ("Let's tidy 2 folders") and lists their names in small chips underneath.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HomeGreeting(places: List<String>, hour: Int, onFolders: () -> Unit, modifier: Modifier = Modifier) {
    val c = LocalSui.current
    val hello = when (dayPart(hour)) {
        DayPart.Morning -> stringResource(R.string.chat_good_morning)
        DayPart.Afternoon -> stringResource(R.string.chat_good_afternoon)
        DayPart.Evening -> stringResource(R.string.chat_good_evening)
    }
    val folder = when (places.size) {
        0 -> stringResource(R.string.chat_pick_a_folder)
        1 -> places.first()
        else -> pluralStringResource(R.plurals.chat_n_folders, places.size, places.size)
    }
    val change = stringResource(R.string.chat_change_folder, places.joinToString().ifEmpty { folder })
    val big = TextStyle(
        fontFamily = SuiType.family,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = (-0.6).sp,
    )
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }

    Column(modifier.padding(horizontal = 4.dp)) {
        Text(hello, style = SuiType.sub.copy(fontWeight = FontWeight.SemiBold), color = c.textSoft)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // Same bottom room as the folder name, so both sit on one line and the button is 44dp tall.
            Text(stringResource(R.string.chat_lets_tidy), style = big, color = c.text, modifier = Modifier.padding(bottom = 10.dp))
            Row(
                Modifier.clickable(role = Role.Button, onClick = onFolders)
                    .semantics(mergeDescendants = true) { contentDescription = change },
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    folder,
                    style = big,
                    color = c.primary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    onTextLayout = { layout = it },
                    // A thick orange line under each line of the folder name, so it reads as tappable.
                    modifier = Modifier.weight(1f, fill = false).drawBehind {
                        val l = layout ?: return@drawBehind
                        val thick = 2.5.dp.toPx()
                        for (i in 0 until l.lineCount) {
                            val left = l.getLineLeft(i)
                            val right = l.getLineRight(i)
                            val y = l.getLineBottom(i) + 1.dp.toPx()
                            drawRoundRect(c.primary, Offset(left, y), Size(right - left, thick), CornerRadius(thick / 2))
                        }
                    }.padding(bottom = 10.dp),
                )
                Icon(Icons.Outlined.KeyboardArrowDown, null, tint = c.primary, modifier = Modifier.padding(bottom = 14.dp).size(26.dp))
            }
        }
        if (places.size > 1) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                places.forEach { name ->
                    Text(
                        name,
                        style = SuiType.sub.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                        color = c.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clip(SuiShape.pill).background(c.card).border(1.dp, c.stroke, SuiShape.pill)
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
        }
    }
}
