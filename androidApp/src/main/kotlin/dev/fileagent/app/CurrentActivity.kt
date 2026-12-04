package dev.fileagent.app

import android.app.Activity
import android.app.Application
import android.os.Bundle
import java.lang.ref.WeakReference

/**
 * The activity on screen, for work that must show Google's own screens (Play's update sheet).
 * Started from [FileAgentApp] so it already knows the first activity when it resumes.
 */
object CurrentActivity : Application.ActivityLifecycleCallbacks {
    @Volatile private var current: WeakReference<Activity>? = null

    @Volatile private var started = false

    fun start(app: Application) {
        if (started) return
        started = true
        app.registerActivityLifecycleCallbacks(this)
    }

    fun get(): Activity? = current?.get()?.takeUnless { it.isFinishing || it.isDestroyed }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
        current = WeakReference(activity)
    }

    override fun onActivityStarted(activity: Activity) {
        current = WeakReference(activity)
    }

    override fun onActivityResumed(activity: Activity) {
        current = WeakReference(activity)
    }

    override fun onActivityPaused(activity: Activity) = Unit

    override fun onActivityStopped(activity: Activity) = Unit

    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit

    override fun onActivityDestroyed(activity: Activity) {
        if (current?.get() === activity) current = null
    }
}
