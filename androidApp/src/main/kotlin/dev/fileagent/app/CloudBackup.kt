package dev.fileagent.app

import android.app.Activity
import android.content.Context
import android.util.Base64
import androidx.credentials.CreatePasswordRequest
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetPasswordOption
import androidx.credentials.PasswordCredential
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
data class BackupState(
    val on: Boolean = false,
    val busy: Boolean = false,
    val lastSync: Long = 0,
    val used: Long = 0,
    val quota: Long = 0,
    /** False when the backup key couldn't be saved to Google Password Manager. */
    val keySaved: Boolean = true,
    val note: String? = null,
)

/**
 * Encrypted cloud backup of chats and the pictures sent in them.
 *
 * Privacy: every file is encrypted on the phone (AES-256-GCM) with a backup key that never leaves
 * the phone, except into the user's own Google Password Manager. File names are a keyed hash, so
 * the server sees only random-looking names and bytes. The server knows which account a file
 * belongs to (by the account key) but not what is in it or who the account is.
 *
 * Runs only while the app is open: after a chat changes and when the app opens. Never in the
 * background.
 */
class CloudBackup(context: Context, private val hosted: HostedAccount) {
    private val prefs = context.getSharedPreferences("cloud_backup", Context.MODE_PRIVATE)
    private val files = context.filesDir
    private val lock = Mutex()
    private val _state = MutableStateFlow(BackupState(on = prefs.getBoolean(ON, false), lastSync = prefs.getLong(LAST, 0), keySaved = prefs.getBoolean(SAVED, true)))
    val state: StateFlow<BackupState> = _state

    /** Turns backup on: makes a backup key, saves it to Google Password Manager, uploads. */
    suspend fun turnOn(activity: Activity) {
        val token = runCatching { hosted.ensure() }.getOrElse { return note(it.message ?: "Can't reach File Agent AI") }
        if (backupKey() == null) prefs.edit().putString(KEY, Vault.seal(b64(random(32)))).apply()
        val saved = saveToPasswordManager(activity, token)
        prefs.edit().putBoolean(ON, true).putBoolean(SAVED, saved).apply()
        _state.update { it.copy(on = true, keySaved = saved, note = if (saved) null else "Backup key not saved. Save it so you can restore on a new phone.") }
        sync()
    }

    /** Tries again to save the backup key, if the user skipped it the first time. */
    suspend fun saveKey(activity: Activity) {
        val saved = saveToPasswordManager(activity, hosted.token)
        prefs.edit().putBoolean(SAVED, saved).apply()
        _state.update { it.copy(keySaved = saved, note = if (saved) "Backup key saved." else it.note) }
    }

    /** Stops backing up. With [deleteCloud], also removes everything already uploaded. */
    suspend fun turnOff(deleteCloud: Boolean) = lock.withLock {
        if (deleteCloud) withContext(Dispatchers.IO) {
            runCatching {
                val list = JSONObject(call("GET", "/v1/backup").second).getJSONArray("files")
                for (i in 0 until list.length()) call("DELETE", "/v1/backup/" + list.getJSONObject(i).getString("name"))
            }
        }
        prefs.edit().putBoolean(ON, false).remove(DONE).apply()
        _state.update { it.copy(on = false, note = if (deleteCloud) "Cloud backup deleted." else null) }
    }

    /** Uploads what changed since last time. Safe to call often; does nothing when off. */
    suspend fun sync() {
        if (!prefs.getBoolean(ON, false) || hosted.token.isBlank()) return
        val key = backupKey() ?: return
        if (!lock.tryLock()) return
        _state.update { it.copy(busy = true) }
        try {
            withContext(Dispatchers.IO) { upload(key) }
            prefs.edit().putLong(LAST, System.currentTimeMillis()).apply()
            _state.update { it.copy(lastSync = System.currentTimeMillis(), note = null) }
        } catch (e: BackupError) {
            _state.update { it.copy(note = e.message) }
        } catch (e: Exception) {
            _state.update { it.copy(note = "Backup paused: no connection. It will try again.") }
        } finally {
            _state.update { it.copy(busy = false) }
            lock.unlock()
        }
    }

    /**
     * Restores from the cloud on this phone: Google Password Manager offers the saved File Agent
     * entry, which holds the account key and backup key. Returns how many files came back.
     */
    suspend fun restore(activity: Activity): Int? = lock.withLock {
        val cred = runCatching {
            CredentialManager.create(activity).getCredential(activity, GetCredentialRequest(listOf(GetPasswordOption()))).credential
        }.getOrNull() as? PasswordCredential
        if (cred == null) { note("No saved File Agent backup found in Google Password Manager."); return null }
        val parts = cred.password.split("|")
        if (parts.size != 2 || !parts[0].startsWith("fa_")) { note("That saved entry isn't a File Agent backup."); return null }
        hosted.setToken(parts[0])
        prefs.edit().putString(KEY, Vault.seal(parts[1])).putBoolean(ON, true).putBoolean(SAVED, true).apply()
        _state.update { it.copy(on = true, busy = true, keySaved = true) }
        try {
            val n = withContext(Dispatchers.IO) { download(b64d(parts[1])) }
            _state.update { it.copy(note = "Restored $n files.") }
            n
        } catch (e: Exception) {
            _state.update { it.copy(note = (e as? BackupError)?.message ?: "Couldn't restore. Check your connection.") }
            null
        } finally {
            _state.update { it.copy(busy = false) }
        }
    }

    /** Forgets backup settings on this phone (after "Delete my data"). */
    fun forget() {
        prefs.edit().clear().apply()
        _state.value = BackupState()
    }

    // ---- upload and download ----------------------------------------------------------------

    private fun localFiles(): Map<String, File> =
        listOf("chats", "chat-images").flatMap { dir ->
            File(files, dir).listFiles().orEmpty().filter { it.isFile }.map { "$dir/${it.name}" to it }
        }.toMap()

    private fun upload(key: ByteArray) {
        val local = localFiles()
        val done = doneMap()
        var changed = false
        for ((path, f) in local) {
            val stamp = "${f.length()}:${f.lastModified()}"
            if (done[path] == stamp) continue
            put(name(key, path), seal(key, f.readBytes(), name(key, path)))
            done[path] = stamp
            changed = true
            saveDone(done) // so a cut-off sync carries on where it stopped
        }
        for (path in done.keys - local.keys) {
            runCatching { call("DELETE", "/v1/backup/" + name(key, path)) }
            done.remove(path)
            changed = true
        }
        if (changed || prefs.getLong(LAST, 0) == 0L) {
            val list = JSONArray()
            local.forEach { (path, f) -> list.put(JSONObject().put("path", path).put("mtime", f.lastModified())) }
            put("manifest", seal(key, JSONObject().put("v", 1).put("files", list).toString().toByteArray(), "manifest"))
            saveDone(done)
        }
        runCatching {
            val o = JSONObject(call("GET", "/v1/backup").second)
            _state.update { it.copy(used = o.optLong("used"), quota = o.optLong("quota")) }
        }
    }

    private fun download(key: ByteArray): Int {
        val (code, body) = callBytes("GET", "/v1/backup/manifest")
        if (code == 404) throw BackupError("There's no cloud backup for this account yet.")
        if (code != 200) throw BackupError("Couldn't reach your backup.")
        val manifest = JSONObject(String(open(key, body, "manifest")))
        val list = manifest.getJSONArray("files")
        val done = doneMap()
        var n = 0
        for (i in 0 until list.length()) {
            val e = list.getJSONObject(i)
            val path = e.getString("path")
            if (!(path.startsWith("chats/") || path.startsWith("chat-images/")) || ".." in path) continue
            val target = File(files, path)
            if (target.exists() && target.lastModified() >= e.optLong("mtime")) continue
            val (c, enc) = callBytes("GET", "/v1/backup/" + name(key, path))
            if (c != 200) continue
            target.parentFile?.mkdirs()
            target.writeBytes(open(key, enc, name(key, path)))
            target.setLastModified(e.optLong("mtime"))
            done[path] = "${target.length()}:${target.lastModified()}"
            n++
        }
        saveDone(done)
        prefs.edit().putLong(LAST, System.currentTimeMillis()).apply()
        _state.update { it.copy(lastSync = System.currentTimeMillis()) }
        return n
    }

    private fun put(name: String, bytes: ByteArray) {
        val (code, text) = call("PUT", "/v1/backup/$name", bytes)
        when (code) {
            200 -> Unit
            402 -> throw BackupError("Cloud backup comes with Plus. Your files are safe, backup is paused.")
            413 -> throw BackupError(if ("quota" in text) "Your cloud backup is full." else "A file was too big to back up.")
            401 -> throw BackupError("Sign in again in Settings, AI.")
            else -> throw BackupError("Backup paused: server problem. It will try again.")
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

    private suspend fun saveToPasswordManager(activity: Activity, token: String): Boolean {
        val key = prefs.getString(KEY, null)?.let { Vault.open(it) } ?: return false
        return runCatching {
            CredentialManager.create(activity).createCredential(activity, CreatePasswordRequest("File Agent backup", "$token|$key"))
        }.isSuccess
    }

    private fun backupKey(): ByteArray? = prefs.getString(KEY, null)?.let { Vault.open(it) }?.takeIf { it.isNotBlank() }?.let(::b64d)

    private fun doneMap(): MutableMap<String, String> = runCatching {
        val o = JSONObject(prefs.getString(DONE, "{}") ?: "{}")
        o.keys().asSequence().associateWith { o.getString(it) }.toMutableMap()
    }.getOrDefault(mutableMapOf())

    private fun saveDone(m: Map<String, String>) = prefs.edit().putString(DONE, JSONObject(m).toString()).apply()

    private fun note(text: String) = _state.update { it.copy(note = text) }

    private fun call(method: String, path: String, body: ByteArray? = null): Pair<Int, String> =
        callBytes(method, path, body).let { it.first to String(it.second) }

    private fun callBytes(method: String, path: String, body: ByteArray? = null): Pair<Int, ByteArray> {
        val c = URL(HostedAccount.SERVER + path).openConnection() as HttpURLConnection
        try {
            c.requestMethod = method
            c.connectTimeout = 15_000
            c.readTimeout = 60_000
            c.setRequestProperty("authorization", "Bearer ${hosted.token}")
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

    private class BackupError(message: String) : Exception(message)

    companion object {
        private const val ON = "on"
        private const val KEY = "key"
        private const val DONE = "done"
        private const val LAST = "last"
        private const val SAVED = "key_saved"

        private fun random(n: Int) = ByteArray(n).also { SecureRandom().nextBytes(it) }
        private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)
        private fun b64d(s: String) = Base64.decode(s, Base64.NO_WRAP)
    }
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
