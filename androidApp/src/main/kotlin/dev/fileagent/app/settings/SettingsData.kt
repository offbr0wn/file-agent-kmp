package dev.fileagent.app.settings

import android.content.Context
import dev.fileagent.agent.BIN_FOLDER
import dev.fileagent.app.AppGraph
import dev.fileagent.app.AutoSortWorker
import dev.fileagent.app.ReplyStyle
import dev.fileagent.app.ThemeMode
import dev.fileagent.app.UpdateInfo
import dev.fileagent.app.Updater
import dev.fileagent.fs.RootBackend
import java.io.File

/** The person's app preferences, saved on the phone. */
interface PreferenceStore {
    /** "system", "light" or "dark". */
    var theme: ThemeMode

    /** Reading size: 1.0 normal, 1.15 large, 1.3 larger. */
    var textScale: Float

    /** "short" or "detailed": how the AI talks. */
    var replyStyle: ReplyStyle

    /** False until the first-run guide is finished. */
    var onboarded: Boolean

    /** Sorts new downloads in the background. Changing it schedules or cancels the job. */
    var autoSort: Boolean

    /** Looks for a newer version each time the app opens. On by default. */
    var autoCheckUpdates: Boolean

    /** The build whose "New version out" notice was closed with Later, so it isn't shown again. */
    var dismissedUpdateBuild: Int
}

class GraphPreferences(private val graph: AppGraph, private val context: Context) : PreferenceStore {
    override var theme by graph::theme
    override var textScale by graph::textScale
    override var replyStyle by graph::replyStyle
    override var onboarded by graph::onboarded
    override var autoSort: Boolean
        get() = graph.autoSortEnabled
        set(on) {
            graph.autoSortEnabled = on
            AutoSortWorker.schedule(context, on)
        }
    override var autoCheckUpdates by graph::autoCheckUpdates
    override var dismissedUpdateBuild by graph::dismissedUpdateBuild
}

/**
 * New builds of the app. The Play version asks Google Play, which downloads and installs it.
 * The GitHub version reads the project's GitHub releases and hands the APK to Android's installer.
 */
interface AppUpdates {
    val installedName: String

    /** True when a restart finishes the update (Play); false when Android's install screen does (GitHub). */
    val restartsToInstall: Boolean

    /** A newer build, or null when up to date. Throws with a short reason when it can't check. */
    suspend fun check(): UpdateInfo?

    /** Gets [info] onto the phone. True when it is ready for [finish], false when the person said no. */
    suspend fun download(info: UpdateInfo, onProgress: (Int) -> Unit): Boolean

    /** Installs the downloaded update. */
    fun finish()
}

class UpdaterUpdates(private val updater: Updater) : AppUpdates {
    override val installedName get() = updater.installedName

    override val restartsToInstall get() = updater.restartsToInstall

    override suspend fun check() = updater.check()

    override suspend fun download(info: UpdateInfo, onProgress: (Int) -> Unit) = updater.download(info, onProgress)

    override fun finish() = updater.finish()
}

/** The bins of the saved places, where deleted files wait for 7 days. Calls block. */
interface Bin {
    /** How many files are in the bins, and their size. */
    fun count(): Pair<Int, Long>

    fun empty()

    /** Removes bin batches (named by the time they were binned) older than [maxAgeMillis]. */
    fun purgeOlderThan(maxAgeMillis: Long, nowMillis: Long)
}

class PlacesBin(private val graph: AppGraph) : Bin {
    private fun forEachBin(block: (RootBackend) -> Unit) = graph.loadPlaces().forEach { p ->
        runCatching {
            val b = graph.backendFor(p)
            if (b.exists(BIN_FOLDER)) block(b)
        }
    }

    override fun count(): Pair<Int, Long> {
        var files = 0
        var bytes = 0L
        fun walk(b: RootBackend, path: String) {
            b.list(path).forEach { e ->
                if (e.isDir) {
                    walk(b, e.path)
                } else {
                    files++
                    bytes += e.sizeBytes
                }
            }
        }
        forEachBin { walk(it, BIN_FOLDER) }
        return files to bytes
    }

    override fun empty() = forEachBin { it.delete(BIN_FOLDER) }

    override fun purgeOlderThan(maxAgeMillis: Long, nowMillis: Long) {
        val cutoff = nowMillis - maxAgeMillis
        forEachBin { b ->
            b.list(BIN_FOLDER).filter { it.isDir && (it.name.toLongOrNull() ?: Long.MAX_VALUE) < cutoff }
                .forEach { runCatching { b.delete(it.path) } }
        }
    }
}

/** Why the app closed last time, if it crashed. */
interface CrashLog {
    fun read(): String?

    fun clear()
}

class FileCrashLog(private val file: File) : CrashLog {
    override fun read() = runCatching { file.takeIf { it.exists() }?.readText() }.getOrNull()

    override fun clear() {
        runCatching { file.delete() }
    }
}
