package dev.fileagent.desktop.data

import dev.fileagent.desktop.HostOs
import java.io.File

/** Folders that belong to the computer. They are never offered, listed or sorted. */
object SystemFolders {
    private val onWindowsDrive = setOf(
        "Windows", "Program Files", "Program Files (x86)", "ProgramData", "PerfLogs", "Recovery",
        "System Volume Information", "\$Recycle.Bin", "\$WinREAgent",
    )
    private val inMacHome = setOf("Library", "Applications")
    private val onMacDisk = setOf(
        "System", "Library", "Applications", "Users", "Volumes", "bin", "sbin", "usr", "private",
        "opt", "cores", "dev", "etc", "tmp", "var", "home",
    )

    /** The names to leave out at the top of [root]. */
    fun inside(root: File, os: HostOs = HostOs.current, home: File = File(System.getProperty("user.home"))): Set<String> = when {
        os == HostOs.Windows -> if (root.parentFile == null) onWindowsDrive else setOf("AppData").takeIf { root == home }.orEmpty()
        root == home -> inMacHome
        root.parentFile == null -> onMacDisk
        else -> emptySet()
    }

    /** True for a folder that must not be picked, because it is, or sits inside, one of the above. */
    fun isOffLimits(folder: File, os: HostOs = HostOs.current, home: File = File(System.getProperty("user.home"))): Boolean {
        val f = folder.canonicalFile
        val homeRoot = home.canonicalFile
        if (os != HostOs.Windows && f.parentFile == null) return true
        // What is left of the path once the drive, or the person's own folder, is taken off.
        val fromHome = f.takeIf { it.startsWith(homeRoot) }?.relativeTo(homeRoot)?.path?.firstPart()
        if (fromHome != null) return fromHome in inside(homeRoot, os, homeRoot)
        val top = generateSequence(f) { it.parentFile }.last()
        val first = f.relativeTo(top).path.firstPart()
        // Other disks on a Mac are folders inside /Volumes, and those are fine to pick.
        if (os == HostOs.Mac && first == "Volumes") return f.parentFile == top
        return first in inside(top, os, homeRoot)
    }

    private fun String.firstPart(): String = replace('\\', '/').substringBefore('/')
}
