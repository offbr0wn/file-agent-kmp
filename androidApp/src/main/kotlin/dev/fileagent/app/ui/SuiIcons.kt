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

enum class SuiIconKind {
    Menu,
    Plus,
    Send,
    Close,
    Settings,
    Chat,
    Folder,
    Back,
    Trash,
    Chevron,
    Check,
    Phone,
    Server,
    Edit,
    Image,
    Doc,
    Video,
    Box,
    Speaker,
    Bolt,
    Lock,
    Undo,
}

/** Line icons: 20 unit grid, 1.6 stroke, round caps, current colour. */
@Composable
fun SuiIcon(kind: SuiIconKind, tint: Color, iconSize: Dp = 20.dp) {
    Canvas(Modifier.size(iconSize)) {
        val u = size.width / 20f
        val w = 1.6.dp.toPx()
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
            drawLine(tint, Offset(x1 * u, y1 * u), Offset(x2 * u, y2 * u), strokeWidth = w, cap = StrokeCap.Round)
        val stroke = Stroke(width = w, cap = StrokeCap.Round)
        when (kind) {
            SuiIconKind.Menu -> {
                line(3f, 6f, 17f, 6f)
                line(3f, 10f, 17f, 10f)
                line(3f, 14f, 12f, 14f)
            }
            SuiIconKind.Plus -> {
                line(10f, 4f, 10f, 16f)
                line(4f, 10f, 16f, 10f)
            }
            SuiIconKind.Send -> {
                line(10f, 16f, 10f, 4f)
                line(5f, 9f, 10f, 4f)
                line(15f, 9f, 10f, 4f)
            }
            SuiIconKind.Close -> {
                line(5f, 5f, 15f, 15f)
                line(15f, 5f, 5f, 15f)
            }
            SuiIconKind.Back -> {
                line(16f, 10f, 4f, 10f)
                line(9f, 5f, 4f, 10f)
                line(9f, 15f, 4f, 10f)
            }
            SuiIconKind.Chevron -> {
                line(7f, 8f, 10f, 11f)
                line(13f, 8f, 10f, 11f)
            }
            SuiIconKind.Settings -> {
                drawCircle(tint, radius = 2.6f * u, style = stroke)
                drawCircle(tint, radius = 6.6f * u, style = stroke)
            }
            SuiIconKind.Chat -> {
                drawRoundRect(
                    tint,
                    topLeft = Offset(3f * u, 4f * u),
                    size = androidx.compose.ui.geometry.Size(14f * u, 10f * u),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(3f * u),
                    style = stroke,
                )
                line(7f, 14f, 6f, 17f)
            }
            SuiIconKind.Folder -> {
                line(3f, 6f, 8f, 6f)
                line(8f, 6f, 10f, 8f)
                line(10f, 8f, 17f, 8f)
                line(17f, 8f, 17f, 15f)
                line(17f, 15f, 3f, 15f)
                line(3f, 15f, 3f, 6f)
            }
            SuiIconKind.Speaker -> {
                line(3f, 8f, 6f, 8f)
                line(6f, 8f, 10f, 4f)
                line(10f, 4f, 10f, 16f)
                line(10f, 16f, 6f, 12f)
                line(6f, 12f, 3f, 12f)
                line(3f, 12f, 3f, 8f)
                line(13f, 7.5f, 14f, 10f)
                line(14f, 10f, 13f, 12.5f)
                line(15.5f, 5.5f, 17f, 10f)
                line(17f, 10f, 15.5f, 14.5f)
            }
            SuiIconKind.Bolt -> {
                line(11f, 2.5f, 5f, 11f)
                line(5f, 11f, 10f, 11f)
                line(10f, 11f, 9f, 17.5f)
                line(9f, 17.5f, 15f, 9f)
                line(15f, 9f, 10f, 9f)
                line(10f, 9f, 11f, 2.5f)
            }
            SuiIconKind.Lock -> {
                drawRoundRect(
                    tint,
                    topLeft = Offset(4.5f * u, 9f * u),
                    size = androidx.compose.ui.geometry.Size(11f * u, 8f * u),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(2f * u),
                    style = stroke,
                )
                line(7f, 9f, 7f, 6.5f)
                line(13f, 9f, 13f, 6.5f)
                drawArc(
                    tint,
                    180f,
                    180f,
                    false,
                    topLeft = Offset(7f * u, 3.5f * u),
                    size = androidx.compose.ui.geometry.Size(6f * u, 6f * u),
                    style = stroke,
                )
            }
            SuiIconKind.Undo -> {
                line(4f, 8f, 13f, 8f)
                line(4f, 8f, 7f, 5f)
                line(4f, 8f, 7f, 11f)
                drawArc(
                    tint,
                    -90f,
                    180f,
                    false,
                    topLeft = Offset(9f * u, 8f * u),
                    size = androidx.compose.ui.geometry.Size(8f * u, 8f * u),
                    style = stroke,
                )
                line(13f, 16f, 8f, 16f)
            }
            SuiIconKind.Image -> {
                drawRoundRect(
                    tint,
                    topLeft = Offset(3f * u, 4f * u),
                    size = androidx.compose.ui.geometry.Size(14f * u, 12f * u),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(2f * u),
                    style = stroke,
                )
                line(3f, 13f, 7f, 9f)
                line(7f, 9f, 11f, 13f)
                line(11f, 13f, 13f, 11f)
                line(13f, 11f, 17f, 15f)
            }
            SuiIconKind.Doc -> {
                line(5f, 3f, 12f, 3f)
                line(12f, 3f, 15f, 6f)
                line(15f, 6f, 15f, 17f)
                line(15f, 17f, 5f, 17f)
                line(5f, 17f, 5f, 3f)
                line(8f, 10f, 12f, 10f)
                line(8f, 13f, 12f, 13f)
            }
            SuiIconKind.Video -> {
                drawRoundRect(
                    tint,
                    topLeft = Offset(3f * u, 5f * u),
                    size = androidx.compose.ui.geometry.Size(14f * u, 10f * u),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(2f * u),
                    style = stroke,
                )
                line(9f, 8f, 12f, 10f)
                line(12f, 10f, 9f, 12f)
                line(9f, 12f, 9f, 8f)
            }
            SuiIconKind.Box -> {
                drawRoundRect(
                    tint,
                    topLeft = Offset(4f * u, 3f * u),
                    size = androidx.compose.ui.geometry.Size(12f * u, 14f * u),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(2f * u),
                    style = stroke,
                )
                line(10f, 3f, 10f, 11f)
            }
            SuiIconKind.Check -> {
                line(4.5f, 10.5f, 8.5f, 14.5f)
                line(8.5f, 14.5f, 15.5f, 6f)
            }
            SuiIconKind.Phone -> {
                drawRoundRect(
                    tint,
                    topLeft = Offset(6f * u, 3f * u),
                    size = androidx.compose.ui.geometry.Size(8f * u, 14f * u),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(2f * u),
                    style = stroke,
                )
                line(9f, 14.5f, 11f, 14.5f)
            }
            SuiIconKind.Server -> {
                drawRoundRect(
                    tint,
                    topLeft = Offset(3.5f * u, 4f * u),
                    size = androidx.compose.ui.geometry.Size(13f * u, 5f * u),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(1.5f * u),
                    style = stroke,
                )
                drawRoundRect(
                    tint,
                    topLeft = Offset(3.5f * u, 11f * u),
                    size = androidx.compose.ui.geometry.Size(13f * u, 5f * u),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(1.5f * u),
                    style = stroke,
                )
                line(6.5f, 6.5f, 7f, 6.5f)
                line(6.5f, 13.5f, 7f, 13.5f)
            }
            SuiIconKind.Edit -> {
                line(4f, 16f, 7f, 15.5f)
                line(7f, 15.5f, 15.5f, 7f)
                line(15.5f, 7f, 13f, 4.5f)
                line(13f, 4.5f, 4.5f, 13f)
                line(4.5f, 13f, 4f, 16f)
            }
            SuiIconKind.Trash -> {
                line(4f, 6f, 16f, 6f)
                line(8f, 6f, 8f, 4f)
                line(8f, 4f, 12f, 4f)
                line(12f, 4f, 12f, 6f)
                line(6f, 6f, 7f, 16f)
                line(7f, 16f, 13f, 16f)
                line(13f, 16f, 14f, 6f)
            }
        }
    }
}

/** 36dp icon button. Primary = the send button. */
@Composable
fun SuiIconButton(kind: SuiIconKind, onClick: () -> Unit, label: String, primary: Boolean = false, enabled: Boolean = true) {
    val c = LocalSui.current
    val bg = when {
        !enabled && primary -> c.tile
        primary -> c.primary
        else -> Color.Transparent
    }
    val tint = when {
        !enabled -> c.textSoft
        primary -> c.onStrong
        else -> c.textSub
    }
    Box(
        Modifier.size(36.dp).clip(SuiShape.control).background(bg)
            .clickable(enabled = enabled, onClickLabel = label, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { SuiIcon(kind, tint) }
}
