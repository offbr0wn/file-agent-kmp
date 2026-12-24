package dev.fileagent.app.viewer

import dev.fileagent.app.MediaKind
import dev.fileagent.app.data.FakeIncomingFiles
import dev.fileagent.app.data.IncomingFile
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

        override fun openReader(path: String): dev.fileagent.fs.RandomReader? = null
    }

    private val repo = FakeRepo()
    private val incoming = FakeIncomingFiles()
    private lateinit var vm: ViewerViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        vm = ViewerViewModel(repo, incoming, io = dispatcher)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val viewing get() = vm.state.value.viewing

    @Test
    fun aPhoneFileOpensStraightAway() {
        repo.local["Phone/a.jpg"] = File("/sdcard/a.jpg")
        vm.onIntent(ViewerIntent.Open("Phone/a.jpg"))
        assertEquals(Viewing("Phone/a.jpg", "a.jpg", MediaKind.Image, File("/sdcard/a.jpg")), viewing)
    }

    @Test
    fun aFileFromADeletePlanSaysSoAlsoWhileItLoads() = runTest(dispatcher) {
        vm.onIntent(ViewerIntent.Open("NAS/doc.pdf", fromPlan = true))
        assertEquals(true, viewing?.fromPlan)
        advanceUntilIdle()
        assertEquals(true, viewing?.fromPlan)
        // The same file opened from Files or the Bin has no plan behind it.
        vm.onIntent(ViewerIntent.Open("NAS/doc.pdf"))
        assertEquals(false, viewing?.fromPlan)
    }

    @Test
    fun nasVideoStreamsWithoutLoading() {
        vm.onIntent(ViewerIntent.Open("NAS/clip.mp4"))
        assertEquals(Viewing("NAS/clip.mp4", "clip.mp4", MediaKind.Video), viewing)
    }

    @Test
    fun aNasFileLoadsWithProgressThenShows() = runTest(dispatcher) {
        repo.gate = CompletableDeferred()
        vm.onIntent(ViewerIntent.Open("NAS/doc.pdf"))
        assertEquals(true, viewing?.loading)
        assertNull(viewing?.percent)
        advanceUntilIdle()
        assertEquals(50, viewing?.percent)
        repo.gate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(false, viewing?.loading)
        assertNull(viewing?.percent)
        assertEquals(File("/cache/doc.pdf"), viewing?.file)
    }

    @Test
    fun aFailedLoadShowsWhy() = runTest(dispatcher) {
        repo.fail = "Too big to show here"
        vm.onIntent(ViewerIntent.Open("NAS/big.pdf"))
        advanceUntilIdle()
        assertEquals(true, viewing?.failed)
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

    @Test
    fun aFileFromAnotherAppLoadsAndSaysWhereItCameFrom() = runTest(dispatcher) {
        val f = IncomingFile("content://x/1", "IMG_1.jpg", 3_000_000)
        incoming.known[f.uri] = f
        vm.onIntent(ViewerIntent.OpenExternal(f.uri))
        assertEquals(true, viewing?.loading)
        advanceUntilIdle()
        assertEquals("IMG_1.jpg", viewing?.name)
        assertEquals(MediaKind.Image, viewing?.kind)
        assertEquals(f, viewing?.external)
        assertEquals(false, viewing?.loading)
        assertEquals(File("/cache/incoming/IMG_1.jpg"), viewing?.file)
    }

    @Test
    fun askAboutClosesAndHandsTheFileToTheChat() = runTest(dispatcher) {
        val f = IncomingFile("content://x/1", "a.pdf")
        incoming.known[f.uri] = f
        vm.onIntent(ViewerIntent.OpenExternal(f.uri))
        advanceUntilIdle()
        vm.onIntent(ViewerIntent.AskAbout)
        assertNull(viewing)
        assertEquals(ViewerEffect.AskAbout(f), vm.effects.first())
    }

    @Test
    fun saveCopyKeepsACopyOnce() = runTest(dispatcher) {
        val f = IncomingFile("content://x/1", "a.pdf")
        incoming.known[f.uri] = f
        vm.onIntent(ViewerIntent.OpenExternal(f.uri))
        advanceUntilIdle()
        vm.onIntent(ViewerIntent.SaveCopy)
        assertEquals(true, viewing?.saving)
        advanceUntilIdle()
        assertEquals("From other apps/a.pdf", viewing?.savedTo)
        vm.onIntent(ViewerIntent.SaveCopy)
        advanceUntilIdle()
        assertEquals(1, incoming.copied.size)
    }
}
