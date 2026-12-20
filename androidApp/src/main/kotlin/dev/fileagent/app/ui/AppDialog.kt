package dev.fileagent.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.MenuDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp

/**
 * Every pop-up in the app. Classic: the usual solid pop-up. Glass: frosted glass in the middle of
 * the screen with a light edge, and the screen behind it blurs (Android 12 and newer, where the
 * phone allows blur).
 */
@Composable
fun AppDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    containerColor: Color,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
) {
    // A dialog is its own window that starts from the phone's text size: put the app's back.
    val confirm: @Composable () -> Unit = { FitTextSize(confirmButton) }
    val dismiss = dismissButton?.let { b -> @Composable { FitTextSize(b) } }
    val titled = title?.let { t -> @Composable { FitTextSize(t) } }
    val body = text?.let { t -> @Composable { FitTextSize(t) } }
    if (!LocalGlass.current.on) {
        AlertDialog(
            onDismissRequest = onDismissRequest,
            confirmButton = confirm,
            modifier = modifier,
            dismissButton = dismiss,
            title = titled,
            text = body,
            containerColor = containerColor,
        )
        return
    }
    val shape = RoundedCornerShape(30.dp)
    AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = confirm,
        modifier = modifier.border(1.dp, glassEdge(), shape),
        dismissButton = dismiss,
        title = {
            BlurBehind()
            titled?.invoke()
        },
        text = body,
        shape = shape,
        containerColor = containerColor.copy(alpha = glassWindowAlpha()),
    )
}

/**
 * Every small drop-down menu. Glass: a frosted menu with a light edge. Menus can't blur what's
 * behind them, so they stay nearly solid to keep their words easy to read.
 */
@Composable
fun AppMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    containerColor: Color,
    modifier: Modifier = Modifier,
    offset: DpOffset = DpOffset(0.dp, 0.dp),
    shape: Shape = MenuDefaults.shape,
    shadowElevation: Dp = MenuDefaults.ShadowElevation,
    content: @Composable ColumnScope.() -> Unit,
) {
    val glass = LocalGlass.current
    if (!glass.on) {
        DropdownMenu(expanded, onDismissRequest, modifier, offset, shape = shape, containerColor = containerColor, shadowElevation = shadowElevation, content = content)
        return
    }
    val round = RoundedCornerShape(20.dp)
    DropdownMenu(
        expanded,
        onDismissRequest,
        modifier,
        offset,
        shape = round,
        containerColor = containerColor.copy(alpha = if (glass.easyRead) 0.97f else 0.92f),
        shadowElevation = shadowElevation,
        border = BorderStroke(1.dp, glassEdge()),
        content = content,
    )
}
