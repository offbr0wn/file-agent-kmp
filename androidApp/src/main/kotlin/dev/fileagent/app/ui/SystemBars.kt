package dev.fileagent.app.ui

import android.os.Build
import android.view.View
import android.view.Window
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat

/**
 * Lets the app draw behind the clock and the navigation buttons on every Android version.
 * Android 15 and newer do this anyway. The see-through bar colours are in Theme.FileAgent.
 *
 * Used instead of androidx's enableEdgeToEdge(), which sets the bar colours in code with calls
 * Android 15 retired; Google Play warns about those.
 */
internal fun Window.drawBehindSystemBars() {
    WindowCompat.setDecorFitsSystemWindows(this, false)
    // Beside the camera hole too. Android 10 has no "always", so it keeps the theme's short edges.
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        attributes = attributes.apply {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }
    }
}

/**
 * Colours the clock, battery and navigation buttons so they show on what's behind them:
 * [dark] ones on a light page, white ones on a dark page. Works on the window it's called in,
 * a full-screen dialog's or the app's. It's set again when [again] changes.
 */
@Composable
internal fun SystemBarIcons(dark: Boolean, again: Any? = null) {
    val view = LocalView.current
    DisposableEffect(view, dark, again) {
        val window = generateSequence<Any>(view) { (it as? View)?.parent }
            .filterIsInstance<DialogWindowProvider>().firstOrNull()?.window ?: view.context.findActivity()?.window
        window?.let {
            WindowCompat.getInsetsController(it, view).apply {
                isAppearanceLightStatusBars = dark
                isAppearanceLightNavigationBars = dark
            }
        }
        onDispose { }
    }
}
