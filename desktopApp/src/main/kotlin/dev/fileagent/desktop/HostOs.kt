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

    /** Where a download of a few GB goes. On Windows the usual folder may be copied between work computers. */
    fun bigFilesFolder(home: File = File(System.getProperty("user.home"))): File = if (this ==
        Windows
    ) {
        File(System.getenv("LOCALAPPDATA")?.let(::File) ?: File(home, "AppData/Local"), "File Agent")
    } else {
        dataFolder(home)
    }

    /** Google's library for the AI on this computer is made for these. A Mac with an Intel chip is not one of them. */
    fun runsLocalAi(chip: String = System.getProperty("os.arch").orEmpty()): Boolean = when (this) {
        Mac -> chip == "aarch64"
        Windows, Linux -> chip == "amd64" || chip == "x86_64"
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
