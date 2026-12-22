package dev.fileagent.desktop.data

import dev.fileagent.fs.DesktopFileSystem
import dev.fileagent.fs.PlacesFileSystem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import java.io.File

/** What a picked folder is, for its icon and where it sits in the sidebar. */
@Serializable
enum class PlaceKind { Downloads, Desktop, Documents, Pictures, Folder, Drive }

/**
 * A folder the person lets File Agent see. [name] is both what they read and the first part of
 * every path inside it ("Downloads/cv.pdf"), so it is unique and never changes.
 */
@Serializable
data class Place(val name: String, val path: String, val kind: PlaceKind)

/** The folders the person picked. The app can't reach anything outside them. */
class PlacesRepository(private val file: JsonFile<List<Place>>) {
    private val _places = MutableStateFlow(file.load())
    val places: StateFlow<List<Place>> = _places.asStateFlow()

    fun save(places: List<Place>) {
        file.save(places)
        _places.value = places
    }

    /** Reads and moves files in the picked folders only. */
    fun fileSystem(): PlacesFileSystem = PlacesFileSystem(
        places.value.associate { it.name to DesktopFileSystem(File(it.path), SystemFolders.inside(File(it.path))) },
    )
}
