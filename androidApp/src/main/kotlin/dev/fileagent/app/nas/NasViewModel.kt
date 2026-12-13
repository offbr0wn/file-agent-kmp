package dev.fileagent.app.nas

import dev.fileagent.app.PlaceType
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.fileagent.app.AppGraph
import dev.fileagent.app.data.PlacesRepository
import dev.fileagent.app.mvi.MviViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Finds NAS drives, signs in to them, and keeps track of which saved ones are reachable. */
class NasViewModel(
    private val repo: NasRepository,
    private val places: PlacesRepository,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : MviViewModel<NasState, NasIntent, NasEffect>(NasState()) {

    init {
        viewModelScope.launch { repo.found.collect { f -> setState { copy(found = f) } } }
        viewModelScope.launch { repo.scanning.collect { on -> setState { copy(scanning = on) } } }
        checkOnline()
    }

    override fun onIntent(intent: NasIntent) {
        when (intent) {
            NasIntent.StartScan -> {
                checkOnline()
                repo.startScan()
            }
            NasIntent.StopScan -> repo.stopScan()
            NasIntent.CheckOnline -> checkOnline()
            is NasIntent.SignIn -> signIn(intent)
            NasIntent.ClearSignIn -> {
                // A sign-in still running belongs to the sheet that was closed or edited: its
                // answer must not land in the next one.
                signInJob?.cancel()
                signInJob = null
                setState { copy(shares = null, error = null, signingIn = false, serverName = null) }
            }
        }
    }

    private var signInJob: Job? = null

    private fun signIn(i: NasIntent.SignIn) {
        if (current.signingIn) return
        setState { copy(shares = null, error = null, signingIn = true) }
        signInJob = viewModelScope.launch {
            val r = repo.listShares(i.host, i.user, i.password)
            if (signInJob != coroutineContext[Job]) return@launch
            signInJob = null
            setState {
                copy(signingIn = false, error = r.error, shares = if (r.error == null) r.shares else null, serverName = r.serverName)
            }
        }
    }

    /**
     * Checks which saved NAS drives answer right now, so the ones that are off or on another
     * network can be hidden. Also learns a NAS's name the first time it is reachable.
     */
    private fun checkOnline() {
        val hosts = places.places.value.filter { it.type == PlaceType.Smb && it.host.isNotBlank() }.map { it.host }.distinct()
        if (hosts.isEmpty()) return
        viewModelScope.launch {
            val up = withContext(io) { hosts.associateWith { repo.reachable(it) } }
            setState { copy(offline = up.filterValues { ok -> !ok }.keys) }
            val unnamed = places.places.value.filter {
                it.type == PlaceType.Smb && it.server.isBlank() && up[it.host] == true
            }.map { it.host }.distinct()
            if (unnamed.isEmpty()) return@launch
            val names = withContext(io) { unnamed.associateWith { repo.nameOf(it) } }
            if (names.values.any { it != null }) {
                places.set(
                    places.places.value.map { p ->
                        names[p.host]?.takeIf { p.type == PlaceType.Smb && p.server.isBlank() }?.let { p.copy(server = it) } ?: p
                    },
                )
            }
        }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val graph = AppGraph.get(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]!!)
                NasViewModel(LanNasRepository(graph.nasScanner), graph.placesRepository)
            }
        }
    }
}
