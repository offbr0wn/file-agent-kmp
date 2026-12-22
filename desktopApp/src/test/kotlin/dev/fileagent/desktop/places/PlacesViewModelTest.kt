package dev.fileagent.desktop.places

import dev.fileagent.desktop.data.Place
import dev.fileagent.desktop.data.PlaceKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlacesViewModelTest {
    private val io = StandardTestDispatcher()
    private val downloads = Place("Downloads", "/me/Downloads", PlaceKind.Downloads)
    private val desktop = Place("Desktop", "/me/Desktop", PlaceKind.Desktop)

    private inner class FakeData(saved: List<Place> = emptyList()) : PlacesData {
        override val saved = MutableStateFlow(saved)
        val looked = mutableListOf<String>()
        var refused = setOf<String>()

        override fun save(places: List<Place>) {
            saved.value = places
        }

        override fun known() = listOf(downloads, desktop)
        override fun looseFiles(place: Place): Int? {
            looked += place.name
            return if (place.path in refused) null else 3
        }

        override fun isOffLimits(path: String) = path.startsWith("/System")
        override fun isInOneDrive(path: String) = false
    }

    @Before fun setUp() = Dispatchers.setMain(io)

    @After fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.model(data: FakeData, mac: Boolean = true) = PlacesViewModel(data, mac, io).also { advanceUntilIdle() }

    @Test
    fun macFoldersAreOnlyLookedAtOnceAllowed() = runTest(io) {
        val data = FakeData()
        val vm = model(data)
        assertTrue(vm.state.value.choosing)
        assertEquals(emptyList<String>(), data.looked)
        assertFalse(vm.state.value.canStart)

        vm.onIntent(PlacesIntent.Toggle(downloads.path))
        advanceUntilIdle()
        assertEquals(listOf("Downloads"), data.looked)
        assertEquals(3, vm.state.value.options.first().looseFiles)

        vm.onIntent(PlacesIntent.Start)
        advanceUntilIdle()
        assertEquals(listOf(downloads), data.saved.value)
        assertFalse(vm.state.value.choosing)
    }

    @Test
    fun sayingNoLeavesTheFolderUnpickedAndCanBeTriedAgain() = runTest(io) {
        val data = FakeData().apply { refused = setOf(downloads.path) }
        val vm = model(data)
        vm.onIntent(PlacesIntent.Toggle(downloads.path))
        advanceUntilIdle()
        assertEquals(FolderAccess.Denied, vm.state.value.options.first().access)
        assertFalse(vm.state.value.canStart)

        data.refused = emptySet()
        vm.onIntent(PlacesIntent.Toggle(downloads.path))
        advanceUntilIdle()
        assertTrue(vm.state.value.canStart)
    }

    @Test
    fun windowsCountsEverythingStraightAway() = runTest(io) {
        val vm = model(FakeData(), mac = false)
        assertEquals(listOf(3, 3), vm.state.value.options.map { it.looseFiles })
        assertFalse(vm.state.value.canStart)
    }

    @Test
    fun addedFoldersGetTheirOwnNameAndSystemOnesAreRefused() = runTest(io) {
        val vm = model(FakeData())
        vm.onIntent(PlacesIntent.FolderPicked("/work/Downloads"))
        advanceUntilIdle()
        assertEquals("Downloads (2)", vm.state.value.options.last().place.name)
        assertTrue(vm.state.value.options.last().picked)

        vm.onIntent(PlacesIntent.FolderPicked("/System/Fonts"))
        advanceUntilIdle()
        assertEquals(PlacesProblem.SystemFolder, vm.state.value.problem)
        vm.onIntent(PlacesIntent.FolderPicked("/work/Downloads"))
        advanceUntilIdle()
        assertEquals(PlacesProblem.AlreadyThere, vm.state.value.problem)
        assertEquals(3, vm.state.value.options.size)
    }

    @Test
    fun settingsShowsWhatWasPickedBefore() = runTest(io) {
        val work = Place("Work", "/work", PlaceKind.Folder)
        val vm = model(FakeData(listOf(downloads, work)))
        assertFalse(vm.state.value.choosing)

        vm.onIntent(PlacesIntent.ChooseAgain)
        advanceUntilIdle()
        assertEquals(
            listOf("Downloads" to true, "Desktop" to false, "Work" to true),
            vm.state.value.options.map {
                it.place.name to
                    it.picked
            },
        )
        assertNull(vm.state.value.problem)
    }
}
