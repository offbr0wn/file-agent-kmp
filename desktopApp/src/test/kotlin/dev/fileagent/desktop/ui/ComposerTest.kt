package dev.fileagent.desktop.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.fileagent.app.Provider
import dev.fileagent.desktop.chat.ChatState
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class ComposerTest {
    /** The names of the folder and the AI used to push the Send button into a sliver. */
    @Test fun sendStaysRoundNextToLongNames() = runComposeUiTest {
        val state = ChatState(places = listOf(FOLDER), chatPlaces = listOf(FOLDER), provider = Provider.OpenRouter)
        setContent {
            DeskTheme(dark = false) {
                Box(Modifier.width(300.dp)) {
                    Composer(state, planning = false, paused = false, menuOpen = false, onMenu = {}, onSend = {}, onIntent = {})
                }
            }
        }
        onNode(hasContentDescription("Send") and hasClickAction(), useUnmergedTree = false)
            .assertWidthIsEqualTo(34.dp)
            .assertHeightIsEqualTo(34.dp)
    }

    private companion object {
        const val FOLDER = "Holiday photos from Greece"
    }
}
