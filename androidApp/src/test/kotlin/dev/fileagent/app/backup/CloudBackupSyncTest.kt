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
                    // A file too big to take: the files before it went up, the list can still go up.
                    if (name != "manifest" && ++puts > failPutAfter) return 413 to "{\"error\":\"too_big\"}".toByteArray()
                    if (name !in stored && stored.size >= maxFiles) return 413 to "{\"error\":\"quota\"}".toByteArray()
                    stored[name] = body!!
                    200 to "{}".toByteArray()
                }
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
}
