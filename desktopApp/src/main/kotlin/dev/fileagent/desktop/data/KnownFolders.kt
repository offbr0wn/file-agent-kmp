package dev.fileagent.desktop.data

import com.sun.jna.platform.win32.Guid.GUID
import com.sun.jna.platform.win32.Shell32Util
import dev.fileagent.desktop.HostOs
import java.io.File
import javax.swing.filechooser.FileSystemView
import com.sun.jna.platform.win32.KnownFolders as WinFolders

/** Finds the folders everyone has, and the other drives, on this computer. */
class KnownFolders(private val os: HostOs, private val home: File = File(System.getProperty("user.home"))) {
    fun all(): List<Place> = listOf(
        Place("Downloads", downloads().path, PlaceKind.Downloads),
        Place("Desktop", desktop().path, PlaceKind.Desktop),
        Place("Documents", documents().path, PlaceKind.Documents),
        Place("Pictures", pictures().path, PlaceKind.Pictures),
    ).filter { File(it.path).isDirectory } + drives()

    // Windows lets people (and OneDrive) keep these somewhere else, so it has to be asked.
    private fun downloads() = windows(WinFolders.FOLDERID_Downloads) ?: File(home, "Downloads")
    private fun desktop() = windows(WinFolders.FOLDERID_Desktop) ?: File(home, "Desktop")
    private fun documents() = windows(WinFolders.FOLDERID_Documents) ?: File(home, "Documents")
    private fun pictures() = windows(WinFolders.FOLDERID_Pictures) ?: File(home, "Pictures")

    private fun windows(id: GUID): File? =
        if (os == HostOs.Windows) runCatching { File(Shell32Util.getKnownFolderPath(id)) }.getOrNull() else null

    /** Every drive but the one Windows or macOS itself is on: that one's files live in the folders above. */
    private fun drives(): List<Place> = when (os) {
        HostOs.Windows -> File.listRoots().orEmpty()
            .filter { !it.path.equals(systemDrive(), ignoreCase = true) && it.isDirectory && it.totalSpace > 0 }
            .map { Place(driveName(it), it.path, PlaceKind.Drive) }
        // The start-up disk is in /Volumes too, as a link to "/".
        HostOs.Mac -> File("/Volumes").listFiles().orEmpty()
            .filter { it.isDirectory && !it.isHidden && it.canonicalPath != "/" && it.canWrite() }
            .map { Place(it.name, it.path, PlaceKind.Drive) }
        HostOs.Linux -> emptyList()
    }

    private fun systemDrive(): String = (System.getenv("SystemDrive") ?: "C:") + "\\"

    /** "Data (D:)", as Explorer shows it. */
    private fun driveName(root: File): String = runCatching { FileSystemView.getFileSystemView().getSystemDisplayName(root) }.getOrNull()
        ?.replace('/', '-')?.takeIf { it.isNotBlank() } ?: root.path.trimEnd('\\')

    companion object {
        /** True for a folder OneDrive keeps a copy of, so moves in it also happen on the person's other devices. */
        fun isInOneDrive(path: String): Boolean =
            listOf("OneDrive", "OneDriveConsumer", "OneDriveCommercial").mapNotNull(System::getenv).any { File(path).startsWith(File(it)) }
    }
}
