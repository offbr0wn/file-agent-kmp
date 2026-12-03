package dev.fileagent.app.ui

import dev.fileagent.app.chat.ChatIntent
import java.io.File

/** The chat's intents and its two disk lookups, handed to every screen that works with the chat. */
class ChatUi(
    val onIntent: (ChatIntent) -> Unit,
    /** Folders at the top of the phone's storage. */
    val phoneFolders: () -> List<String>,
    /** The real file on the phone for a place path, if there is one. */
    val localFileFor: (String) -> File?,
)
