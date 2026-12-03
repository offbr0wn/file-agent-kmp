package dev.fileagent.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.fileagent.app.Provider
import dev.fileagent.app.R

/**
 * A dropdown of the bring-your-own-key AI providers. The list is as wide as the box and is split
 * into "Your keys" (a key is saved) and "Add a key" (shows where to get one).
 */
@Composable
internal fun ProviderPicker(selected: Provider, hasKey: (Provider) -> Boolean, startOpen: Boolean = false, onPick: (Provider) -> Unit) {
    val c = LocalSui.current
    var open by remember { mutableStateOf(startOpen) }
    var boxWidth by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    Box {
        Row(
            Modifier.fillMaxWidth().heightIn(min = SuiSpace.row).onSizeChanged { boxWidth = it.width }
                .clip(SuiShape.control)
                .border(if (open) 1.5.dp else 1.dp, if (open) c.primary else c.stroke, SuiShape.control)
                .clickable(role = Role.DropdownList) { open = true }
                .padding(horizontal = SuiSpace.inner, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(SuiSpace.inner),
        ) {
            LetterBadge(selected, on = true, size = 32)
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.ai_provider), style = SuiType.bodySm, color = c.textSoft)
                Text(selected.label, style = SuiType.label, color = c.text)
            }
            Icon(
                if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                stringResource(R.string.ai_choose_provider),
                tint = c.textSub,
            )
        }
        DropdownMenu(
            open,
            { open = false },
            modifier = Modifier.width(with(density) { boxWidth.toDp() }).padding(horizontal = 8.dp),
            offset = DpOffset(0.dp, 8.dp),
            shape = RoundedCornerShape(16.dp),
            containerColor = c.card,
            shadowElevation = 8.dp,
        ) {
            val (saved, others) = Provider.ownKeyProviders.partition(hasKey)
            listOf(R.string.ai_your_keys to saved, R.string.ai_add_a_key to others).forEach { (title, group) ->
                if (group.isEmpty()) return@forEach
                Text(
                    stringResource(title).uppercase(),
                    style = SuiType.bodySm.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.6.sp),
                    color = c.textSoft,
                    modifier = Modifier.padding(start = 8.dp, top = 8.dp, bottom = 4.dp),
                )
                group.forEach { p ->
                    val on = p == selected
                    val note = when {
                        hasKey(p) -> stringResource(R.string.ai_key_saved)
                        p == Provider.Custom -> stringResource(R.string.ai_any_openai_compatible_server)
                        else -> p.keySite.substringBefore('/')
                    }
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp))
                            .background(if (on) c.brandLighter else Color.Transparent)
                            .semantics { this.selected = on }
                            .clickable(role = Role.RadioButton) {
                                open = false
                                if (!on) onPick(p)
                            }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(SuiSpace.inner),
                    ) {
                        LetterBadge(p, on = false, size = 28)
                        Column(Modifier.weight(1f)) {
                            Text(p.label, style = SuiType.labelSm, color = c.text)
                            Text(note, style = SuiType.bodySm.copy(fontSize = 13.sp, lineHeight = 18.sp), color = c.textSoft)
                        }
                        if (on) Icon(Icons.Rounded.Check, null, tint = c.primary, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    }
}

/** The provider's first letter in a small rounded square, so the list is quick to scan. */
@Composable
private fun LetterBadge(p: Provider, on: Boolean, size: Int) {
    val c = LocalSui.current
    Box(
        Modifier.size(size.dp).clip(RoundedCornerShape((size / 4).dp)).background(if (on) c.brandLighter else c.tile),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            p.label.take(1),
            style = SuiType.labelSm.copy(fontWeight = FontWeight.SemiBold, fontSize = (size / 2).sp),
            color = if (on) c.brandDark else c.textSub,
        )
    }
}
