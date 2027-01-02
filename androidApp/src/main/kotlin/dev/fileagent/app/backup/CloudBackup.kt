package dev.fileagent.app.backup

import dev.fileagent.app.account.HostedAccount
import dev.fileagent.app.data.Vault
import dev.fileagent.app.data.writeWhole
import android.content.Context
import android.util.Base64
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** What the backup screen shows. */
/** What cloud backup is doing right now, so the button that started it can show a spinner. */
enum class BackupTask { TurnOn, Sync, Restore, TurnOff }

data class BackupState(
    val on: Boolean = false,
    /** Null when idle. */
    val task: BackupTask? = null,
    val lastSync: Long = 0,
    val used: Long = 0,
    val quota: Long = 0,
    val note: String? = null,
    /** [note] reports a success (shown with a green tick), not a problem. */
    val noteGood: Boolean = false,
    /**
     * The server won't take new files because this account has no Plus (it ended, or backup was
     * turned on before the Plus gate). What's in the cloud stays and can still be restored or deleted.
     */
    val paused: Boolean = false,
) {
    val busy: Boolean get() = task != null
}

/**
 * Encrypted cloud backup of chats and the pictures sent in them. Needs Sign in with Google.
 *
 * Every file is encrypted on the phone (AES-256-GCM) before upload, and file names are a keyed
 * hash. The backup key belongs to the Google-linked account: the server keeps it locked with a
 * master key and gives it to the account's signed-in phones, so signing in on a new phone is all
 * a restore needs.
 *
 * Runs only while the app is open: after a chat changes and when the app opens. Never in the
 * background.
 */
class CloudBackup internal constructor(
    context: Context,
    /** The account's sign-in token for the server. */
    private val token: () -> String,
    /** Sends one request to the server: method, path, body. Gives back the status code and body. */
    private val http: (String, String, ByteArray?) -> Pair<Int, ByteArray>,
) {
    constructor(context: Context, hosted: HostedAccount) : this(context, { hosted.token }, { m, p, b -> serverCall(hosted.token, m, p, b) })

    private val prefs = context.getSharedPreferences("cloud_backup", Context.MODE_PRIVATE)
    private val files = context.filesDir
    private val lock = Mutex()
    private val _state = MutableStateFlow(BackupState(on = prefs.getBoolean(ON, false), lastSync = prefs.getLong(LAST, 0), paused = prefs.getBoolean(PAUSED, false)),
    )
    val state: StateFlow<BackupState> = _state

    /** Turns backup on and uploads. The account must be signed in with Google. */
    suspend fun turnOn() {
        _state.update { it.copy(task = BackupTask.TurnOn, note = null) }
        if (fetchKey() == null) {
            _state.update { it.copy(task = null) }
            return
        }
        prefs.edit().putBoolean(ON, true).apply()
        _state.update { it.copy(on = true, task = null) }
        sync()
    }

    /**
     * Stops backing up. With [deleteCloud], also removes everything already uploaded. If the cloud
     * copy can't all be removed (no connection, signed out), nothing changes and the note says so,
     * so the person never reads "deleted" while their files are still in the cloud.
     */
    suspend fun turnOff(deleteCloud: Boolean) = lock.withLock {
        _state.update { it.copy(task = BackupTask.TurnOff, note = null) }
        if (deleteCloud && !withContext(Dispatchers.IO) { deleteAll() }) {
            _state.update { it.copy(task = null, note = BackupNotes.NOT_DELETED, noteGood = false) }
            return@withLock
        }
        prefs.edit().putBoolean(ON, false).remove(DONE).remove(PAUSED).remove(LIST_DUE).apply()
        _state.update { it.copy(on = false, paused = false, task = null, note = if (deleteCloud) "Cloud backup deleted." else null, noteGood = deleteCloud) }
    }

    /**
     * Uploads what changed since last time. Safe to call often; does nothing when off.
     * [manual]: the person tapped Back up now, so always say how it went, even when nothing changed.
     */
    suspend fun sync(manual: Boolean = false) {
        if (!prefs.getBoolean(ON, false)) return
        if (token().isBlank()) {
            if (manual) note("Sign in again in Settings, Account.")
            return
        }
        // A phone that lost its saved key (new screen lock, cleared Keystore) gets it again from the server.
        // Tapped by hand: the button spins from the tap, even while the key is fetched.
        if (manual) _state.update { it.copy(task = it.task ?: BackupTask.Sync, note = null) }
        val key = (if (manual) fetchKey() else backupKey())
        if (key == null || !lock.tryLock()) {
            if (manual && !lock.isLocked) _state.update { if (it.task == BackupTask.Sync) it.copy(task = null) else it }
            return
        }
        _state.update { it.copy(task = BackupTask.Sync) }
        try {
            val result = withContext(Dispatchers.IO) { upload(key) }
            if (result.paused) {
                // No Plus: nothing was sent or removed, so "Last backup" stays where it was.
                _state.update { it.copy(note = if (manual) BackupNotes.PAUSED else null, noteGood = false) }
                return
            }
            // "Last backup" is when the cloud copy last changed, not when the app last checked:
            // checks run every time the app opens, which kept it at "0 minutes ago".
            val last = BackupNotes.lastBackupAfterSync(prefs.getLong(LAST, 0), result.changed, System.currentTimeMillis())
            prefs.edit().putLong(LAST, last).apply()
            _state.update { it.copy(lastSync = last, note = if (manual) BackupNotes.backedUp(result.sent) else null, noteGood = manual) }
        } catch (e: BackupError) {
            _state.update { it.copy(note = e.message, noteGood = false) }
        } catch (e: java.io.IOException) {
            _state.update { it.copy(note = "Backup paused: no connection. It will try again.", noteGood = false) }
        } catch (e: CancellationException) {
            // Stopped because the screen or app moved on, not a failure: no note, no crash report.
            throw e
        } catch (e: Exception) {
            report(e)
            _state.update { it.copy(note = "Backup hit a problem. It will try again.", noteGood = false) }
        } finally {
            _state.update { it.copy(task = null) }
            lock.unlock()
        }
    }

    /**
     * Brings chats back from the cloud after signing in on this phone. Returns how many files came
     * back, or null if there was nothing to restore. Backup is switched on only if one exists.
     * [quiet]: used right after sign-in, so an account without a backup shows no message.
     */
    suspend fun restore(quiet: Boolean = false): Int? = lock.withLock {
        // After sign-in ([quiet]) the restore runs unseen; tapped by hand, its button spins.
        if (!quiet) _state.update { it.copy(task = BackupTask.Restore, note = null) }
        try {
            // The list says how much is stored and whether this account may add more (Plus).
            val info =
                withContext(Dispatchers.IO) {
                    runCatching { call("GET", "/v1/backup").let { (code, text) -> if (code == 200) JSONObject(text) else null } }.getOrNull()
                }
            // Accounts that never backed up have nothing on the server: don't ask for a key.
            if (quiet && (info?.optLong("used") ?: 0L) == 0L) return null
            val key = fetchKey() ?: return null
            _state.update { it.copy(task = BackupTask.Restore) }
            val back = withContext(Dispatchers.IO) { download(key) }
            prefs.edit().putBoolean(ON, true).apply()
            // Restoring is free, but a free account only gets its old copy back: show it as paused, not On.
            if (info != null) setPaused(!info.optBoolean("can_upload", true))
            _state.update { it.copy(on = true, note = BackupNotes.restored(back.files, back.missed), noteGood = back.missed == 0) }
            back.files
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val text = when (e) {
                is BackupError -> e.message
                is java.io.IOException -> "Couldn't restore. Check your connection."
                else -> {
                    report(e)
                    "Couldn't open your backup. Try again, or sign out and back in."
                }
            }
            if (!quiet) _state.update { it.copy(note = text, noteGood = false) }
            null
        } finally {
            _state.update { it.copy(task = null) }
        }
    }

    /** Forgets backup settings on this phone (after "Delete my data"). */
    fun forget() {
        prefs.edit().clear().apply()
        sessionKey = null
        _state.value = BackupState()
    }

    /** Removes every file of this account from the cloud. True only once the server let them all go. */
    private fun deleteAll(): Boolean = runCatching {
        val (code, text) = call("GET", "/v1/backup")
        if (code != 200) return@runCatching false
        val list = JSONObject(text).getJSONArray("files")
        (0 until list.length()).map { list.getJSONObject(it).getString("name") }.all { name ->
            val gone = call("DELETE", "/v1/backup/$name").first
            gone in 200..299 || gone == 404
        }
    }.getOrDefault(false)

    // ---- upload and download ----------------------------------------------------------------

    private fun localFiles(): Map<String, File> = listOf("chats", "chat-images").flatMap { dir ->
        File(files, dir).listFiles().orEmpty().filter { it.isFile }.map { "$dir/${it.name}" to it }
    }.toMap()

    /** How a sync went: files sent, and whether anything in the cloud changed (sent or removed). */
    private class Uploaded(val sent: Int, val changed: Boolean, val paused: Boolean = false)

    private fun upload(key: ByteArray): Uploaded {
        // Ask first whether this account may add files (Plus). Without it, send and remove nothing:
        // the cloud copy is kept as it is, ready to restore, until Plus comes back.
        val (code, text) = call("GET", "/v1/backup")
        if (code == 401) throw BackupError("Sign in again in Settings, Account.")
        var inCloud: Set<String>? = null
        if (code == 200) {
            val o = JSONObject(text)
            inCloud = o.optJSONArray("files")?.let { a -> (0 until a.length()).map { a.getJSONObject(it).getString("name") }.toSet() }
            val canUpload = o.optBoolean("can_upload", true)
            setPaused(!canUpload)
            _state.update { it.copy(used = o.optLong("used"), quota = o.optLong("quota")) }
            if (!canUpload) return Uploaded(0, false, paused = true)
        }
        val local = localFiles()
        val done = doneMap()
        var changed = false
        var sent = 0
        // Remove deleted chats first: when the backup is full, that is what makes room. Removing
        // them after the uploads never happened, because the first upload that didn't fit stopped
        // the sync, so deleting chats on the phone never freed space in the cloud.
        val deleted = done.keys - local.keys
        for (path in deleted) {
            val gone = runCatching { call("DELETE", "/v1/backup/" + name(key, path)).first }.getOrNull()
            // Forget it only once the server has let it go, so a failed delete is tried again.
            if (gone == null || (gone !in 200..299 && gone != 404)) continue
            done.remove(path)
            changed = true
            listDue(true)
            saveDone(done)
        }
        try {
            for ((path, f) in local) {
                val stamp = "${f.length()}:${f.lastModified()}"
                if (done[path] == stamp) continue
                put(name(key, path), seal(key, f.readBytes(), name(key, path)))
                done[path] = stamp
                changed = true
                listDue(true)
                sent++
                saveDone(done) // so a cut-off sync carries on where it stopped
            }
        } catch (e: Exception) {
            // Some files went up before this one failed. Without a new list of what's in the
            // cloud, a restore never brings them back: the next sync sees them as done and,
            // with nothing else changed, never writes the list either.
            if (changed) runCatching { putManifest(key, local, done, deleted, inCloud) }
            throw e
        }
        // Also when an earlier sync sent files but its list didn't get through.
        if (changed || prefs.getLong(LAST, 0) == 0L || prefs.getBoolean(LIST_DUE, false)) {
            putManifest(key, local, done, deleted, inCloud)
            saveDone(done)
        }
        runCatching {
            val o = JSONObject(call("GET", "/v1/backup").second)
            _state.update { it.copy(used = o.optLong("used"), quota = o.optLong("quota")) }
        }
        return Uploaded(sent, changed)
    }

    /**
     * The list a restore reads: every chat file that is in the cloud now. That includes files this
     * phone never had, such as chats from an old phone that weren't brought back here yet: left out,
     * no restore could find them again. [deleted] were removed on this phone, so they do go.
     * [inCloud] are the stored names, when known, to drop entries whose file is gone.
     */
    private fun putManifest(key: ByteArray, local: Map<String, File>, done: Map<String, String>, deleted: Set<String>, inCloud: Set<String>?) {
        val list = JSONArray()
        val here = local.filterKeys { it in done }
        here.forEach { (path, f) -> list.put(JSONObject().put("path", path).put("mtime", f.lastModified())) }
        listed(key).forEach { e ->
            val path = e.optString("path")
            if (path !in here && path !in deleted && (inCloud == null || name(key, path) in inCloud)) list.put(e)
        }
        put("manifest", seal(key, JSONObject().put("v", 1).put("files", list).toString().toByteArray(), "manifest"))
        listDue(false)
    }

    /** What the list in the cloud holds now. Fails if it can't be fetched, so it is never replaced unseen. */
    private fun listed(key: ByteArray): List<JSONObject> {
        val (code, body) = callBytes("GET", "/v1/backup/manifest")
        if (code == 404) return emptyList()
        if (code != 200) throw BackupError(SERVER_PROBLEM)
        // A list that can't be opened is no use to a restore either: a new one takes its place.
        return runCatching {
            val files = JSONObject(String(open(key, body, "manifest"))).getJSONArray("files")
            (0 until files.length()).map { files.getJSONObject(it) }
        }.getOrDefault(emptyList())
    }

    /** How a restore went: files brought back, and files still in the cloud that could not be this time. */
    private class Restored(val files: Int, val missed: Int)

    private fun download(key: ByteArray): Restored {
        val (code, body) = callBytes("GET", "/v1/backup/manifest")
        if (code == 404) throw BackupError("There's no cloud backup for this account yet.")
        if (code != 200) throw BackupError("Couldn't reach your backup.")
        val manifest = JSONObject(String(open(key, body, "manifest")))
        val list = manifest.getJSONArray("files")
        val done = doneMap()
        var n = 0
        var missed = 0
        var offline: java.io.IOException? = null
        for (i in 0 until list.length()) {
            val e = list.getJSONObject(i)
            val path = e.getString("path")
            if (!(path.startsWith("chats/") || path.startsWith("chat-images/")) || ".." in path) continue
            val target = File(files, path)
            if (target.exists() && target.lastModified() >= e.optLong("mtime")) continue
            // The connection went: count the rest without waiting for each one to time out.
            if (offline != null) {
                missed++
                continue
            }
            val (c, enc) = try {
                callBytes("GET", "/v1/backup/" + name(key, path))
            } catch (e: java.io.IOException) {
                offline = e
                missed++
                continue
            }
            if (c == 404) continue // no longer in the cloud, so trying again won't bring it
            // One file that can't be opened must not keep the ones after it from coming back.
            val plain = if (c == 200) runCatching { open(key, enc, name(key, path)) }.getOrNull() else null
            if (plain == null) {
                missed++
                continue
            }
            target.parentFile?.mkdirs()
            // Saved whole or not at all: half a chat would look newer than the one in the cloud, so no restore
            // would fix it, and the next backup would send it up over the good one. It is written outside the
            // chat folders first, because everything in them is backed up.
            try {
                target.writeWhole(plain, File(files, "restore.new"))
            } catch (e: java.io.IOException) { // no room left on the phone
                missed++
                continue
            }
            target.setLastModified(e.optLong("mtime"))
            done[path] = "${target.length()}:${target.lastModified()}"
            n++
        }
        saveDone(done)
        if (n == 0) offline?.let { throw it }
        return Restored(n, missed)
    }

    private fun put(name: String, bytes: ByteArray) {
        val (code, text) = call("PUT", "/v1/backup/$name", bytes)
        when (code) {
            200 -> Unit
            402 -> {
                setPaused(true)
                throw BackupError(BackupNotes.PAUSED)
            }
            413 -> throw BackupError(if ("quota" in text) "Your cloud backup is full." else "A file was too big to back up.")
            401 -> throw BackupError("Sign in again in Settings, Account.")
            403 -> throw BackupError("Sign in with Google to use cloud backup.")
            else -> throw BackupError(SERVER_PROBLEM)
        }
    }

    // ---- crypto ------------------------------------------------------------------------------

    /** Opaque file name: a keyed hash of the path, so the server learns nothing from names. */
    private fun name(key: ByteArray, path: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(sub(key, "names"), "HmacSHA256"))
        return mac.doFinal(path.toByteArray()).joinToString("") { "%02x".format(it) }
    }

    private fun seal(key: ByteArray, plain: ByteArray, name: String): ByteArray = Crypto.seal(sub(key, "files"), plain, name)
    private fun open(key: ByteArray, sealed: ByteArray, name: String): ByteArray = Crypto.open(sub(key, "files"), sealed, name)

    /** Separate keys for names and contents, both made from the one backup key. */
    private fun sub(key: ByteArray, purpose: String): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal("file-agent-backup:$purpose".toByteArray())
    }

    // ---- small helpers -----------------------------------------------------------------------

    /** The account's backup key: from this phone's locked copy, else from the server. */
    private suspend fun fetchKey(): ByteArray? {
        backupKey()?.let { return it }
        return withContext(Dispatchers.IO) {
            runCatching {
                val (code, text) = call("GET", "/v1/backup/key")
                when (code) {
                    200 -> JSONObject(text).getString("key").also { k ->
                        // Saved only if it can be locked; otherwise kept in memory until the app closes.
                        Vault.seal(k)?.let { prefs.edit().putString(KEY, it).apply() }
                    }.let(::b64d).also { sessionKey = it }
                    403 -> {
                        note("Sign in with Google to use cloud backup.")
                        null
                    }
                    503 -> {
                        note("Cloud backup isn't switched on yet. Try again later.")
                        null
                    }
                    else -> {
                        note("Couldn't reach your backup. Try again.")
                        null
                    }
                }
            }.getOrElse {
                note("Couldn't reach your backup. Check your connection.")
                null
            }
        }
    }

    private fun backupKey(): ByteArray? = prefs.getString(KEY, null)?.let { Vault.open(it) }?.takeIf { it.isNotBlank() }?.let(::b64d)
        ?: sessionKey

    /** The backup key when this phone couldn't lock it for saving. Never written to disk. */
    @Volatile private var sessionKey: ByteArray? = null

    private fun doneMap(): MutableMap<String, String> = runCatching {
        val o = JSONObject(prefs.getString(DONE, "{}") ?: "{}")
        o.keys().asSequence().associateWith { o.getString(it) }.toMutableMap()
    }.getOrDefault(mutableMapOf())

    private fun saveDone(m: Map<String, String>) = prefs.edit().putString(DONE, JSONObject(m).toString()).apply()

    /** Files in the cloud changed and the list a restore reads doesn't say so yet. */
    private fun listDue(due: Boolean) = prefs.edit().putBoolean(LIST_DUE, due).apply()

    private fun setPaused(paused: Boolean) {
        prefs.edit().putBoolean(PAUSED, paused).apply()
        _state.update { it.copy(paused = paused) }
    }

    private fun note(text: String) = _state.update { it.copy(note = text, noteGood = false) }

    /** Sends an unexpected backup failure to crash reports, so it can be fixed. Never the file names. */
    private fun report(e: Exception) {
        if (e is CancellationException) return
        runCatching { io.sentry.Sentry.captureException(e) }
    }

    private fun call(method: String, path: String, body: ByteArray? = null): Pair<Int, String> =
        callBytes(method, path, body).let { it.first to String(it.second) }

    private fun callBytes(method: String, path: String, body: ByteArray? = null): Pair<Int, ByteArray> = http(method, path, body)

    private class BackupError(message: String) : Exception(message)

    companion object {
        private const val ON = "on"
        private const val KEY = "key"
        private const val DONE = "done"
        private const val LAST = "last"
        private const val PAUSED = "paused"
        private const val LIST_DUE = "list_due"
        private const val SERVER_PROBLEM = "Backup paused: server problem. It will try again."

        private fun b64d(s: String) = Base64.decode(s, Base64.NO_WRAP)

        private fun serverCall(token: String, method: String, path: String, body: ByteArray?): Pair<Int, ByteArray> {
            val c = URL(HostedAccount.SERVER + path).openConnection() as HttpURLConnection
            try {
                c.requestMethod = method
                c.connectTimeout = 15_000
                c.readTimeout = 60_000
                c.setRequestProperty("authorization", "Bearer $token")
                if (body != null) {
                    c.doOutput = true
                    c.setRequestProperty("content-type", "application/octet-stream")
                    c.setFixedLengthStreamingMode(body.size)
                    c.outputStream.use { it.write(body) }
                }
                val code = c.responseCode
                val bytes = (if (code < 400) c.inputStream else c.errorStream)?.use { it.readBytes() } ?: ByteArray(0)
                return code to bytes
            } finally {
                c.disconnect()
            }
        }
    }
}

/** What the backup card says after Back up now. */
object BackupNotes {
    const val PAUSED = "Backup is paused without Plus. Your cloud copy is kept."

    /** Delete cloud copy didn't get through: backup stays as it was. */
    const val NOT_DELETED = "Couldn't delete your cloud backup. Check your connection and try again."

    fun backedUp(sent: Int): String = when (sent) {
        0 -> "All backed up. Nothing new to send."
        1 -> "Backed up 1 new file."
        else -> "Backed up $sent new files."
    }

    /** How a restore went. [missed] files are still in the cloud, but could not be brought back this time. */
    fun restored(files: Int, missed: Int): String {
        fun count(n: Int) = if (n == 1) "1 file" else "${"%,d".format(n)} files"
        return when {
            missed == 0 && files == 0 -> "Up to date."
            missed == 0 -> "Restored ${count(files)}."
            files == 0 -> "Couldn't restore ${count(missed)}. Try again."
            else -> "Restored ${count(files)}. ${count(missed)} didn't come back, so try again."
        }
    }

    /** The new "Last backup" time after a sync: moves only when the cloud copy changed, or on the first one. */
    fun lastBackupAfterSync(previous: Long, changed: Boolean, now: Long): Long = if (changed || previous == 0L) now else previous

    /** "Last backup: just now" rather than "0 minutes ago". [relative] is the phone's own wording. */
    fun lastBackup(at: Long, now: Long, relative: () -> String): String = if (now - at in 0 until 60_000) "just now" else relative()
}

/**
 * The file encryption, kept apart so it can be tested on a computer.
 * Format: "FAB1" + 12-byte nonce + AES-256-GCM ciphertext and tag.
 * The file's name is bound in as extra data, so the server can't swap two files around.
 */
object Crypto {
    private val MAGIC = "FAB1".toByteArray()

    fun seal(key: ByteArray, plain: ByteArray, name: String): ByteArray {
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        c.updateAAD(name.toByteArray())
        return MAGIC + iv + c.doFinal(plain)
    }

    fun open(key: ByteArray, sealed: ByteArray, name: String): ByteArray {
        require(sealed.size > 16 + 12 + 4 && sealed.copyOfRange(0, 4).contentEquals(MAGIC)) { "Not a File Agent backup file" }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, sealed, 4, 12))
        c.updateAAD(name.toByteArray())
        return c.doFinal(sealed, 16, sealed.size - 16)
    }
}
