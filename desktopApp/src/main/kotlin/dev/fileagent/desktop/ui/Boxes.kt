package dev.fileagent.desktop.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The small turning ring of something that is still going on. */
@Composable
fun Spinner(size: Dp = 14.dp) {
    val c = Desk.colors
    val turn by rememberInfiniteTransition().animateFloat(0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing)))
    Canvas(Modifier.size(size)) {
        val line = 2.dp.toPx()
        val ring = Size(this.size.width - line, this.size.height - line)
        val at = Offset(line / 2, line / 2)
        drawArc(c.stroke, 0f, 360f, false, at, ring, style = Stroke(line))
        drawArc(c.primary, turn - 90f, 90f, false, at, ring, style = Stroke(line, cap = StrokeCap.Round))
    }
}

/** A white card with a thin edge. */
@Composable
fun CardBox(modifier: Modifier = Modifier, radius: Dp = 20.dp, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(radius)
    Column(modifier.fillMaxWidth().border(1.dp, Desk.colors.stroke, shape).clip(shape).background(Desk.colors.card), content = content)
}

/** Two lines of heading, the second one orange. */
@Composable
fun TwoLines(first: String, second: String, size: Int = 22) {
    val primary = Desk.colors.primary
    Text(
        buildAnnotatedString {
            append(first + "\n")
            withStyle(SpanStyle(color = primary)) { append(second) }
        },
        style = deskText(size, FontWeight.ExtraBold, if (size == 22) 28 else 29).copy(letterSpacing = (-0.4).sp),
        color = Desk.colors.text,
    )
}

@Composable
fun Small(text: String, modifier: Modifier = Modifier, color: Color = Desk.colors.textSub) =
    Text(text, modifier, style = deskText(13, lineHeight = 19), color = color)

/** An icon on a grey (or, when picked, peach) square. */
@Composable
fun IconSquare(icon: ImageVector, on: Boolean = false, size: Dp = 36.dp, tint: Color = Desk.colors.textSub) {
    val c = Desk.colors
    Box(Modifier.size(size).background(if (on) c.chip else c.tile, RoundedCornerShape(11.dp)), contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(18.dp), tint = tint)
    }
}

/** The bar for messages left. */
@Composable
fun Bar(part: Float, track: Color = Desk.colors.tile) {
    val c = Desk.colors
    Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(track)) {
        Box(Modifier.fillMaxWidth(part.coerceIn(0f, 1f)).fillMaxHeight().background(c.primary, CircleShape))
    }
}

/** A labelled box to type in. */
@Composable
fun Field(
    label: String,
    value: String,
    hint: String,
    onChange: (String) -> Unit,
    onEnter: () -> Unit,
    modifier: Modifier = Modifier,
    secret: Boolean = false,
    enabled: Boolean = true,
) {
    val c = Desk.colors
    val touch = remember { MutableInteractionSource() }
    val focused by touch.collectIsFocusedAsState()
    val shape = RoundedCornerShape(12.dp)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        GroupLabel(label)
        BasicTextField(
            value,
            onChange,
            Modifier.fillMaxWidth().semantics { contentDescription = label },
            enabled = enabled,
            singleLine = true,
            textStyle = deskText(14).copy(color = c.text),
            cursorBrush = SolidColor(c.primary),
            interactionSource = touch,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onEnter() }),
            visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        ) { input ->
            Box(
                Modifier.height(42.dp).background(c.page, shape)
                    .border(if (focused) 2.dp else 1.dp, if (focused) c.primary else c.stroke, shape).padding(horizontal = 14.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (value.isEmpty()) Line(hint, deskText(14), color = c.textSub)
                input()
            }
        }
    }
}

/** A box over the whole window. Escape or a click outside closes it. */
@Composable
fun Dialog(onClose: () -> Unit, radius: Dp, content: @Composable ColumnScope.() -> Unit) {
    val c = Desk.colors
    val dark = c == DeskDark
    val shape = RoundedCornerShape(radius)
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (dark) 0.6f else 0.35f))
            .pointerInput(onClose) { detectTapGestures { onClose() } }
            .onPreviewKeyEvent { e -> (e.key == Key.Escape && e.type == KeyEventType.KeyDown).also { if (it) onClose() } },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.width(400.dp).shadow(24.dp, shape).background(c.card, shape).pointerInput(Unit) {
                detectTapGestures {}
            }.padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            content = content,
        )
    }
}

/** A round chip with a word, dark when picked. */
@Composable
fun ChoiceChip(label: String, on: Boolean, onClick: () -> Unit) {
    val c = Desk.colors
    Box(
        Modifier.height(34.dp).clip(CircleShape).background(if (on) c.text else c.tile)
            .clickable(role = Role.RadioButton, onClick = onClick).padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) { Line(label, deskText(13, FontWeight.SemiBold), color = if (on) c.card else c.text) }
}

/** A row that leads somewhere, with an icon, two lines and an arrow. */
@Composable
fun WayRow(icon: ImageVector, title: String, sub: String, onClick: () -> Unit) {
    Hairline()
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconSquare(icon, size = 34.dp)
        Column(Modifier.weight(1f)) {
            Line(title, deskText(14, FontWeight.SemiBold))
            Line(sub, deskText(12), color = Desk.colors.textSub)
        }
        Icon(Icons.Forward, null, Modifier.size(15.dp), tint = Desk.colors.textSub)
    }
}
