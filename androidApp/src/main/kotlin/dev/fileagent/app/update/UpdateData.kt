package dev.fileagent.app.update

import dev.fileagent.app.AppGraph
import dev.fileagent.app.UpdateInfo
import dev.fileagent.app.Updater

/** The update choices saved on the phone. */
interface UpdatePrefs {
    /** Looks for a newer version each time the app opens. On by default. */
    var autoCheck: Boolean

    /** The build whose "New version out" notice was closed with Later, so it isn't shown again. */
    var dismissedBuild: Int
}

class GraphUpdatePrefs(private val graph: AppGraph) : UpdatePrefs {
    override var autoCheck by graph::autoCheckUpdates
    override var dismissedBuild by graph::dismissedUpdateBuild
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
