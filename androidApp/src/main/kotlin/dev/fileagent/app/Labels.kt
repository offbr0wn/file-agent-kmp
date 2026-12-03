package dev.fileagent.app

import dev.fileagent.agent.PlannedAction

fun fileKind(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
    "jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif" -> "image"
    "mp4", "mkv", "mov", "webm", "3gp", "avi", "m4v" -> "video"
    "mp3", "m4a", "wav", "ogg", "flac", "aac", "opus" -> "audio"
    "pdf" -> "pdf"
    "txt", "md", "json", "csv", "log", "xml", "yml", "yaml", "kt", "kts", "java", "py", "js", "ts", "html", "css",
    "ini", "conf", "srt", "sh", "toml", "gradle", "properties",
    -> "text"
    else -> "other"
}

fun PlannedAction.label() = when (this) {
    is PlannedAction.Mkdir -> "New folder $path"
    is PlannedAction.Move -> "$from → $to"
    is PlannedAction.Delete -> "Delete $path"
}
