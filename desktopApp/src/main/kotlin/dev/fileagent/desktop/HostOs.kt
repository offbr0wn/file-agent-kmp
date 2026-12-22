package dev.fileagent.desktop

import java.io.File

/** The kind of computer the app runs on. Linux is only for development and tests. */
enum class HostOs {
    Mac,
    Windows,
    Linux,
    ;

    /** macOS shows its own question the first time an app looks inside Downloads, Desktop or Documents. */
    val asksPerFolder: Boolean get() = this == Mac

    /** Where the app keeps its own small files (picked folders, undo history). */
    fun dataFolder(home: File = File(System.getProperty("user.home"))): File = when (this) {
        Mac -> File(home, "Library/Application Support/File Agent")
        Windows -> File(System.getenv("APPDATA")?.let(::File) ?: File(home, "AppData/Roaming"), "File Agent")
        Linux -> File(System.getenv("XDG_DATA_HOME")?.let(::File) ?: File(home, ".local/share"), "file-agent")
    }

    companion object {
        fun of(osName: String): HostOs = when {
            osName.startsWith("Mac", ignoreCase = true) -> Mac
            osName.startsWith("Windows", ignoreCase = true) -> Windows
            else -> Linux
        }

        val current: HostOs = of(System.getProperty("os.name").orEmpty())
    }
}
