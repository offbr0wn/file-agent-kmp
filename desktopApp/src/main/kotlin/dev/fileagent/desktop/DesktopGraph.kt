package dev.fileagent.desktop

import dev.fileagent.agent.UndoBatch
import dev.fileagent.app.data.UndoHistory
import dev.fileagent.desktop.data.JsonFile
import dev.fileagent.desktop.data.KnownFolders
import dev.fileagent.desktop.data.Place
import dev.fileagent.desktop.data.PlacesRepository
import dev.fileagent.desktop.files.DiskFilesData
import dev.fileagent.desktop.files.FilesViewModel
import dev.fileagent.desktop.places.DiskPlacesData
import dev.fileagent.desktop.places.PlacesViewModel
import dev.fileagent.desktop.sort.DiskSortData
import dev.fileagent.desktop.sort.SortViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.serialization.builtins.ListSerializer
import java.io.File

/** Builds the app's parts once. The window lives as long as the app, so the ViewModels do too. */
class DesktopGraph(os: HostOs, dataFolder: File = os.dataFolder()) {
    private val undoFile = JsonFile(File(dataFolder, "undo.json"), ListSerializer(UndoBatch.serializer()), emptyList())
    private val history = UndoHistory(undoFile::load) { undoFile.save(it.takeLast(UNDO_KEPT)) }
    private val places = PlacesRepository(JsonFile(File(dataFolder, "places.json"), ListSerializer(Place.serializer()), emptyList()))

    val placesViewModel = PlacesViewModel(DiskPlacesData(places, KnownFolders(os)), os.asksPerFolder, Dispatchers.IO)
    val filesViewModel = FilesViewModel(DiskFilesData(places), Dispatchers.IO)
    val sortViewModel = SortViewModel(DiskSortData(places), history, Dispatchers.IO)

    private companion object {
        const val UNDO_KEPT = 50
    }
}
