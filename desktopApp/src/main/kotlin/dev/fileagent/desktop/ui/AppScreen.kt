package dev.fileagent.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import dev.fileagent.desktop.HostOs
import dev.fileagent.desktop.account.AccountIntent
import dev.fileagent.desktop.account.AccountState
import dev.fileagent.desktop.ai.AiIntent
import dev.fileagent.desktop.ai.AiState
import dev.fileagent.desktop.chat.ChatIntent
import dev.fileagent.desktop.chat.ChatState
import dev.fileagent.desktop.files.FilesIntent
import dev.fileagent.desktop.files.FilesState
import dev.fileagent.desktop.places.PlacesIntent
import dev.fileagent.desktop.places.PlacesState
import dev.fileagent.desktop.res.Res
import dev.fileagent.desktop.res.after_the_move
import dev.fileagent.desktop.res.moving_n_of_n
import dev.fileagent.desktop.sort.MoveProgress
import dev.fileagent.desktop.sort.SortIntent
import dev.fileagent.desktop.sort.SortPreview
import dev.fileagent.desktop.sort.SortState
import dev.fileagent.desktop.update.UpdateIntent
import dev.fileagent.desktop.update.UpdateState
import org.jetbrains.compose.resources.stringResource

/** Everything the window draws, and where its clicks go. */
class AppUi(
    val places: PlacesState,
    val files: FilesState,
    val sort: SortState,
    val chat: ChatState,
    val ai: AiState,
    val account: AccountState,
    val update: UpdateState = UpdateState(),
    val onPlaces: (PlacesIntent) -> Unit = {},
    val onFiles: (FilesIntent) -> Unit = {},
    val onSort: (SortIntent) -> Unit = {},
    val onChat: (ChatIntent) -> Unit = {},
    val onAi: (AiIntent) -> Unit = {},
    val onAccount: (AccountIntent) -> Unit = {},
    val onUpdate: (UpdateIntent) -> Unit = {},
)

/** [windowTop] is the strip the Mac's window buttons sit in. It moves the window when dragged. */
@Composable
fun AppScreen(ui: AppUi, os: HostOs, windowTop: @Composable () -> Unit) {
    if (ui.places.choosing) {
        PickFoldersScreen(ui.places, ui.onPlaces)
        if (os == HostOs.Mac) windowTop()
        return
    }
    val changing = ui.sort.busy || ui.chat.changingFiles || ui.chat.busy
    // The answer lights files up and may need the middle of the window, so Settings makes room for it.
    val needsMiddle = ui.chat.busy || ui.chat.plan?.isLong == true || ui.sort.preview != null
    LaunchedEffect(needsMiddle) { if (needsMiddle) ui.onAi(AiIntent.CloseSettings) }
    Box(Modifier.fillMaxSize().background(Desk.colors.page)) {
        Row(Modifier.fillMaxSize()) {
            Sidebar(
                ui.files,
                ui.chat.chats,
                ui.chat.chatId.takeIf { ui.sort.preview == null && ui.sort.result == null },
                ui.ai.settingsOpen,
                onIntent = {
                    ui.onAi(AiIntent.CloseSettings)
                    ui.onFiles(it)
                },
                onChat = {
                    if (!changing) {
                        ui.onSort(SortIntent.Close)
                        ui.onChat(ChatIntent.OpenChat(it))
                    }
                },
                onSettings = {
                    ui.onAi(AiIntent.OpenSettings)
                    ui.onAccount(AccountIntent.Refresh)
                },
                notice = {
                    UpdateNotice(ui.update, ui.sort.busy || ui.chat.changingFiles, movingNow(ui), ui.onUpdate) {
                        ui.onAi(AiIntent.OpenSettings)
                        ui.onUpdate(UpdateIntent.OpenPage)
                    }
                },
            ) {
                if (os == HostOs.Mac) windowTop()
            }
            Middle(ui, onFolders = { if (!changing) ui.onPlaces(PlacesIntent.ChooseAgain) }, Modifier.weight(1f))
            ChatPane(ui, moveKeys = if (os == HostOs.Mac) "⌘↩" else "Ctrl+Enter")
        }
        AccountDialogs(ui.account, os, ui.onAccount)
    }
}

/** How far the files being moved are, when that is known. */
private fun movingNow(ui: AppUi): MoveProgress? = ui.sort.moving ?: ui.chat.applying?.let { MoveProgress(it.done, it.total) }

/** The file list, or what takes its place: Settings, or a plan too long for the chat. */
@Composable
private fun Middle(ui: AppUi, onFolders: () -> Unit, modifier: Modifier) {
    val sort = ui.sort.preview
    val plan = ui.chat.plan?.takeIf { it.isLong }
    when {
        ui.ai.settingsOpen -> SettingsPane(ui, onFolders, modifier)
        sort != null -> SortPreviewPane(sort, ui.sort.moving, ui.onSort, modifier)
        plan != null && ui.sort.result == null -> ChatPreview(plan, ui.chat.applying, ui.onChat, modifier)
        else -> FilesPane(ui.files, ui.onFiles, modifier, ui.chat.about)
    }
}

@Composable
private fun SortPreviewPane(preview: SortPreview, moving: MoveProgress?, onIntent: (SortIntent) -> Unit, modifier: Modifier) {
    PreviewPane(
        stringResource(Res.string.after_the_move, preview.folder.substringAfterLast('/')),
        preview.groups.map { group ->
            PreviewGroup(
                group.folder,
                group.isNew,
                group.files.map { PreviewFile(it.from, it.name, it.sizeBytes, it.modifiedMillis, it.from !in preview.unticked) },
            )
        },
        moving?.let { stringResource(Res.string.moving_n_of_n, it.done, it.total) },
        { onIntent(SortIntent.Tick(it as String)) },
        { onIntent(SortIntent.TickFolder(it)) },
        modifier,
    )
}
