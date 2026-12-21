package dev.fileagent.app.ui

import androidx.compose.ui.draw.shadow
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.fileagent.app.R
import dev.fileagent.app.AppFont
import dev.fileagent.app.ThemeMode

enum class SuiButtonKind { Primary, Secondary, Ghost }

/** sui-btn: one Primary per view, the rest Secondary or Ghost. Labels are verbs. */
@Composable
fun SuiButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: SuiButtonKind = SuiButtonKind.Secondary,
    enabled: Boolean = true,
) {
    val c = LocalSui.current
    val (bg, fg) = when (kind) {
        SuiButtonKind.Primary -> c.primary to c.onStrong
        SuiButtonKind.Secondary -> c.card to c.text
        SuiButtonKind.Ghost -> Color.Transparent to c.textSub
    }
    var m = modifier
    if (kind == SuiButtonKind.Primary && enabled) m = m.shadow(2.dp, SuiShape.control)
    m = m.clip(SuiShape.control).background(if (enabled) bg else c.tile)
    if (kind == SuiButtonKind.Secondary) m = m.border(1.dp, c.stroke, SuiShape.control)
    Box(
        m.clickable(enabled = enabled, onClick = onClick).padding(horizontal = 14.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = SuiType.label, color = if (enabled) fg else c.textSoft)
    }
}

enum class BadgeTone { Soft, Success, Error, Info, Highlight }

/** sui-badge: tiny uppercase word. Status is always a word, never colour alone. */
@Composable
fun SuiBadge(text: String, tone: BadgeTone = BadgeTone.Soft) {
    val c = LocalSui.current
    val (bg, fg) = when (tone) {
        BadgeTone.Soft -> c.tile to c.textSub
        BadgeTone.Success -> c.successLighter to c.successDark
        BadgeTone.Error -> c.errorLighter to c.errorDark
        BadgeTone.Info -> c.infoLighter to c.infoDark
        BadgeTone.Highlight -> c.brandLighter to c.brandDark
    }
    Box(Modifier.clip(SuiShape.badge).background(bg).padding(horizontal = 6.dp, vertical = 2.dp)) {
        Text(text.uppercase(), style = SuiType.sub, color = fg)
    }
}

/**
 * Rounded pill button used across the redesign. Primary = light on dark (the one main action),
 * Danger = soft red for destructive actions, otherwise outlined.
 */
@Composable
fun PillButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    primary: Boolean = false,
    danger: Boolean = false,
    small: Boolean = false,
    enabled: Boolean = true,
    /**
     * This button's action is running: it keeps its colours, shows a spinner and can't be tapped
     * again. Pass the "doing" label (Backing up…) as [label] meanwhile.
     */
    loading: Boolean = false,
) {
    val c = LocalSui.current
    val tappable = enabled && !loading
    val bg = when {
        !enabled && !loading -> c.tile
        primary -> c.primary
        danger -> c.errorLighter
        else -> Color.Transparent
    }
    val fg = when {
        !enabled && !loading -> c.textSoft
        primary -> c.onStrong
        danger -> c.errorDark
        else -> c.text
    }
    // Colours fade rather than snap when a button turns on, off or starts working.
    val bgShown by animateColorAsState(bg, tween(SuiMotion.FADE), label = "pillBg")
    val fgShown by animateColorAsState(fg, tween(SuiMotion.FADE), label = "pillFg")
    val interaction = remember { MutableInteractionSource() }
    var m = modifier.pressScale(interaction).heightIn(min = if (small) SuiSpace.tapSm else SuiSpace.tap).clip(SuiShape.pill)
        .background(bgShown)
    if (!primary && !danger && (enabled || loading)) m = m.border(1.dp, c.stroke, SuiShape.pill)
    Row(
        m.clickable(interaction, LocalIndication.current, enabled = tappable, onClick = onClick)
            .padding(horizontal = if (small) 16.dp else 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (loading) {
            Spinner(fgShown, 16.dp)
            Spacer(Modifier.width(8.dp))
        } else if (icon != null) {
            Icon(icon, contentDescription = null, tint = fgShown, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        // One line, always: a label that does not fit shrinks a little rather than wrapping.
        FitText(
            label,
            color = fgShown,
            style = if (small) {
                SuiType.labelSm
            } else {
                SuiType.label.copy(
                    fontWeight = if (primary) FontWeight.SemiBold else FontWeight.Medium,
                )
            },
        )
    }
}

/** 40dp soft tile holding a Material icon, for list rows. */
@Composable
fun IconTile(icon: ImageVector, tint: Color? = null, bg: Color? = null, size: Dp = 40.dp) {
    val c = LocalSui.current
    Box(
        Modifier.size(size).clip(SuiShape.row).background(bg ?: c.tile),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = null, tint = tint ?: c.textSub, modifier = Modifier.size(size * 0.5f)) }
}

/** Round tick used in lists: filled when on, outlined when off. */
@Composable
fun RoundTick(on: Boolean, some: Boolean = false) {
    val c = LocalSui.current
    // Screen readers say "ticked" or "not ticked" with the row it sits in.
    val state = stringResource(
        when {
            on -> R.string.a11y_ticked
            some -> R.string.a11y_some_ticked
            else -> R.string.a11y_not_ticked
        },
    )
    Box(
        Modifier.semantics { stateDescription = state }.tickPop(on).size(28.dp).clip(CircleShape)
            .background(if (on) c.primary else Color.Transparent)
            // Unticked ring uses textSoft, not stroke: stroke is under 1.5:1 on cards (WCAG 1.4.11 wants 3:1).
            .border(1.5.dp, if (on || some) c.primary else c.textSoft, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (on) {
            Icon(Icons.Rounded.Check, contentDescription = null, tint = c.onStrong, modifier = Modifier.size(16.dp))
        } else if (some) {
            Box(Modifier.size(width = 12.dp, height = 2.dp).background(c.primary))
        }
    }
}

/** Round choice used when only one item can be picked: a ring, with a dot when picked. */
@Composable
fun RoundRadio(on: Boolean) {
    val c = LocalSui.current
    val state = stringResource(if (on) R.string.a11y_chosen else R.string.a11y_not_chosen)
    Box(
        Modifier.semantics { stateDescription = state }.size(28.dp).clip(CircleShape).border(1.5.dp, if (on) c.primary else c.textSoft, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (on) Box(Modifier.tickPop(true).size(14.dp).clip(CircleShape).background(c.primary))
    }
}

/** A grouped list card: rows separated by hairlines inset past the icon. */
@Composable
fun ListCard(content: @Composable ColumnScope.() -> Unit) {
    val c = LocalSui.current
    Column(Modifier.fillMaxWidth().cardSurface(c), content = content)
}

@Composable
fun ListDivider(inset: Dp = SuiSpace.pad + 40.dp + SuiSpace.inner) {
    val c = LocalSui.current
    Box(Modifier.fillMaxWidth().padding(start = inset).height(1.dp).background(c.stroke))
}

/** One list row: leading tile, title, optional meta, trailing content. 56dp minimum. */
@Composable
fun ListRow(
    title: String,
    meta: String? = null,
    leading: @Composable () -> Unit,
    onClick: (() -> Unit)? = null,
    trailing: @Composable () -> Unit = {},
) {
    val c = LocalSui.current
    var m = Modifier.fillMaxWidth().heightIn(min = SuiSpace.row)
    if (onClick != null) m = m.clickable(onClick = onClick)
    Row(
        m.padding(horizontal = SuiSpace.pad, vertical = SuiSpace.inner),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading()
        Spacer(Modifier.width(SuiSpace.inner))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(SuiSpace.lineGap)) {
            // Two lines before cutting, so small phones and big text keep the whole line.
            Text(title, style = SuiType.label, color = c.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (meta != null) Text(meta, style = SuiType.bodySm, color = c.textSoft, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(SuiSpace.inner))
        trailing()
    }
}

/** Small grey section heading above a card. */
@Composable
fun SectionLabel(text: String) {
    val c = LocalSui.current
    Text(
        text.uppercase(),
        style = TextStyle(fontFamily = SuiType.family, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp),
        color = c.textSoft,
        modifier = Modifier.padding(start = 4.dp, bottom = SuiSpace.inner),
    )
}

// ---- the bold look: big headline, orange panel, dark button ---------------------------------

/** Dark ink used on the orange panels. */
val Ink = Color(0xFF161616)

/** A big two-line headline; the second line is orange. */
@Composable
fun BoldHeadline(first: String, accent: String, size: Int = 40, modifier: Modifier = Modifier) {
    val c = LocalSui.current
    Text(
        androidx.compose.ui.text.buildAnnotatedString {
            append(first)
            if (accent.isNotEmpty()) {
                append("\n")
                pushStyle(androidx.compose.ui.text.SpanStyle(color = c.primary))
                append(accent)
                pop()
            }
        },
        style = TextStyle(
            fontFamily = SuiType.family,
            fontSize = size.sp,
            lineHeight = (size + 4).sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = (-size / 30f).sp,
        ),
        color = c.text,
        modifier = modifier,
    )
}

/** The orange panel that holds a screen's one important action. Text on it is [Ink]. */
@Composable
fun OrangePanel(
    modifier: Modifier = Modifier,
    shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(28.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = LocalSui.current
    Column(
        modifier.fillMaxWidth().clip(shape).background(c.primary).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        content = content,
    )
}

/** The dark pill button that sits on an orange panel. */
@Composable
fun InkButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    arrow: Boolean = true,
    icon: ImageVector? = null,
) {
    Row(
        modifier.fillMaxWidth().height(56.dp).clip(SuiShape.pill).background(if (enabled) Ink else Ink.copy(alpha = 0.35f))
            .clickable(enabled = enabled, onClickLabel = text, onClick = onClick).padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
        }
        FitText(text, style = SuiType.label.copy(fontSize = 17.sp, fontWeight = FontWeight.SemiBold), color = Color.White)
        if (arrow && icon == null) {
            Spacer(Modifier.width(10.dp))
            Icon(Icons.Rounded.ArrowForward, null, tint = Color.White, modifier = Modifier.size(20.dp))
        }
    }
}

/** Quiet text button on an orange panel. */
@Composable
fun InkTextButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier.height(SuiSpace.tap).clip(SuiShape.pill).clickable(onClick = onClick).padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = SuiType.labelSm.copy(fontWeight = FontWeight.SemiBold), color = Ink)
    }
}

/**
 * One line of text that shrinks (down to 11sp) instead of cutting off when it does not fit,
 * e.g. a button label on a small phone with big system text. At normal sizes it is plain text.
 */
@Composable
fun FitText(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    maxLines: Int = 1,
    minFontSize: androidx.compose.ui.unit.TextUnit = 11.sp,
) {
    BasicText(
        text,
        modifier = modifier,
        style = style.copy(color = color),
        maxLines = maxLines,
        softWrap = maxLines > 1,
        overflow = TextOverflow.Ellipsis,
        autoSize = TextAutoSize.StepBased(minFontSize = minFontSize, maxFontSize = style.fontSize, stepSize = 0.5.sp),
    )
}
