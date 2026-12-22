package dev.fileagent.desktop.places

import dev.fileagent.desktop.data.KnownFolders
import dev.fileagent.desktop.data.Place
import dev.fileagent.desktop.data.PlacesRepository
import dev.fileagent.desktop.data.SystemFolders
import dev.fileagent.fs.DesktopFileSystem
import kotlinx.coroutines.flow.StateFlow
import java.io.File

interface PlacesData {
    val saved: StateFlow<List<Place>>
    fun save(places: List<Place>)

    /** Downloads, Desktop and the rest, and other drives. */
    fun known(): List<Place>

    /** Files sitting loose in the folder, or null if the computer won't let the app in. On a Mac this is what makes it ask. */
    fun looseFiles(place: Place): Int?
    fun isOffLimits(path: String): Boolean
    fun isInOneDrive(path: String): Boolean
}

class DiskPlacesData(private val repository: PlacesRepository, private val folders: KnownFolders) : PlacesData {
    override val saved get() = repository.places
    override fun save(places: List<Place>) = repository.save(places)
    override fun known() = folders.all()
    override fun looseFiles(place: Place): Int? = runCatching {
        val root = File(place.path)
        DesktopFileSystem(root, SystemFolders.inside(root)).list("").count { !it.isDir }
    }.getOrNull()

    override fun isOffLimits(path: String) = runCatching { SystemFolders.isOffLimits(File(path)) }.getOrDefault(true)
    override fun isInOneDrive(path: String) = KnownFolders.isInOneDrive(path)
}
