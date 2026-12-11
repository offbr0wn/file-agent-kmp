package dev.fileagent.app

import android.app.Application

class FileAgentApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashReports.start(this)
        CurrentActivity.start(this)
        warmUp()
    }

    /**
     * Builds the app's parts (settings, saved keys, the chat list, the network client) on a
     * background thread while Android shows the splash, so the first screen doesn't wait for
     * them on the main thread. If the screen needs them sooner, it waits for this to finish.
     */
    private fun warmUp() {
        Thread({
            runCatching {
                val graph = AppGraph.get(this)
                // Keeps the evening Auto-tidy in step with its folders (and moves old daily sorts over).
                AutoTidyWorker.schedule(this, graph.autoTidy.folders.value.isNotEmpty())
            }
        }, "app-warm-up").apply {
            priority = Thread.NORM_PRIORITY
            isDaemon = true
            start()
        }
    }
}
