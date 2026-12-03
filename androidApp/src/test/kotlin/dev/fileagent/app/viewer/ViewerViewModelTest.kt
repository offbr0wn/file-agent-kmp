package dev.fileagent.app.viewer

import android.media.MediaDataSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class ViewerViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    private class FakeRepo : ViewerRepository {
        val local = mutableMapOf<String, File>()
        var gate: CompletableDeferred<Unit>? = null
        var fail: String? = null

        override fun localFile(path: String) = local[path]

        override suspend fun download(path: String, onProgress: (Int) -> Unit): File {
            onProgress(50)
            gate?.await()
            fail?.let { error(it) }
            return File("/cache/${path.substringAfterLast('/')}")
        }

        override fun mediaSource(path: String): MediaDataSource? = null
    }

    private val repo = FakeRepo()
    private lateinit var vm: ViewerViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        vm = ViewerViewModel(repo, io = dispatcher)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val viewing get() = vm.state.value.viewing

    @Test
    fun aPhoneFileOpensStraightAway() {
        repo.local["Phone/a.jpg"] = File("/sdcard/a.jpg")
        vm.onIntent(ViewerIntent.Open("Phone/a.jpg"))
        assertEquals(Viewing("Phone/a.jpg", "a.jpg", "image", File("/sdcard/a.jpg")), viewing)
    }

    @Test
    fun nasVideoStreamsWithoutLoading() {
        vm.onIntent(ViewerIntent.Open("NAS/clip.mp4"))
        assertEquals(Viewing("NAS/clip.mp4", "clip.mp4", "video"), viewing)
    }

    @Test
    fun aNasFileLoadsWithProgressThenShows() = runTest(dispatcher) {
        repo.gate = CompletableDeferred()
        vm.onIntent(ViewerIntent.Open("NAS/doc.pdf"))
        assertEquals("Loading", viewing?.loading)
        advanceUntilIdle()
        assertEquals("Loading 50%", viewing?.loading)
        repo.gate!!.complete(Unit)
        advanceUntilIdle()
        assertNull(viewing?.loading)
        assertEquals(File("/cache/doc.pdf"), viewing?.file)
    }

    @Test
    fun aFailedLoadShowsWhy() = runTest(dispatcher) {
        repo.fail = "Too big to show here"
        vm.onIntent(ViewerIntent.Open("NAS/big.pdf"))
        advanceUntilIdle()
        assertEquals("Too big to show here", viewing?.error)
        assertNull(viewing?.file)
    }

    @Test
    fun closingStopsTheLoad() = runTest(dispatcher) {
        repo.gate = CompletableDeferred()
        vm.onIntent(ViewerIntent.Open("NAS/doc.pdf"))
        advanceUntilIdle()
        vm.onIntent(ViewerIntent.Close)
        repo.gate!!.complete(Unit)
        advanceUntilIdle()
        assertNull(viewing)
    }

    @Test
    fun openWithIsAnEffect() = runTest(dispatcher) {
        vm.onIntent(ViewerIntent.OpenWith(File("/cache/doc.pdf")))
        assertEquals(ViewerEffect.OpenWith(File("/cache/doc.pdf")), vm.effects.first())
    }
}
