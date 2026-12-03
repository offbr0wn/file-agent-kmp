package dev.fileagent.app.viewer

import java.io.File

/**
 * A file open in the built-in viewer.
 * kind: "image", "video", "audio", "text", "pdf" or "other".
 * [file] is the file on the phone (or a cached copy of a NAS file). Null while a NAS
 * file loads, and for NAS video and audio, which play straight from the NAS.
 */
data class Viewing(
    val path: String,
    val name: String,
    val kind: String,
    val file: File? = null,
    val loading: String? = null,
    val error: String? = null,
)

/** What the built-in viewer shows: nothing, or one file over any screen. */
data class ViewerState(val viewing: Viewing? = null)

sealed interface ViewerIntent {
    /** Shows a file from the saved places. NAS video and audio stream; other NAS files load first. */
    data class Open(val path: String) : ViewerIntent

    data object Close : ViewerIntent

    /** Hands the file to another app (gallery, player, PDF reader). */
    data class OpenWith(val file: File) : ViewerIntent
}

sealed interface ViewerEffect {
    data class OpenWith(val file: File) : ViewerEffect
}
