package dev.fileagent.app.data

import dev.fileagent.app.PlaceConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The saved places (phone folders and NAS shares). Every feature reads them from here. */
class PlacesRepository(load: () -> List<PlaceConfig>, private val save: (List<PlaceConfig>) -> Unit) {
    private val _places = MutableStateFlow(load())
    val places: StateFlow<List<PlaceConfig>> = _places.asStateFlow()

    fun set(places: List<PlaceConfig>) {
        save(places)
        _places.value = places
    }
}
