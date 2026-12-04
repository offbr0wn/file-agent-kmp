package dev.fileagent.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import dev.fileagent.app.ThemeMode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi", application = android.app.Application::class)
class UpdateDesignShots {
    @get:Rule val compose = createComposeRule()

    private fun shot(name: String, dark: Boolean, u: PlayUpdateUi) {
        compose.setContent {
            SuiTheme(if (dark) ThemeMode.Dark else ThemeMode.Light) {
                val c = LocalSui.current
                Column(Modifier.fillMaxWidth().background(c.page).padding(20.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
                    Column {
                        SectionLabel("Automation")
                        ListCard { SettingRow("Daily auto-sort", "On", chevron = false) }
                    }
                    Column {
                        SectionLabel("App")
                        AppUpdateSection("1.0.158", u, autoCheck = true, {}, {}, {}, {})
                    }
                    Column {
                        SectionLabel("Memory")
                        ListCard { SettingRow("Things File Agent remembers", "0") }
                    }
                }
            }
        }
        compose.onRoot().captureRoboImage("/tmp/upd/$name.png")
    }


    @Test fun idleLight() = shot("light_1_idle", false, PlayUpdateUi.Idle)
    @Test fun checkingLight() = shot("light_2_checking", false, PlayUpdateUi.Checking)
    @Test fun upLight() = shot("light_3_up_to_date", false, PlayUpdateUi.UpToDate)
    @Test fun availLight() = shot("light_4_available", false, PlayUpdateUi.Available("1.0.171"))
    @Test fun dlLight() = shot("light_5_downloading", false, PlayUpdateUi.Downloading("1.0.171", 42))
    @Test fun readyLight() = shot("light_6_ready", false, PlayUpdateUi.Ready("1.0.171"))
    @Test fun idleDark() = shot("dark_1_idle", true, PlayUpdateUi.Idle)
    @Test fun checkingDark() = shot("dark_2_checking", true, PlayUpdateUi.Checking)
    @Test fun upDark() = shot("dark_3_up_to_date", true, PlayUpdateUi.UpToDate)
    @Test fun availDark() = shot("dark_4_available", true, PlayUpdateUi.Available("1.0.171"))
    @Test fun dlDark() = shot("dark_5_downloading", true, PlayUpdateUi.Downloading("1.0.171", 42))
    @Test fun readyDark() = shot("dark_6_ready", true, PlayUpdateUi.Ready("1.0.171"))

    private fun notice(name: String, dark: Boolean) {
        compose.setContent {
            SuiTheme(if (dark) ThemeMode.Dark else ThemeMode.Light) {
                val c = LocalSui.current
                Column(Modifier.fillMaxWidth().background(c.page).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    UpdateNotice("1.0.171", {}, {})
                }
            }
        }
        compose.onRoot().captureRoboImage("/tmp/upd/$name.png")
    }

    @Test fun noticeLight() = notice("light_7_notice", false)
    @Test fun noticeDark() = notice("dark_7_notice", true)
}
