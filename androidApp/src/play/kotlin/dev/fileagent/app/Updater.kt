package dev.fileagent.app

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import com.google.android.gms.tasks.Task
import com.google.android.play.core.appupdate.AppUpdateInfo
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.InstallException
import com.google.android.play.core.install.InstallStateUpdatedListener
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.InstallErrorCode
import com.google.android.play.core.install.model.InstallStatus
import com.google.android.play.core.install.model.UpdateAvailability
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.suspendCancellableCoroutine
import java.lang.ref.WeakReference
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Play version: updates through Google Play's in-app updates (the "flexible" kind). Play shows
 * its own sheet, downloads in the background while the app is used, and installs on restart.
 * Nothing is downloaded or installed by the app itself.
 */
class Updater(private val context: Context) {
    private val manager by lazy { AppUpdateManagerFactory.create(context) }

    init {
        (context.applicationContext as? Application)?.let(::trackActivities)
    }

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
                InstallStatus.FAILED -> done.completeExceptionally(IllegalStateException("The download didn't finish. Try again."))
            }
        }
        manager.registerListener(listener)
        try {
            val busy = now.installStatus() == InstallStatus.DOWNLOADING || now.installStatus() == InstallStatus.PENDING
            if (!busy) {
                val activity = current?.get() ?: error("Open File Agent and try again")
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
        if (e.errorCode == InstallErrorCode.ERROR_APP_NOT_OWNED) error("Install File Agent from Google Play to get updates")
        error("Can't reach Google Play right now")
    }

    private companion object {
        /** The activity on screen, for Play's update sheet. */
        @Volatile var current: WeakReference<Activity>? = null

        @Volatile var tracking = false

        fun trackActivities(app: Application) {
            if (tracking) return
            tracking = true
            app.registerActivityLifecycleCallbacks(
                object : Application.ActivityLifecycleCallbacks {
                    override fun onActivityResumed(activity: Activity) {
                        current = WeakReference(activity)
                    }

                    override fun onActivityPaused(activity: Activity) {
                        if (current?.get() === activity) current = null
                    }

                    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit

                    override fun onActivityStarted(activity: Activity) = Unit

                    override fun onActivityStopped(activity: Activity) = Unit

                    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit

                    override fun onActivityDestroyed(activity: Activity) = Unit
                },
            )
        }
    }
}

private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { cont ->
    addOnSuccessListener { cont.resume(it) }
    addOnFailureListener { cont.resumeWithException(it) }
}
