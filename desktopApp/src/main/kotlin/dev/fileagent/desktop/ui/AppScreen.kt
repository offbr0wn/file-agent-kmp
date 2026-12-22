package dev.fileagent.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.fileagent.desktop.HostOs
import dev.fileagent.desktop.files.FilesIntent
import dev.fileagent.desktop.files.FilesState
import dev.fileagent.desktop.places.PlacesIntent
import dev.fileagent.desktop.places.PlacesState
import dev.fileagent.desktop.sort.SortIntent
import dev.fileagent.desktop.sort.SortState

/** Everything the window draws, and where its clicks go. */
class AppUi(
    val places: PlacesState,
    val files: FilesState,
    val sort: SortState,
    val onPlaces: (PlacesIntent) -> Unit,
    val onFiles: (FilesIntent) -> Unit,
    val onSort: (SortIntent) -> Unit,
)

/** [windowTop] is the strip the Mac's window buttons sit in. It moves the window when dragged. */
@Composable
fun AppScreen(ui: AppUi, os: HostOs, windowTop: @Composable () -> Unit) {
    if (ui.places.choosing) {
        PickFoldersScreen(ui.places, ui.onPlaces)
        if (os == HostOs.Mac) windowTop()
        return
    }
    Row(Modifier.fillMaxSize().background(Desk.colors.page)) {
        Sidebar(ui.files, ui.onFiles, onSettings = { if (!ui.sort.busy) ui.onPlaces(PlacesIntent.ChooseAgain) }) {
            if (os == HostOs.Mac) windowTop()
        }
        val preview = ui.sort.preview
        if (preview != null) {
            PreviewPane(preview, ui.sort.moving, ui.onSort, Modifier.weight(1f))
        } else {
            FilesPane(ui.files, ui.onFiles, Modifier.weight(1f))
        }
        ChatPane(
            ui.sort,
            ui.files.places,
            moveKeys = if (os == HostOs.Mac) "⌘↩" else "Ctrl+Enter",
            onOpen = { ui.onFiles(FilesIntent.Open(it)) },
            onIntent = ui.onSort,
        )
    }
}
