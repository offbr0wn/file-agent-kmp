package dev.fileagent.app.backup

import android.util.Base64
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class CloudBackupSyncTest {
    private val app = RuntimeEnvironment.getApplication()
    private val key = ByteArray(32) { (it * 7).toByte() }

    /** A pretend backup server: a store of files with a size limit counted in files. */
    private inner class FakeServer(var maxFiles: Int = 100, var failPutAfter: Int = Int.MAX_VALUE, var failDeletes: Boolean = false) {
        val stored = linkedMapOf<String, ByteArray>()

        /** A file the server can't give out just now, and whether it refuses the list of files. */
        var notNow: String? = null
        var failList = false
        var puts = 0

        fun call(method: String, path: String, body: ByteArray?): Pair<Int, ByteArray> {
            val name = path.removePrefix("/v1/backup").removePrefix("/")
            return when {
                method == "GET" && name == "key" -> 200 to JSONObject().put("key", Base64.encodeToString(key, Base64.NO_WRAP)).toString().toByteArray()
                method == "GET" && name.isEmpty() -> 200 to JSONObject().put("can_upload", true).put("used", 0).put("quota", 0)
                    .put("files", JSONArray().apply { stored.keys.forEach { put(JSONObject().put("name", it)) } })
                    .toString().toByteArray()
                method == "DELETE" -> {
                    if (failDeletes) return 503 to "{\"error\":\"unavailable\"}".toByteArray()
                    stored.remove(name)
                    200 to "{\"ok\":true}".toByteArray()
                }
                method == "PUT" -> {
                    if (name == "manifest" && failList) return 503 to "{\"error\":\"unavailable\"}".toByteArray()
                    // A file too big to take: the files before it went up, the list can still go up.
                    if (name != "manifest" && ++puts > failPutAfter) return 413 to "{\"error\":\"too_big\"}".toByteArray()
                    if (name !in stored && stored.size >= maxFiles) return 413 to "{\"error\":\"quota\"}".toByteArray()
                    stored[name] = body!!
                    200 to "{}".toByteArray()
                }
                method == "GET" && name == notNow -> 503 to ByteArray(0)
                method == "GET" -> stored[name]?.let { 200 to it } ?: (404 to ByteArray(0))
                else -> 400 to ByteArray(0)
            }
        }

        /** The chat files a restore would bring back. */
        fun manifestPaths(): Set<String> {
            val plain = Crypto.open(sub("files"), stored.getValue("manifest"), "manifest")
            val files = JSONObject(String(plain)).getJSONArray("files")
            return (0 until files.length()).map { files.getJSONObject(it).getString("path") }.toSet()
        }

        fun has(path: String) = name(path) in stored
    }

    private fun sub(purpose: String): ByteArray = Mac.getInstance("HmacSHA256").run {
        init(SecretKeySpec(key, "HmacSHA256"))
        doFinal("file-agent-backup:$purpose".toByteArray())
    }

    private fun name(path: String): String = Mac.getInstance("HmacSHA256").run {
        init(SecretKeySpec(sub("names"), "HmacSHA256"))
        doFinal(path.toByteArray()).joinToString("") { "%02x".format(it) }
    }

    private fun chat(id: String) = File(app.filesDir, "chats/$id.json").apply {
        parentFile!!.mkdirs()
        writeText("{\"id\":\"$id\"}")
    }

    @Before
    fun clean() {
        File(app.filesDir, "chats").deleteRecursively()
        app.getSharedPreferences("cloud_backup", 0).edit().clear().commit()
    }

    /**
     * With the backup full, deleting chats on the phone must make room. The deleted chats used to be
     * removed only after every upload, and the first upload that didn't fit stopped the sync first,
     * so the backup stayed full for good.
     */
    @Test
    fun deletingChatsMakesRoomWhenTheBackupIsFull() = runBlocking {
        val server = FakeServer(maxFiles = 3) // two chats and the list of files
        val backup = CloudBackup(app, { "token" }, server::call)
        val old = chat("old")
        chat("kept")
        backup.turnOn()
        assertEquals(setOf("chats/old.json", "chats/kept.json"), server.manifestPaths())

        old.delete()
        chat("new")
        backup.sync(manual = true)

        assertEquals(false, server.has("chats/old.json"))
        assertEquals(true, server.has("chats/new.json"))
        assertEquals(setOf("chats/kept.json", "chats/new.json"), server.manifestPaths())
        assertEquals("Backed up 1 new file.", backup.state.value.note)
    }

    /**
     * A sync cut off part way still lists the files that did go up, so a restore brings them back.
     * Before, the list was only written at the end, and the next sync saw those files as done and
     * never wrote it either.
     */
    @Test
    fun filesSentBeforeAFailureAreInTheRestoreList() = runBlocking {
        val server = FakeServer()
        val backup = CloudBackup(app, { "token" }, server::call)
        chat("first")
        backup.turnOn()

        chat("a")
        chat("b")
        server.failPutAfter = server.puts + 1 // the next file goes up, the one after fails
        backup.sync(manual = true)
        val sentBeforeFailure = setOf("chats/a.json", "chats/b.json").filter(server::has)
        assertEquals(1, sentBeforeFailure.size)
        assertEquals(setOf("chats/first.json") + sentBeforeFailure, server.manifestPaths())

        server.failPutAfter = Int.MAX_VALUE
        backup.sync(manual = true)
        assertEquals(setOf("chats/first.json", "chats/a.json", "chats/b.json"), server.manifestPaths())
    }

    /**
     * Turning backup off with "Delete cloud copy" said "Cloud backup deleted." and switched backup
     * off even when the server refused every delete, so the files stayed in the cloud unseen.
     */
    @Test
    fun deleteCloudCopyThatFailsLeavesBackupOnAndSaysSo() = runBlocking {
        val server = FakeServer()
        val backup = CloudBackup(app, { "token" }, server::call)
        chat("a")
        backup.turnOn()
        val before = server.stored.keys.toSet()

        server.failDeletes = true
        backup.turnOff(deleteCloud = true)

        assertEquals(before, server.stored.keys)
        assertEquals(true, backup.state.value.on)
        assertEquals(BackupNotes.NOT_DELETED, backup.state.value.note)
        assertEquals(false, backup.state.value.noteGood)
        assertEquals(null, backup.state.value.task)
    }

    @Test
    fun deleteCloudCopyRemovesEverythingAndTurnsOff() = runBlocking {
        val server = FakeServer()
        val backup = CloudBackup(app, { "token" }, server::call)
        chat("a")
        backup.turnOn()

        backup.turnOff(deleteCloud = true)

        assertEquals(emptySet<String>(), server.stored.keys)
        assertEquals(false, backup.state.value.on)
        assertEquals("Cloud backup deleted.", backup.state.value.note)
    }

    /** The same account on another phone: nothing on it yet. */
    private fun newPhone(server: FakeServer): CloudBackup {
        clean()
        return CloudBackup(app, { "token" }, server::call)
    }

    /**
     * Turning backup on, on a phone the old chats were never brought back to, wrote a list with only
     * that phone's chats. The old ones were still in the cloud, but no restore could find them again.
     */
    @Test
    fun turningBackupOnOnANewPhoneKeepsTheOldChatsInTheRestoreList() = runBlocking {
        val server = FakeServer()
        chat("old")
        CloudBackup(app, { "token" }, server::call).turnOn()

        val backup = newPhone(server)
        chat("new")
        backup.turnOn()

        assertEquals(setOf("chats/old.json", "chats/new.json"), server.manifestPaths())
        assertEquals(1, backup.restore())
        assertEquals("{\"id\":\"old\"}", File(app.filesDir, "chats/old.json").readText())
    }

    /** A chat the server couldn't give out during a restore stays listed, so restoring again brings it. */
    @Test
    fun aChatMissedByARestoreCanStillBeRestoredLater() = runBlocking {
        val server = FakeServer()
        chat("a")
        chat("b")
        CloudBackup(app, { "token" }, server::call).turnOn()

        val backup = newPhone(server)
        server.notNow = name("chats/b.json")
        assertEquals(1, backup.restore())
        chat("c")
        backup.sync()
        server.notNow = null

        assertEquals(setOf("chats/a.json", "chats/b.json", "chats/c.json"), server.manifestPaths())
        assertEquals(1, backup.restore())
        assertEquals(true, File(app.filesDir, "chats/b.json").exists())
    }

    /** Every chat failed to come down, and the card said "Up to date." as if there was nothing to bring back. */
    @Test
    fun aRestoreThatMissedChatsSaysSo() = runBlocking {
        val server = FakeServer()
        chat("a")
        CloudBackup(app, { "token" }, server::call).turnOn()

        val backup = newPhone(server)
        server.notNow = name("chats/a.json")
        assertEquals(0, backup.restore())
        assertEquals(BackupNotes.restored(0, missed = 1), backup.state.value.note)
        assertEquals(false, backup.state.value.noteGood)

        server.notNow = null
        assertEquals(1, backup.restore())
        assertEquals("Restored 1 file.", backup.state.value.note)
        assertEquals(true, backup.state.value.noteGood)
    }

    /** One chat that can't be opened stopped the restore there, and the chats after it never came back. */
    @Test
    fun oneBrokenChatDoesNotHoldBackTheOthers() = runBlocking {
        val server = FakeServer()
        listOf("a", "b", "c").forEach(::chat)
        CloudBackup(app, { "token" }, server::call).turnOn()

        listOf("a", "b", "c").forEach { broken ->
            val backup = newPhone(server)
            val whole = server.stored.getValue(name("chats/$broken.json"))
            server.stored[name("chats/$broken.json")] = whole.copyOf(whole.size - 1)
            assertEquals(2, backup.restore())
            assertEquals(false, backup.state.value.noteGood)
            server.stored[name("chats/$broken.json")] = whole
        }
    }

    /** The connection drops part way: the chats that did come back are shown, and the rest can follow. */
    @Test
    fun aRestoreCutOffPartWayKeepsWhatCameBack() = runBlocking {
        val server = FakeServer()
        listOf("a", "b", "c").forEach(::chat)
        CloudBackup(app, { "token" }, server::call).turnOn()

        clean()
        var left = 1
        var online = false
        val backup = CloudBackup(app, { "token" }, { method, path, body ->
            val file = method == "GET" && path.length > 60
            if (file && !online && left-- <= 0) throw java.io.IOException("offline")
            server.call(method, path, body)
        })
        assertEquals(1, backup.restore())
        assertEquals(BackupNotes.restored(1, missed = 2), backup.state.value.note)

        online = true
        assertEquals(2, backup.restore())
        assertEquals("Restored 2 files.", backup.state.value.note)
    }

    /** The files went up but the list didn't: the next sync sends the list, though no chat changed since. */
    @Test
    fun aListThatDidNotGoUpIsSentNextTime() = runBlocking {
        val server = FakeServer()
        val backup = CloudBackup(app, { "token" }, server::call)
        chat("a")
        backup.turnOn()

        chat("b")
        server.failList = true
        backup.sync()
        assertEquals(setOf("chats/a.json"), server.manifestPaths())

        server.failList = false
        backup.sync()
        assertEquals(setOf("chats/a.json", "chats/b.json"), server.manifestPaths())
    }

    /** Chats deleted on this phone leave the list, even when the list itself only goes up on the next try. */
    @Test
    fun deletedChatsStayOutOfTheList() = runBlocking {
        val server = FakeServer()
        val backup = CloudBackup(app, { "token" }, server::call)
        val gone = chat("gone")
        chat("kept")
        backup.turnOn()

        gone.delete()
        server.failList = true
        backup.sync()
        server.failList = false
        backup.sync()

        assertEquals(setOf("chats/kept.json"), server.manifestPaths())
    }

    /** A phone that fills up during a restore keeps the chat it had, whole, and the cloud copy stays as it is. */
    @Test
    fun aRestoreWithNoRoomLeavesTheChatsHereWhole() = runBlocking {
        val server = FakeServer()
        listOf("a", "b").forEach(::chat)
        CloudBackup(app, { "token" }, server::call).turnOn()

        val backup = newPhone(server)
        val old = chat("a").apply {
            writeText("old")
            setLastModified(1_000)
        }
        // Something in the way of the new file stands in for a full phone.
        val inTheWay = File(app.filesDir, "restore.new/x").apply { mkdirs() }
        assertEquals(0, backup.restore())
        assertEquals(BackupNotes.restored(0, missed = 2), backup.state.value.note)
        assertEquals("old", old.readText())
        assertEquals(listOf("a.json"), old.parentFile!!.list()!!.toList())

        inTheWay.parentFile!!.deleteRecursively()
        assertEquals(2, backup.restore())
        assertEquals("{\"id\":\"a\"}", old.readText())
    }
}
