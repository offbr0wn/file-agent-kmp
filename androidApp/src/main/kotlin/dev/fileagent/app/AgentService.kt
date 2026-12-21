package dev.fileagent.app

import dev.fileagent.app.chat.ChatContext
import dev.fileagent.app.chat.ChatItem
import dev.fileagent.app.chat.ChatKind
import dev.fileagent.app.chat.ChatMeta
import dev.fileagent.app.chat.ChatStatus
import dev.fileagent.app.chat.ChatStore
import dev.fileagent.app.chat.PictureClues
import dev.fileagent.app.chat.SavedChat
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import dev.fileagent.agent.AgentEvent
import dev.fileagent.agent.FileAgent
import dev.fileagent.agent.Plan
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Keeps the app alive in the background ONLY while files are being moved, copied or put back
 * (undo), so leaving the app mid-transfer doesn't cut it off. It stops itself the moment the
 * transfer is done. Chat replies never run in the background.
 */
class AgentService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var watcher: kotlinx.coroutines.Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureChannel()
        val work = intent?.getStringExtra(EXTRA_WORK)
        startForeground(
            RUNNING_ID,
            notification(work ?: "Moving files…", "Keeps going if you switch apps.", ongoing = true),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
        )
        // Nothing to do (e.g. the transfer already finished): stop straight away.
        if (work == null && fileWork.value == null) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        // One watcher: stop as soon as no files are moving.
        if (watcher?.isActive != true) {
            watcher = scope.launch {
                fileWork.first { it == null }
                val text = lastResult ?: "Done"
                lastResult = null
                stopForeground(STOP_FOREGROUND_REMOVE)
                getSystemService(NotificationManager::class.java)
                    .notify(DONE_ID, notification("File Agent", text, ongoing = false))
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun notification(title: String, text: String, ongoing: Boolean): Notification {
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_logo)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(ongoing)
            .setAutoCancel(!ongoing)
            .apply {
                // Android 12+ hides a new foreground service notification for up to 10 seconds.
                // Show "Moving files…" straight away, so people can see why the app is still running.
                if (ongoing && Build.VERSION.SDK_INT >= 31) setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            }
            .build()
    }

    private fun ensureChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "Agent runs", NotificationManager.IMPORTANCE_LOW),
            )
        }
    }

    companion object {
        private const val CHANNEL = "agent_runs"
        private const val RUNNING_ID = 1
        private const val DONE_ID = 2
        private const val EXTRA_WORK = "work"

        /** File work running now ("Moving 40 files"). Null when no files are moving. */
        val fileWork = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)

        @Volatile private var lastResult: String? = null

        /** File jobs still going. The service stays up until the last one ends, then stops. */
        private var running = 0

        /** Call before moving, copying or undoing files, so a switch of app doesn't cut it off. */
        fun startFileWork(context: Context, label: String) {
            synchronized(this) {
                running++
                fileWork.value = label
            }
            runCatching {
                context.startForegroundService(Intent(context, AgentService::class.java).putExtra(EXTRA_WORK, label))
            }
        }

        /** Call when the file work is finished. The service stops once no other file work is running. */
        fun endFileWork(result: String) = synchronized(this) {
            lastResult = result
            running = (running - 1).coerceAtLeast(0)
            if (running == 0) fileWork.value = null
        }
    }
}
