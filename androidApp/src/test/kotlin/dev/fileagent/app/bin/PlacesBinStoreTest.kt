package dev.fileagent.app.bin

import dev.fileagent.agent.Plan
import dev.fileagent.agent.PlanExecutor
import dev.fileagent.agent.PlannedAction
import dev.fileagent.fs.AndroidFileSystem
import dev.fileagent.fs.PlacesFileSystem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PlacesBinStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    private val download by lazy { tmp.newFolder("Download") }
    private val phone by lazy { AndroidFileSystem(download) }
    private val store by lazy { PlacesBinStore { mapOf("Download" to phone) } }

    private fun file(path: String, text: String = "x") = File(download, path).apply {
        parentFile!!.mkdirs()
        writeText(text)
    }

    /** Deletes like the chat and Files do: through the plan executor, into the bin. */
    private fun delete(vararg paths: String, at: Long) {
        val fs = PlacesFileSystem(mapOf("Download" to phone))
        val r = PlanExecutor(fs).apply(Plan("r", "s", paths.map { PlannedAction.Delete("Download/$it", "dup") }), at)
        assertTrue(r.failures.toString(), r.failures.isEmpty())
    }

    @Test
    fun listsWhatTheChatDeletedWithWhereItCameFrom() {
        file("a (1).jpg", "aaaa")
        file("Photos/b.jpg")
        delete("a (1).jpg", "Photos/b.jpg", at = 1000)

        val items = store.list()

        assertEquals(listOf("Photos/b.jpg", "a (1).jpg"), items.map { it.originalPath }.sorted())
        val a = items.first { it.name == "a (1).jpg" }
        assertEquals(4L, a.sizeBytes)
        assertEquals(1000L, a.deletedAtMillis)
        assertEquals("Download/FileAgent Bin/1000/a (1).jpg", a.placePath)
        assertEquals("Download › Photos", items.first { it.name == "b.jpg" }.fromFolder)
    }

    @Test
    fun emptyingLeavesOutANasThatIsOff() {
        file("a.jpg")
        delete("a.jpg", at = 1000)
        // No such device, like a NAS that is switched off. (Windows shares files itself on 127.0.0.1.)
        val off = dev.fileagent.fs.SmbFileSystem("nas.invalid", "share", "", "")
        // Its files are still in its bin, so their Undo must stay.
        assertEquals(listOf("Download"), PlacesBin { mapOf("NAS" to off, "Download" to phone) }.empty())
        assertTrue(store.list().isEmpty())
    }

    @Test
    fun aNasThatNeverAnswersDoesNotHoldUpThePhoneBin() {
        file("a.jpg")
        delete("a.jpg", at = 1000)
        // A place whose every call hangs, like a NAS that is off.
        val stuck = java.lang.reflect.Proxy.newProxyInstance(
            javaClass.classLoader,
            arrayOf(dev.fileagent.fs.RootBackend::class.java),
        ) { _, _, _ -> Thread.sleep(60_000) } as dev.fileagent.fs.RootBackend
        val both = PlacesBinStore { mapOf("NAS" to stuck, "Download" to phone) }

        val started = System.currentTimeMillis()
        val items = both.list()

        assertEquals(listOf("a.jpg"), items.map { it.originalPath })
        assertTrue(System.currentTimeMillis() - started < PLACE_LIMIT_MS + 3_000)
    }

    @Test
    fun aPlaceThatFailsIsLeftOut() {
        file("a.jpg")
        delete("a.jpg", at = 1000)
        val broken = java.lang.reflect.Proxy.newProxyInstance(
            javaClass.classLoader,
            arrayOf(dev.fileagent.fs.RootBackend::class.java),
        ) { _, _, _ -> throw StackOverflowError() } as dev.fileagent.fs.RootBackend

        val items = PlacesBinStore { mapOf("NAS" to broken, "Download" to phone) }.list()

        assertEquals(listOf("a.jpg"), items.map { it.originalPath })
    }

    @Test
    fun putBackReturnsFilesAndTidiesTheBin() {
        file("Photos/b.jpg")
        delete("Photos/b.jpg", at = 1000)
        File(download, "Photos").delete() // the folder went away meanwhile

        val r = store.putBack(store.list())

        assertEquals(listOf("Download/Photos/b.jpg"), r.restored)
        assertTrue(File(download, "Photos/b.jpg").exists())
        assertTrue(store.list().isEmpty())
        assertFalse(File(download, "FileAgent Bin/1000").exists())
    }

    @Test
    fun putBackKeepsBothWhenTheNameIsTaken() {
        file("cv.pdf", "old")
        delete("cv.pdf", at = 1000)
        file("cv.pdf", "new")

        val r = store.putBack(store.list())

        assertEquals(listOf("Download/cv (2).pdf"), r.restored)
        assertEquals("new", File(download, "cv.pdf").readText())
        assertEquals("old", File(download, "cv (2).pdf").readText())
    }

    @Test
    fun deleteForGoodRemovesOnlyThePickedFiles() {
        file("a.jpg")
        file("b.jpg")
        delete("a.jpg", "b.jpg", at = 1000)
        val a = store.list().first { it.name == "a.jpg" }

        assertTrue(store.deleteForGood(listOf(a)).isEmpty())

        assertEquals(listOf("b.jpg"), store.list().map { it.name })
    }

    @Test
    fun aPlaceThatFailsDoesNotHideTheOthers() {
        file("a.jpg")
        delete("a.jpg", at = 1000)
        val broken = AndroidFileSystem(File(tmp.root, "missing"))
        val both = PlacesBinStore { mapOf("NAS" to broken, "Download" to phone) }

        assertEquals(listOf("a.jpg"), both.list().map { it.name })
    }
}
