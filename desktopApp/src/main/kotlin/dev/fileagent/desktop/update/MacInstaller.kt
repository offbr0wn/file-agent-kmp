package dev.fileagent.desktop.update

import dev.fileagent.desktop.HostOs
import io.ktor.client.HttpClient
import io.ktor.client.plugins.timeout
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpStatusCode
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.runInterruptible
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * Replaces the app in Applications. A running app can't be swapped safely, so the new one is unpacked into
 * [folder] first, and a small script puts it in place once this app has closed. If that fails, the old one goes back.
 */
class MacInstaller(private val http: HttpClient, private val folder: File, private val app: File?, override val build: Int?) : Installer {
    private val download = File(folder, "new.dmg")
    private val disk = File(folder, "disk")
    private val fresh = File(folder, "new/$APP")

    override fun obstacle(): UpdateProblem? = when {
        app == null || build == null -> UpdateProblem.NotInApplications
        // The first is the opened download. The second is where a Mac runs an app that was never moved out of Downloads.
        app.path.startsWith("/Volumes/") || "/AppTranslocation/" in app.path -> UpdateProblem.NotInApplications
        !app.parentFile.canWrite() || !app.canWrite() -> UpdateProblem.NotAllowed
        else -> null
    }

    override suspend fun prepare(version: NewVersion, onProgress: (Long) -> Unit): UpdateProblem? {
        tidy()
        folder.mkdirs()
        // The download, the app unpacked from it, and the old app beside it.
        if (folder.usableSpace < version.bytes * ROOM) return UpdateProblem.NoRoom
        return try {
            fetch(version, onProgress)
            runInterruptible { unpack(version) }
            null
        } catch (_: IOException) {
            UpdateProblem.BrokeOff
        }
    }

    private suspend fun fetch(version: NewVersion, onProgress: (Long) -> Unit) {
        val sum = MessageDigest.getInstance("SHA-256")
        var done = 0L
        http.prepareGet(version.url) {
            timeout {
                requestTimeoutMillis = Long.MAX_VALUE
                socketTimeoutMillis = QUIET_MS
            }
        }.execute { answer ->
            if (answer.status != HttpStatusCode.OK) throw IOException("The download answered ${answer.status.value}")
            download.outputStream().use { out ->
                val body = answer.bodyAsChannel()
                val buffer = ByteArray(1 shl 17)
                while (true) {
                    val read = body.readAvailable(buffer)
                    if (read < 0) break
                    out.write(buffer, 0, read)
                    sum.update(buffer, 0, read)
                    val shown = done * STEPS / version.bytes
                    done += read
                    if (done > version.bytes) throw IOException("More came in than there should be")
                    if (done * STEPS / version.bytes != shown) onProgress(done)
                }
            }
        }
        if (sum.digest().toHexString() != version.sha256) throw IOException("The download is damaged")
    }

    private fun unpack(version: NewVersion) {
        disk.mkdirs()
        run("/usr/bin/hdiutil", "attach", download.path, "-nobrowse", "-readonly", "-noautoopen", "-mountpoint", disk.path)
        try {
            run("/usr/bin/ditto", File(disk, APP).path, fresh.path)
        } finally {
            unmount()
        }
        download.delete()
        val info = File(fresh, "Contents/Info.plist")
        if (read(info, "CFBundleIdentifier") != BUNDLE || read(info, "CFBundleShortVersionString") != version.name) {
            throw IOException("Not the version it should be")
        }
    }

    private fun read(info: File, key: String) = run("/usr/libexec/PlistBuddy", "-c", "Print :$key", info.path).trim()

    private fun unmount() {
        runCatching { run("/usr/bin/hdiutil", "detach", disk.path, "-force") }
    }

    override fun swap(reopen: Boolean): Boolean {
        val here = app?.path?.takeIf { fresh.isDirectory } ?: return false
        return runCatching {
            val script = File(folder, "swap.sh").apply { writeText(SWAP) }
            ProcessBuilder(
                "/bin/sh",
                script.path,
                ProcessHandle.current().pid().toString(),
                here,
                fresh.path,
                File(folder, "old.app").path,
                if (reopen) "open" else "",
            ).redirectErrorStream(true).redirectOutput(File(folder, "swap.log")).start()
        }.isSuccess
    }

    override fun tidy() {
        if (!folder.exists()) return
        if (disk.exists()) unmount()
        // A disk that wouldn't let go must not be cleared out: what's on it isn't ours to delete.
        folder.listFiles()?.filterNot { it == disk || it.name == "swap.log" }?.forEach { it.deleteRecursively() }
        disk.delete()
    }

    /** Runs one of the Mac's own tools and gives back what it said. */
    private fun run(vararg command: String): String {
        val process = ProcessBuilder(*command).redirectErrorStream(true).start()
        try {
            val said = process.inputStream.bufferedReader().readText()
            if (!process.waitFor(TOOL_MINUTES, TimeUnit.MINUTES) || process.exitValue() != 0) {
                throw IOException("${command.first()} failed: $said")
            }
            return said
        } finally {
            process.destroy()
        }
    }

    companion object {
        private const val APP = "File Agent.app"
        private const val BUNDLE = "dev.fileagent.desktop"
        private const val ROOM = 8
        private const val QUIET_MS = 60_000L
        private const val STEPS = 1000
        private const val TOOL_MINUTES = 5L

        /** 1: this app's process, 2: where it lives, 3: the new one, 4: where the old one waits, 5: "open" to start it. */
        internal val SWAP = $$"""
            i=0
            while kill -0 "$1" 2>/dev/null && [ $i -lt 300 ]; do sleep 0.2; i=$((i + 1)); done
            if kill -0 "$1" 2>/dev/null; then echo "still open"; exit 1; fi
            rm -rf "$4"
            if mv "$2" "$4"; then
              if mv "$3" "$2"; then rm -rf "$4"; else rm -rf "$2"; mv "$4" "$2"; fi
            fi
            if [ "$5" = open ]; then /usr/bin/open "$2"; fi
        """.trimIndent() + "\n"

        /** The app this is running from: the packaged app says where its starter is. Null while developing. */
        fun runningApp(starter: String? = System.getProperty("jpackage.app-path")): File? =
            starter?.let { File(it).parentFile?.parentFile?.parentFile }?.takeIf { it.name.endsWith(".app") }

        /** "1.0.57" is build 57. Build 0 is one made by hand. */
        fun buildOf(version: String?): Int? = version?.substringAfterLast('.')?.toIntOrNull()?.takeIf { it > 0 }

        fun forThisMac(http: HttpClient, folder: File, os: HostOs): MacInstaller {
            val app = if (os == HostOs.Mac) runningApp() else null
            return MacInstaller(http, folder, app, if (app == null) null else buildOf(System.getProperty("jpackage.app-version")))
        }
    }
}
