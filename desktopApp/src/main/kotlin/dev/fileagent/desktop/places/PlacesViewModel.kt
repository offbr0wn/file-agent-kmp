package dev.fileagent.desktop.places

import androidx.lifecycle.viewModelScope
import dev.fileagent.app.mvi.MviViewModel
import dev.fileagent.desktop.data.Place
import dev.fileagent.desktop.data.PlaceKind
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Picking the folders File Agent may see: the first run, and Settings later. */
class PlacesViewModel(private val data: PlacesData, asksPerFolder: Boolean, private val io: CoroutineDispatcher) :
    MviViewModel<PlacesState, PlacesIntent, PlacesEffect>(
        PlacesState(asksPerFolder = asksPerFolder, choosing = data.saved.value.isEmpty(), hasSaved = data.saved.value.isNotEmpty()),
    ) {
    init {
        if (current.choosing) loadOptions()
    }

    override fun onIntent(intent: PlacesIntent) {
        when (intent) {
            is PlacesIntent.Toggle -> toggle(intent.path)
            PlacesIntent.AddFolder -> sendEffect(PlacesEffect.PickFolder)
            is PlacesIntent.FolderPicked -> add(intent.path)
            PlacesIntent.Start -> start()
            PlacesIntent.ChooseAgain -> {
                setState { copy(choosing = true, problem = null) }
                loadOptions()
            }
        }
    }

    private fun loadOptions() {
        viewModelScope.launch {
            val saved = data.saved.value
            val options = withContext(io) {
                val known = data.known()
                val paths = known.map { it.path }.toSet()
                // A saved folder keeps the name it was saved with: the undo history uses it.
                (known.map { k -> saved.find { it.path == k.path } ?: k } + saved.filter { it.path !in paths }).map {
                    val picked = it in saved
                    // On a Mac, looking inside is what makes macOS ask, so folders not picked yet are left alone.
                    val access = if (picked || !current.asksPerFolder) FolderAccess.Checking else FolderAccess.NotAsked
                    PlaceOption(it, access, picked, inOneDrive = data.isInOneDrive(it.path))
                }
            }
            setState { copy(options = options) }
            options.filter { it.access == FolderAccess.Checking }.forEach { check(it.place) }
        }
    }

    private suspend fun check(place: Place) {
        val loose = withContext(io) { data.looseFiles(place) }
        update(place.path) {
            copy(
                access = if (loose ==
                    null
                ) {
                    FolderAccess.Denied
                } else {
                    FolderAccess.Allowed
                },
                looseFiles = loose,
                picked = picked && loose != null,
            )
        }
    }

    private fun toggle(path: String) {
        val option = current.options.find { it.place.path == path } ?: return
        when {
            option.access == FolderAccess.Checking -> Unit
            option.access == FolderAccess.Allowed -> update(path) { copy(picked = !picked) }
            else -> {
                update(path) { copy(access = FolderAccess.Checking, picked = true) }
                viewModelScope.launch { check(option.place) }
            }
        }
    }

    private fun add(path: String) {
        if (current.options.any { it.place.path == path }) return setState { copy(problem = PlacesProblem.AlreadyThere) }
        viewModelScope.launch {
            if (withContext(io) { data.isOffLimits(path) }) return@launch setState { copy(problem = PlacesProblem.SystemFolder) }
            val place = Place(uniqueName(path), path, PlaceKind.Folder)
            val option = PlaceOption(place, FolderAccess.Checking, picked = true, inOneDrive = data.isInOneDrive(path))
            setState { copy(options = options + option, problem = null) }
            check(place)
        }
    }

    /** The folder's own name, or "Work (2)" when there is already a Work. */
    private fun uniqueName(path: String): String {
        val base = path.trimEnd('/', '\\').substringAfterLast('/').substringAfterLast('\\').ifBlank { path.filter { it.isLetterOrDigit() } }
        val taken = current.options.map { it.place.name.lowercase() }
        return generateSequence(1) { it + 1 }.map { if (it == 1) base else "$base ($it)" }.first { it.lowercase() !in taken }
    }

    private fun start() {
        val picked = current.options.filter { it.picked }.map { it.place }
        if (picked.isEmpty()) return
        viewModelScope.launch {
            withContext(io) { data.save(picked) }
            setState { copy(choosing = false, hasSaved = true, problem = null) }
        }
    }

    private fun update(path: String, change: PlaceOption.() -> PlaceOption) =
        setState { copy(options = options.map { if (it.place.path == path) it.change() else it }) }
}
