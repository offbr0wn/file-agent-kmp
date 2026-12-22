package dev.fileagent.app

import dev.fileagent.agent.PlannedAction

/** What a file is, from its name, so the viewer and the AI know how to open it. */
enum class MediaKind { Image, Video, Audio, Pdf, Text, Other }

fun fileKind(name: String): MediaKind = when (name.substringAfterLast('.', "").lowercase()) {
    "jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif" -> MediaKind.Image
    "mp4", "mkv", "mov", "webm", "3gp", "avi", "m4v" -> MediaKind.Video
    "mp3", "m4a", "wav", "ogg", "flac", "aac", "opus" -> MediaKind.Audio
    "pdf" -> MediaKind.Pdf
    "txt", "md", "json", "csv", "log", "xml", "yml", "yaml", "kt", "kts", "java", "py", "js", "ts", "html", "css",
    "ini", "conf", "srt", "sh", "toml", "gradle", "properties",
    -> MediaKind.Text
    else -> MediaKind.Other
}

fun PlannedAction.label() = when (this) {
    is PlannedAction.Mkdir -> "New folder $path"
    is PlannedAction.Move -> "$from → $to"
    is PlannedAction.Delete -> "Delete $path"
    is PlannedAction.Zip -> "Zip ${paths.joinToString(", ")} → $to"
    is PlannedAction.Unzip -> "Unzip $path → $to"
    is PlannedAction.Copy -> "Copy $from → $to"
}
