package dev.fileagent.app.nas

import dev.fileagent.app.PlaceType
import dev.fileagent.app.FoundNas
import dev.fileagent.app.PlaceConfig
import dev.fileagent.app.ShareLookup
import dev.fileagent.app.data.PlacesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NasViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val scope = TestScope(dispatcher)

    private class FakeNas : NasRepository {
        override val found = MutableStateFlow<List<FoundNas>>(emptyList())
        override val scanning = MutableStateFlow(false)
        val up = mutableSetOf<String>()
        val names = mutableMapOf<String, String>()
        var lookup = ShareLookup(listOf("Photos", "Music"), serverName = "DS220")
        var scans = 0

        /** When set, sign-in for that address waits until the gate opens. */
        val gates = mutableMapOf<String, kotlinx.coroutines.CompletableDeferred<ShareLookup>>()

        override fun startScan() {
            scans++
            scanning.value = true
        }

        override fun stopScan() {
            scanning.value = false
        }

        override suspend fun listShares(host: String, user: String, password: String) = gates[host]?.await() ?: lookup

        override fun reachable(host: String) = host in up

        override fun nameOf(host: String) = names[host]
    }

    private val nas = FakeNas()
    private var saved: List<PlaceConfig>? = null
    private val start = listOf(
        PlaceConfig(name = "Phone", type = PlaceType.Local),
        PlaceConfig(name = "Photos", type = PlaceType.Smb, host = "10.0.0.2"),
        PlaceConfig(name = "Backup", type = PlaceType.Smb, host = "10.0.0.3", server = "OLD"),
    )
    private val places = PlacesRepository({ start }, { saved = it })
    private lateinit var vm: NasViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        nas.up += "10.0.0.2"
        nas.names["10.0.0.2"] = "DS220"
        vm = NasViewModel(nas, places, io = dispatcher)
        scope.advanceUntilIdle()
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val state get() = vm.state.value

    @Test
    fun startupMarksOfflineDrivesAndLearnsNames() {
        assertEquals(setOf("10.0.0.3"), state.offline)
        assertEquals("DS220", saved!!.single { it.name == "Photos" }.server)
        assertEquals("OLD", saved!!.single { it.name == "Backup" }.server)
    }

    @Test
    fun scanFindingsShowUp() {
        vm.onIntent(NasIntent.StartScan)
        nas.found.value = listOf(FoundNas("DS220", "10.0.0.2"))
        scope.advanceUntilIdle()
        assertTrue(state.scanning)
        assertEquals(1, nas.scans)
        assertEquals(listOf(FoundNas("DS220", "10.0.0.2")), state.found)
        vm.onIntent(NasIntent.StopScan)
        scope.advanceUntilIdle()
        assertFalse(state.scanning)
    }

    @Test
    fun signInListsShares() {
        vm.onIntent(NasIntent.SignIn("10.0.0.2", "me", "pw"))
        assertTrue(state.signingIn)
        scope.advanceUntilIdle()
        assertFalse(state.signingIn)
        assertEquals(listOf("Photos", "Music"), state.shares)
        assertEquals("DS220", state.serverName)
        vm.onIntent(NasIntent.ClearSignIn)
        assertNull(state.shares)
        assertNull(state.serverName)
    }

    @Test
    fun aFailedSignInShowsWhyAndNoShares() {
        nas.lookup = ShareLookup(listOf("x"), error = "Wrong password")
        vm.onIntent(NasIntent.SignIn("10.0.0.2", "me", "bad"))
        scope.advanceUntilIdle()
        assertEquals("Wrong password", state.error)
        assertNull(state.shares)
    }

    /**
     * Closing the add-NAS sheet while a sign-in was still running cleared the sign-in, but the
     * answer landed afterwards. The next sheet (even for another NAS) then opened already signed in,
     * offering the first NAS's shares.
     */
    @Test
    fun aSignInAnswerAfterClosingTheSheetIsDropped() {
        val slow = kotlinx.coroutines.CompletableDeferred<ShareLookup>()
        nas.gates["10.0.0.2"] = slow
        vm.onIntent(NasIntent.SignIn("10.0.0.2", "me", "pw"))
        scope.advanceUntilIdle()
        vm.onIntent(NasIntent.ClearSignIn)
        slow.complete(ShareLookup(listOf("Photos"), serverName = "DS220"))
        scope.advanceUntilIdle()
        assertNull(state.shares)
        assertNull(state.serverName)
        assertFalse(state.signingIn)
    }

    /** A late answer from the first NAS must not overwrite the sign-in to the second one. */
    @Test
    fun aLateAnswerFromAnEarlierSignInDoesNotReplaceTheNewOne() {
        val slow = kotlinx.coroutines.CompletableDeferred<ShareLookup>()
        nas.gates["10.0.0.2"] = slow
        vm.onIntent(NasIntent.SignIn("10.0.0.2", "me", "pw"))
        scope.advanceUntilIdle()
        vm.onIntent(NasIntent.ClearSignIn)
        nas.lookup = ShareLookup(listOf("Backups"), serverName = "QNAP")
        vm.onIntent(NasIntent.SignIn("10.0.0.3", "me", "pw"))
        scope.advanceUntilIdle()
        slow.complete(ShareLookup(emptyList(), error = "Wrong username or password"))
        scope.advanceUntilIdle()
        assertEquals(listOf("Backups"), state.shares)
        assertEquals("QNAP", state.serverName)
        assertNull(state.error)
    }

    @Test
    fun placeTypeKeysDontChange() {
        // places.json from older builds saved these strings.
        assertEquals(listOf("local", "smb"), PlaceType.entries.map { it.key })
        assertEquals(PlaceType.Local, PlaceType.from("something new"))
    }
}
