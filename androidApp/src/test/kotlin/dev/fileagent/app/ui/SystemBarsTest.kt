package dev.fileagent.app.ui

import android.graphics.Color
import android.util.TypedValue
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.core.view.WindowCompat
import dev.fileagent.app.R
import dev.fileagent.app.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The clock and the navigation buttons stay readable over the app, whatever the phone's own theme is. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class SystemBarsTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private fun activity() = Robolectric.buildActivity(ComponentActivity::class.java).apply { get().setTheme(R.style.Theme_FileAgent) }.setup().get()

    private fun ComponentActivity.darkIcons(): Pair<Boolean, Boolean> =
        WindowCompat.getInsetsController(window, window.decorView).run { isAppearanceLightStatusBars to isAppearanceLightNavigationBars }

    private fun iconsFollowTheApp() {
        val a = activity()
        var mode by mutableStateOf(ThemeMode.Light)
        a.setContent { SystemBarIcons(dark = !mode.isDark()) }
        compose.waitForIdle()
        assertEquals(true to true, a.darkIcons())
        mode = ThemeMode.Dark
        compose.waitForIdle()
        assertEquals(false to false, a.darkIcons())
    }

    @Test
    @Config(qualifiers = "night")
    fun iconsFollowTheAppOnADarkPhone() = iconsFollowTheApp()

    @Test
    @Config(qualifiers = "notnight")
    fun iconsFollowTheAppOnALightPhone() = iconsFollowTheApp()

    @Test
    fun setAgainAfterTheSplashChangedThem() {
        val a = activity()
        var splashEnded by mutableStateOf(false)
        a.setContent { SystemBarIcons(dark = true, again = splashEnded) }
        compose.waitForIdle()
        WindowCompat.getInsetsController(a.window, a.window.decorView).isAppearanceLightStatusBars = false
        splashEnded = true
        compose.waitForIdle()
        assertEquals(true to true, a.darkIcons())
    }

    /** Android 14 and older take the bar colours from the theme. */
    @Test
    fun theThemeMakesTheBarsSeeThrough() {
        val theme = activity().theme
        for (attr in listOf(android.R.attr.statusBarColor, android.R.attr.navigationBarColor)) {
            val value = TypedValue().also { theme.resolveAttribute(attr, it, true) }
            assertEquals(Color.TRANSPARENT, value.data)
        }
    }

    @Test
    fun theAppDrawsBesideTheCameraHole() {
        val a = activity()
        a.window.drawBehindSystemBars()
        assertEquals(WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS, a.window.attributes.layoutInDisplayCutoutMode)
    }
}
