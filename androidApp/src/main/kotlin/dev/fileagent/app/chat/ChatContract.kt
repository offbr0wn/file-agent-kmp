package dev.fileagent.app.chat

import dev.fileagent.agent.Plan
import dev.fileagent.agent.UndoBatch
import dev.fileagent.app.PlaceConfig
import dev.fileagent.app.Provider
import dev.fileagent.app.data.IncomingFile

/** Everything the chat screen draws: the open chat, its plan, places, memory and which screen is open. */
data class ChatState(
    /** The active AI, mirrored from the AI settings. */
    val provider: Provider = Provider.Claude,
    val hasApiKey: Boolean = false,
    /** Model id sent to the selected provider, its short name, and whether it can see pictures (null: unknown). */
    val model: String = "",
    val modelName: String = "",
    val modelVision: Boolean? = null,
    val busy: Boolean = false,
    /** A message is on its way to the AI: its pictures or shared files are being copied, or messages left are being checked. */
    val sending: Boolean = false,
    /** A typed message that couldn't go (no messages left), on its way back to the message box. */
    val unsent: UnsentMessage? = null,
    // ---- open chat
    val chatId: String? = null,
    val title: String = "New chat",
    val items: List<ChatItem> = emptyList(),
    val plan: Plan? = null,
    /** Indexes of plan actions the user has ticked. */
    val selected: Set<Int> = emptySet(),
    val chats: List<ChatMeta> = emptyList(),
    /** Folders the open chat may use (place names). */
    val chatPlaces: List<String> = emptyList(),
    // ---- settings
    val showSettings: Boolean = false,
    val undo: List<UndoBatch> = emptyList(),
    val places: List<PlaceConfig> = emptyList(),
    val memory: List<String> = emptyList(),
    /** The file manager is open. Its own state lives in FilesViewModel. */
    val showFiles: Boolean = false,
    /** The folder the file manager opens at, e.g. a folder tapped on the folder sizes card. Null: where it was. */
    val filesStart: String? = null,
    /** Progress while a plan is being applied (the card shows "Moving 3 of 10"). Null when idle. */
    val applying: ApplyProgress? = null,
    /** How far a zip or unzip has got, 0 to 1. Null for other work (no bar to fill). */
    val applyingFraction: Float? = null,
    /** The work running can be stopped part way (zip and unzip). */
    val applyingCanStop: Boolean = false,
    /** Counts for the home screen's first folder. Null until loaded or when it can't be read. */
    val homeStats: HomeStats? = null,
    /** Free up space is looking through a folder. Null when it isn't. */
    val spaceCheck: SpaceCheck? = null,
    // ---- files another app shared
    /** Waiting in the message box, to go with the next message. */
    val shared: List<IncomingFile> = emptyList(),
    /** Names and places of shared files are still being looked up. */
    val sharedLoading: Boolean = false,
    /** A message about shared files that aren't in any place, waiting for [SharedChoice]. */
    val sharedAsk: String? = null,
    /** Which choice is running for [sharedAsk]. */
    val sharedWorking: SharedChoice? = null,
    /** The last choice didn't work (the folder couldn't be added or the files copied). */
    val sharedFailed: Boolean = false,
) {
    /**
     * A message is on its way, the AI is answering, or a plan is being carried out. The open chat
     * stays open until that ends, so the result lands in the chat it belongs to and Stop stays in reach.
     */
    val working: Boolean get() = busy || sending || applying != null
}

/** What was in the message box when Send was tapped. */
data class UnsentMessage(val text: String, val images: List<android.net.Uri> = emptyList())

/** A Free up space check that is running: which folder, what it looks for, how far it got. */
data class SpaceCheck(
    val place: String,
    val kinds: Set<SpaceKind>,
    val progress: SpaceProgress = SpaceProgress(),
    /** The scan is over and its result is on its way into the chat. */
    val done: Boolean = false,
)

/** What to do with shared files that aren't in any of the places. */
enum class SharedChoice {
    /** Save their folders as places, then work on the originals. */
    AddFolder,

    /** Copy them into Download/From other apps and work on the copies. */
    UseCopies,
}

sealed interface ChatIntent {
    /** Sends a message with any pictures. Runs in a foreground service so it keeps going in the background. */
    data class Send(val text: String, val images: List<android.net.Uri> = emptyList()) : ChatIntent

    /** The message box took [ChatState.unsent] back. */
    data object UnsentBack : ChatIntent

    /** A reply button tapped: free checks run at once, the rest goes to the AI. */
    data class Choose(val text: String) : ChatIntent

    data object NewChat : ChatIntent

    /** Send the last message again, with its pictures, after it failed. */
    data object Retry : ChatIntent

    data class OpenChat(val id: String) : ChatIntent

    data class DeleteChat(val id: String) : ChatIntent

    /** Gives the open chat a new name. A blank name is ignored. */
    data class RenameChat(val title: String) : ChatIntent

    /** Free sort with no AI: files in the chat's first folder go into Sorted/<type>. */
    data object QuickSort : ChatIntent

    /**
     * Free, no AI: finds copies, big old files and installers in the chat's first folder and its
     * folders, then shows them as one card to send to the bin. [kinds]: only some of them.
     */
    data class FreeUpSpace(val kinds: Set<SpaceKind> = SpaceKind.entries.toSet()) : ChatIntent

    /** Counts the files in the chat's first folder for the home screen. */
    data object LoadHomeStats : ChatIntent

    /** Quick sort one folder (a place or a folder inside it), from the file manager. */
    data class QuickSortFolder(val path: String) : ChatIntent

    /** Sends a bad AI reply to be checked. [done] gets true when it was sent. */
    data class Report(val text: String, val done: (Boolean) -> Unit) : ChatIntent

    /** Turns a folder on or off for the open chat. */
    data class ToggleChatPlace(val name: String) : ChatIntent

    /** Switches the open chat to this one folder, dropping the others. */
    data class PickChatPlace(val name: String) : ChatIntent

    /** Ticks or unticks a phone folder in the first-run guide. */
    data class TogglePhoneFolder(val folder: String) : ChatIntent

    /** Ticks or unticks one plan action. */
    data class Toggle(val index: Int) : ChatIntent

    /** Ticks or unticks a whole folder group of the plan at once. */
    data class ToggleGroup(val indices: List<Int>) : ChatIntent

    data object ApplyPlan : ChatIntent

    data object DiscardPlan : ChatIntent

    /** Stops a zip, unzip or copy part way. A half-made zip is removed; files already copied stay. */
    data object StopApply : ChatIntent

    data object UndoLast : ChatIntent

    /** Undo from a result in the chat: only if [appliedAtMillis] is still the newest change. */
    data class UndoChange(val appliedAtMillis: Long) : ChatIntent

    data class ShowSettings(val open: Boolean) : ChatIntent

    /** Opens or closes the file manager. What it shows lives in FilesViewModel. */
    data class ShowFiles(val open: Boolean, val path: String? = null) : ChatIntent

    /** Remembers ticks in a picture grid; the AI is told about them with the next message. */
    data class SetPicked(val index: Int, val picked: List<String>) : ChatIntent

    /** Turns files ticked in a picture grid into a plan to move them to the bin. */
    data class BinPicked(val paths: List<String>) : ChatIntent

    data class AddMemory(val fact: String) : ChatIntent

    data class RemoveMemory(val fact: String) : ChatIntent

    /**
     * Saves a place and turns it on for the open chat. Check [ChatViewModel.placeNameOk] first.
     * [only]: the chat switches to this place alone, as when picking one folder.
     */
    data class AddPlace(val place: PlaceConfig, val only: Boolean = false) : ChatIntent

    data class RemovePlace(val name: String) : ChatIntent

    /** Another app shared files (or the viewer's Ask about it): a new chat starts with them in the message box. */
    data class ShareIn(val uris: List<String>) : ChatIntent

    /** Takes the shared files out of the message box. */
    data object ClearShared : ChatIntent

    /** Answers the question about shared files that aren't in any place. */
    data class ChooseShared(val choice: SharedChoice) : ChatIntent
}

/** The change a result note can undo: its [undoAt] is the newest change in [undo]. Null if none. */
fun undoableChange(undoAt: Long?, undo: List<UndoBatch>): Long? = undoAt?.takeIf { undo.lastOrNull()?.appliedAtMillis == it }

/** What a plan being applied does. Copy also covers moves to another place (copied, then removed). */
enum class ApplyTask { Move, Rename, Copy, Zip, Unzip }

/**
 * How far a plan being applied has got. A plan counts [step] of [total] files. A zip, unzip or
 * copy ([packing]) names its [name] (or counts [total] files when null) and its [percent] once started.
 */
data class ApplyProgress(
    val task: ApplyTask,
    val step: Int = 0,
    val total: Int = 0,
    val packing: Boolean = false,
    val name: String? = null,
    val percent: Int? = null,
)
