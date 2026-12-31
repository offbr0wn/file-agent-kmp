package dev.fileagent.app.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInput
import dev.fileagent.app.ThemeMode
import dev.fileagent.app.chat.ChatState
import dev.fileagent.app.chat.UnsentMessage
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A message that couldn't be sent (no messages left) is in the message box again. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi", application = android.app.Application::class)
class ComposerUnsentTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun theMessageComesBackBeforeWhatWasTypedSince() {
        var state by mutableStateOf(ChatState(chatPlaces = listOf("Download"), hasApiKey = true))
        compose.setContent {
            SuiTheme(ThemeMode.Light) {
                Composer(state, "Ask", onSend = { _, _ -> }, onFolders = {}, onSwitchModel = {}, onUnsentBack = { state = state.copy(unsent = null) })
            }
        }
        compose.onNode(hasSetTextAction()).performTextInput("and the videos")
        state = state.copy(unsent = UnsentMessage("Sort my photos"))
        compose.onNodeWithText("Sort my photos\nand the videos").assertExists()
        assertNull(state.unsent)
    }
}
