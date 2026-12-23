package dev.fileagent.app.ui

import android.os.Build
import android.view.View
import android.view.WindowManager
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider

/**
 * Every bottom sheet in the app. Classic: the usual solid sheet. Glass: a clear glass card that
 * floats just above the bottom edge, round on every corner, and the screen behind it blurs
 * (Android 12 and newer, where the phone allows blur).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppSheet(
    onDismissRequest: () -> Unit,
    sheetState: SheetState,
    containerColor: Color,
    content: @Composable ColumnScope.() -> Unit,
) {
    val glass = LocalGlass.current
    if (!glass.on) {
        ModalBottomSheet(onDismissRequest, sheetState = sheetState, containerColor = containerColor, shape = SheetShape) {
            val scope = this
            FitTextSize { scope.content() }
        }
        return
    }
    val shape = RoundedCornerShape(32.dp)
    val alpha = glassWindowAlpha()
    val edge = glassEdge()
    ModalBottomSheet(
        onDismissRequest,
        modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars).padding(10.dp).sheetEdge(sheetState, edge, shape),
        sheetState = sheetState,
        containerColor = containerColor.copy(alpha = alpha),
        shape = shape,
    ) {
        BlurBehind()
        val scope = this
        FitTextSize { scope.content() }
    }
}

/**
 * A hairline edge around the sheet. The sheet slides inside its modifier, so a plain border would stay
 * at the top of the screen; this one is drawn where the sheet is now.
 */
@OptIn(ExperimentalMaterial3Api::class)
private fun Modifier.sheetEdge(sheet: SheetState, edge: Brush, shape: Shape): Modifier = drawWithCache {
    val line = 1.dp.toPx()
    val outline = shape.createOutline(Size(size.width - line, size.height - line), layoutDirection, this)
    onDrawWithContent {
        drawContent()
        translate(line / 2, sheet.requireOffset() + line / 2) { drawOutline(outline, edge, style = Stroke(line)) }
    }
}

/** How solid a glass sheet or pop-up is: nearly solid where the phone can't blur behind it, so it stays easy to read. */
@Composable
internal fun glassWindowAlpha(): Float {
    val glass = LocalGlass.current
    val dark = LocalSui.current.page.luminance() < 0.5f
    val context = LocalContext.current
    val blurs = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        context.getSystemService(WindowManager::class.java)?.isCrossWindowBlurEnabled == true
    return when {
        glass.easyRead || !blurs -> 0.95f
        dark -> 0.86f
        else -> 0.84f
    }
}

/** Light catches the top edge of the glass and fades towards the bottom. */
@Composable
internal fun glassEdge(): Brush {
    val dark = LocalSui.current.page.luminance() < 0.5f
    return Brush.verticalGradient(
        0f to Color.White.copy(alpha = if (dark) 0.22f else 1f),
        1f to Color.White.copy(alpha = if (dark) 0.06f else 0.5f),
    )
}

/** Blurs whatever is behind this dialog's window. Phones that turn blur off (or Android 11 and older) skip it. */
@Composable
internal fun BlurBehind() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    val view = LocalView.current
    val radius = with(LocalDensity.current) { 24.dp.roundToPx() }
    DisposableEffect(view) {
        val window = generateSequence<Any>(view) { (it as? View)?.parent }
            .filterIsInstance<DialogWindowProvider>().firstOrNull()?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
        window?.attributes = window?.attributes?.apply { blurBehindRadius = radius }
        onDispose { }
    }
}
