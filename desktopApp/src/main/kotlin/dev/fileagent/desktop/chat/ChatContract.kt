package dev.fileagent.desktop.chat

import dev.fileagent.agent.Plan
import dev.fileagent.app.Provider
import dev.fileagent.app.chat.ChatItem
import dev.fileagent.app.chat.ChatKind
import dev.fileagent.app.chat.ChatMeta
import dev.fileagent.desktop.account.FREE_MESSAGES

/** A question that waits because the free messages ran out. It is sent once an AI can answer it. */
data class HeldQuestion(val text: String, val pictures: List<String>)

/** A plan being carried out. [percent] is for copies and zips, which can take a while each. */
data class PlanProgress(val done: Int, val total: Int, val percent: Int? = null)

data class ChatState(
    val chatId: String? = null,
    val title: String = "",
    val items: List<ChatItem> = emptyList(),
    /** The AI is answering. */
    val busy: Boolean = false,
    val plan: ChatPlan? = null,
    val applying: PlanProgress? = null,
    val undoing: Boolean = false,
    /** The newest change that can still be undone. */
    val newestChange: Long? = null,
    val chats: List<ChatMeta> = emptyList(),
    /** Every folder the app may see, and the ones this chat is about. */
    val places: List<String> = emptyList(),
    val chatPlaces: List<String> = emptyList(),
    val provider: Provider = Provider.Hosted,
    /** Messages left with File Agent AI. */
    val messagesLeft: Int = FREE_MESSAGES,
    val free: Boolean = true,
    /** Pictures waiting in the message box. */
    val pictures: List<String> = emptyList(),
    val pictureProblem: Boolean = false,
    val held: HeldQuestion? = null,
) {
    /** Nothing asked yet: the greeting shows. */
    val isNew: Boolean get() = items.isEmpty() && held == null

    /** The question can't be answered because File Agent AI has no messages left. */
    val outOfMessages: Boolean
        get() {
            val error = items.lastOrNull()?.takeIf { it.kind == ChatKind.Error && !busy && provider == Provider.Hosted }
            return held != null || (error != null && (messagesLeft <= 0 || "no AI messages left" in error.text))
        }

    /** Files are being changed right now, so the app must not quit. */
    val changingFiles: Boolean get() = applying != null || undoing

    /** The files the chat is about, lit up in the file list. */
    val about: Set<String>
        get() = when {
            busy -> setOfNotNull(items.lastOrNull { it.kind == ChatKind.Activity }?.let { pathIn(it.text.substringAfterLast('\n')) })
            else -> plan?.rows?.map { it.path }?.toSet().orEmpty()
        }
}

sealed interface ChatIntent {
    /** [sorting] is a Quick sort plan on screen, which the message is about. */
    data class Send(val text: String, val sorting: Plan? = null) : ChatIntent
    data object Stop : ChatIntent

    /** Asks the last question again after a problem. */
    data object Retry : ChatIntent
    data object NewChat : ChatIntent
    data class OpenChat(val id: String) : ChatIntent
    data class TogglePlace(val name: String) : ChatIntent

    /** The folder open in the middle of the window. A new chat is about it. */
    data class FolderShown(val path: String) : ChatIntent
    data object AddPicture : ChatIntent
    data class PicturePicked(val file: String) : ChatIntent
    data class RemovePicture(val picture: String) : ChatIntent
    data class Tick(val row: Int) : ChatIntent

    /** The tick of a whole folder in the plan. */
    data class TickFolder(val folder: String) : ChatIntent
    data object Apply : ChatIntent
    data object NotNow : ChatIntent
    data class Undo(val at: Long) : ChatIntent
}

sealed interface ChatEffect {
    /** Files changed: the file list should look again. */
    data object FilesChanged : ChatEffect

    /** The AI opens this folder for the person. */
    data class OpenFolder(val path: String) : ChatEffect

    /** Open the computer's own picture picker. */
    data object PickPicture : ChatEffect
}
