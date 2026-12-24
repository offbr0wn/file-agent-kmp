package dev.fileagent.app.viewer

import dev.fileagent.app.MediaKind
import dev.fileagent.app.data.IncomingFile

import java.io.File

/**
 * A file open in the built-in viewer.
 * [kind]: how the viewer shows it.
 * [file] is the file on the phone (or a cached copy of a NAS file). Null while a NAS
 * file loads, and for NAS video and audio, which play straight from the NAS.
 */
data class Viewing(
    val path: String,
    val name: String,
    val kind: MediaKind,
    val file: File? = null,
    /** A NAS file is being copied to the phone: [percent] once known. */
    val loading: Boolean = false,
    val percent: Int? = null,
    /** It couldn't be opened. [error] is the short reason, when there is one. */
    val failed: Boolean = false,
    val error: String? = null,
    /** Set when another app opened it ("Open with"): then the viewer offers Ask about it and Save a copy. */
    val external: IncomingFile? = null,
    /** Opened from a plan that deletes files: the viewer then offers to keep it. */
    val fromPlan: Boolean = false,
    /** Save a copy is running. */
    val saving: Boolean = false,
    /** Where the saved copy went, as a place path. Null until saved. */
    val savedTo: String? = null,
    /** Save a copy didn't work. */
    val saveFailed: Boolean = false,
)

/** What the built-in viewer shows: nothing, or one file over any screen. */
data class ViewerState(val viewing: Viewing? = null)

sealed interface ViewerIntent {
    /**
     * Shows a file from the saved places. NAS video and audio stream; other NAS files load first.
     * [fromPlan]: it was opened from a plan that deletes files.
     */
    data class Open(val path: String, val fromPlan: Boolean = false) : ViewerIntent

    data object Close : ViewerIntent

    /** Shows a file another app sent with "Open with". [uri] is the link it sent. */
    data class OpenExternal(val uri: String) : ViewerIntent

    /** Starts a chat about the file another app sent. */
    data object AskAbout : ViewerIntent

    /** Copies the file another app sent into Download/From other apps. */
    data object SaveCopy : ViewerIntent

    /** Hands the file to another app (gallery, player, PDF reader). */
    data class OpenWith(val file: File) : ViewerIntent
}

sealed interface ViewerEffect {
    data class OpenWith(val file: File) : ViewerEffect

    /** Start a new chat with this file attached. */
    data class AskAbout(val file: IncomingFile) : ViewerEffect
}
