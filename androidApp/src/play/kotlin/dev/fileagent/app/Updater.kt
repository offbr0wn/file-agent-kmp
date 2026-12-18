package dev.fileagent.app

import dev.fileagent.app.account.Store
import dev.fileagent.app.update.PlayUpdateErrors
import dev.fileagent.app.update.UpdateInfo
import android.app.Activity
import android.content.Context
import com.google.android.gms.tasks.Task
import com.google.android.play.core.appupdate.AppUpdateInfo
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.InstallException
import com.google.android.play.core.install.InstallStateUpdatedListener
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.InstallStatus
import com.google.android.play.core.install.model.UpdateAvailability
import io.sentry.Sentry
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Play version: updates through Google Play's in-app updates (the "flexible" kind). Play shows
 * its own sheet, downloads in the background while the app is used, and installs on restart.
 * Nothing is downloaded or installed by the app itself.
 */
class Updater(private val context: Context) {
    private val manager by lazy { AppUpdateManagerFactory.create(context) }

    /** A restart finishes the update. */
    val restartsToInstall = true

    val installedName: String
        get() = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?"

    /** The newer version on Play, or null when up to date. Throws when Play can't be asked. */
    suspend fun check(): UpdateInfo? {
        val info = playInfo()
        return when {
            info.installStatus() == InstallStatus.DOWNLOADED -> UpdateInfo(info.availableVersionCode(), ready = true)
            info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE ||
                info.updateAvailability() == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS ->
                UpdateInfo(info.availableVersionCode())
            else -> null
        }
    }

    /**
     * Shows Play's update sheet, then waits while Play downloads. [onProgress] gets 0..100.
     * True when it is downloaded and ready for [finish]; false when the person said no.
     */
    suspend fun download(info: UpdateInfo, onProgress: (Int) -> Unit): Boolean {
        val now = playInfo()
        if (now.installStatus() == InstallStatus.DOWNLOADED) return true
        val done = CompletableDeferred<Boolean>()
        val listener = InstallStateUpdatedListener { state ->
            val total = state.totalBytesToDownload()
            if (total > 0) onProgress((state.bytesDownloaded() * 100 / total).toInt().coerceIn(0, 100))
            when (state.installStatus()) {
                InstallStatus.DOWNLOADED -> done.complete(true)
                InstallStatus.CANCELED -> done.complete(false)
                InstallStatus.FAILED -> {
                    val e = IllegalStateException("The download didn't finish. Try again. (Play error ${state.installErrorCode()})")
                    Sentry.captureException(e)
                    done.completeExceptionally(e)
                }
            }
        }
        manager.registerListener(listener)
        try {
            val busy = now.installStatus() == InstallStatus.DOWNLOADING || now.installStatus() == InstallStatus.PENDING
            if (!busy) {
                val activity = CurrentActivity.get() ?: fail("Open File Agent and try again")
                val options = AppUpdateOptions.defaultOptions(AppUpdateType.FLEXIBLE)
                if (!now.isUpdateTypeAllowed(options)) error("Update from the Play Store instead")
                val answer = manager.startUpdateFlow(now, activity, options).await()
                if (answer != Activity.RESULT_OK) return false
            }
            return done.await()
        } finally {
            manager.unregisterListener(listener)
        }
    }

    /** Installs the downloaded update. Play closes and reopens the app. */
    fun finish() {
        manager.completeUpdate()
    }

    private suspend fun playInfo(): AppUpdateInfo = try {
        manager.appUpdateInfo.await()
    } catch (e: InstallException) {
        // Not installed from Play, or no official Play Store (sideloaded, or a test device): Play
        // can't update it, which is expected, so it isn't a crash report.
        if (PlayUpdateErrors.isNotFromPlay(e.errorCode)) error("Updates only work when File Agent is installed from Google Play")
        // The phone's state blocks installs right now (low battery or storage, or a test device).
        if (PlayUpdateErrors.isDeviceNotReady(e.errorCode)) error("Google Play can't update right now. Charge your phone or free up some space, then try again")
        // Anything else is sent to crash reports so a failing check can be traced (error code only, nothing personal).
        Sentry.captureException(e)
        error("Can't reach Google Play right now")
    }
}

/** Fails with [reason], shown to the person, and sends it to crash reports. */
private fun fail(reason: String): Nothing {
    val e = IllegalStateException(reason)
    Sentry.captureException(e)
    throw e
}

private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { cont ->
    addOnSuccessListener { cont.resume(it) }
    addOnFailureListener { cont.resumeWithException(it) }
}
