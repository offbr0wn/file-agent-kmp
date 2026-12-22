package dev.fileagent.desktop.files

import dev.fileagent.desktop.data.Place
import dev.fileagent.desktop.data.PlacesRepository
import dev.fileagent.fs.FileEntry
import dev.fileagent.fs.FolderAccessException
import kotlinx.coroutines.flow.StateFlow
import java.awt.Desktop
import java.io.File

sealed interface Listing {
    data class Files(val entries: List<FileEntry>) : Listing
    data class Failed(val problem: FilesProblem) : Listing
}

interface FilesData {
    val places: StateFlow<List<Place>>
    fun list(path: String): Listing

    /** How many files sit loose in a folder. Null if it can't be read. */
    fun looseFiles(path: String): Int?

    /** How many things are in a folder. Null if it can't be read. */
    fun itemCount(path: String): Int?

    /** Opens the file in the app the computer uses for it. False if there is none. */
    fun open(path: String): Boolean
}

class DiskFilesData(private val repository: PlacesRepository) : FilesData {
    override val places get() = repository.places

    override fun list(path: String): Listing = try {
        val fs = repository.fileSystem()
        val place = repository.places.value.find { it.name == path.substringBefore('/') }
        if (place == null || !File(place.path).isDirectory || fs.info(path)?.isDir != true) {
            Listing.Failed(FilesProblem.Missing)
        } else {
            Listing.Files(fs.list(path))
        }
    } catch (e: FolderAccessException) {
        Listing.Failed(FilesProblem.NoAccess)
    } catch (e: SecurityException) {
        Listing.Failed(FilesProblem.Missing)
    }

    override fun looseFiles(path: String): Int? = entries(path)?.count { !it.isDir }

    override fun itemCount(path: String): Int? = entries(path)?.size

    private fun entries(path: String): List<FileEntry>? = runCatching { repository.fileSystem().list(path) }.getOrNull()

    override fun open(path: String): Boolean = runCatching {
        val place = repository.places.value.first { it.name == path.substringBefore('/') }
        Desktop.getDesktop().open(File(place.path, path.substringAfter('/')))
    }.isSuccess
}
