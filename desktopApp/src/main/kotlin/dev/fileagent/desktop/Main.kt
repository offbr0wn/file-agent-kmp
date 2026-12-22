package dev.fileagent.desktop

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.window.WindowDraggableArea
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.FrameWindowScope
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import dev.fileagent.desktop.files.FilesIntent
import dev.fileagent.desktop.places.PlacesEffect
import dev.fileagent.desktop.places.PlacesIntent
import dev.fileagent.desktop.res.Res
import dev.fileagent.desktop.res.another_folder
import dev.fileagent.desktop.res.app_name
import dev.fileagent.desktop.res.window_icon
import dev.fileagent.desktop.sort.SortEffect
import dev.fileagent.desktop.sort.SortIntent
import dev.fileagent.desktop.sort.SortState
import dev.fileagent.desktop.ui.AppScreen
import dev.fileagent.desktop.ui.AppUi
import dev.fileagent.desktop.ui.Desk
import dev.fileagent.desktop.ui.DeskTheme
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import java.awt.Desktop
import java.awt.Dimension
import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileLock

fun main() {
    val os = HostOs.current
    // Two copies of the app would write over each other's undo history, so a second one doesn't start.
    val lock = onlyCopy(os.dataFolder()) ?: return
    val graph = DesktopGraph(os)
    application {
        val sort by graph.sortViewModel.state.collectAsState()
        var closing by remember { mutableStateOf(false) }
        // Quitting half way through a move would lose its Undo, so the app leaves once the files are where they belong.
        LaunchedEffect(closing, sort.busy) {
            if (closing && !sort.busy) {
                lock.release()
                exitApplication()
            }
        }
        DisposableEffect(Unit) {
            // The Mac's own Quit (⌘Q) waits in the same way.
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.APP_QUIT_HANDLER)) {
                Desktop.getDesktop().setQuitHandler { _, response ->
                    response.cancelQuit()
                    closing = true
                }
            }
            onDispose {}
        }
        Window(
            onCloseRequest = { closing = true },
            state = rememberWindowState(size = DpSize(1280.dp, 800.dp)),
            visible = !closing,
            title = if (os == HostOs.Mac) "" else stringResource(Res.string.app_name),
            icon = painterResource(Res.drawable.window_icon),
            onPreviewKeyEvent = { moveKeys(it, os, sort, graph) },
        ) {
            LaunchedEffect(Unit) { window.minimumSize = Dimension(1040, 640) }
            DeskTheme { AppWindow(graph, os, sort) }
        }
    }
}

/** ⌘↩ or Ctrl+Enter is the Move files button. */
private fun moveKeys(event: KeyEvent, os: HostOs, sort: SortState, graph: DesktopGraph): Boolean {
    val modifier = if (os == HostOs.Mac) event.isMetaPressed else event.isCtrlPressed
    val pressed = event.type == KeyEventType.KeyDown && event.key == Key.Enter && modifier && sort.preview != null
    if (pressed) graph.sortViewModel.onIntent(SortIntent.Move)
    return pressed
}

private fun onlyCopy(folder: File): FileLock? {
    folder.mkdirs()
    return RandomAccessFile(File(folder, "running.lock"), "rw").channel.tryLock()
}

@Composable
private fun FrameWindowScope.AppWindow(graph: DesktopGraph, os: HostOs, sort: SortState) {
    val places by graph.placesViewModel.state.collectAsState()
    val files by graph.filesViewModel.state.collectAsState()
    WindowChrome(os)

    val pickerTitle = stringResource(Res.string.another_folder)
    LaunchedEffect(Unit) {
        graph.placesViewModel.effects.collect { effect ->
            when (effect) {
                PlacesEffect.PickFolder ->
                    pickFolder(window, os, pickerTitle)?.let { graph.placesViewModel.onIntent(PlacesIntent.FolderPicked(it)) }
            }
        }
    }
    LaunchedEffect(Unit) {
        graph.sortViewModel.effects.collect { effect ->
            when (effect) {
                SortEffect.FilesChanged -> graph.filesViewModel.onIntent(FilesIntent.Refresh)
            }
        }
    }
    // Quick sort is always about the folder on screen, and counts again when what is in it changes.
    LaunchedEffect(files.path, files.entries) { graph.sortViewModel.onIntent(SortIntent.FolderShown(files.path)) }
    // Files change in other apps too, so look again when the person comes back to this window.
    val focused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(focused) { if (focused) graph.filesViewModel.onIntent(FilesIntent.Refresh) }

    val ui = AppUi(
        places,
        files,
        sort,
        graph.placesViewModel::onIntent,
        graph.filesViewModel::onIntent,
        graph.sortViewModel::onIntent,
    )
    AppScreen(ui, os) {
        WindowDraggableArea { Box(Modifier.fillMaxWidth().height(52.dp)) }
    }
}

/** On a Mac the window buttons sit inside the sidebar. On Windows the title bar takes the sidebar's colour. */
@Composable
private fun FrameWindowScope.WindowChrome(os: HostOs) {
    val dark = isSystemInDarkTheme()
    val sidebar = Desk.colors.sidebar.toArgb()
    LaunchedEffect(dark) {
        when (os) {
            HostOs.Mac -> with(window.rootPane) {
                putClientProperty("apple.awt.fullWindowContent", true)
                putClientProperty("apple.awt.transparentTitleBar", true)
                putClientProperty("apple.awt.windowTitleVisible", false)
            }
            HostOs.Windows -> WindowsTitleBar.paint(window, dark, sidebar and 0xFFFFFF)
            HostOs.Linux -> Unit
        }
    }
}
