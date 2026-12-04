package dev.fileagent.app

import android.app.Application

class FileAgentApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashReports.start(this)
        CurrentActivity.start(this)
    }
}
