package dev.fileagent.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.fileagent.agent.PlanExecutor
import dev.fileagent.agent.PlannedAction
import dev.fileagent.app.autotidy.GraphAutoTidyFiles
import dev.fileagent.app.autotidy.TidyReport
import dev.fileagent.app.autotidy.planAutoTidy
import dev.fileagent.app.autotidy.tidyGroups
import java.util.Calendar
import java.util.concurrent.TimeUnit

/**
 * Auto-tidy: once a day at the end of the day (around 10 PM), sorts new files in the folders the
 * person turned on, using rules only (no AI, no cost). Off until a folder is turned on.
 * Each run is one change in the undo history, and is reported once in a notification and on Home.
 */
class AutoTidyWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

    override suspend fun doWork(): Result {
        val graph = AppGraph.get(applicationContext)
        val result = tidy(graph)
        // "A day later" counts from when a run ends, so a run held up until 3 AM would make 3 AM the new hour.
        if (graph.autoTidy.folders.value.isNotEmpty()) scheduleNext(applicationContext)
        return result
    }

    private fun tidy(graph: AppGraph): Result {
        val folders = graph.autoTidy.folders.value
        if (folders.isEmpty()) return Result.success()
        if (!hasFilesAccess(applicationContext)) return Result.success()
        val now = System.currentTimeMillis()
        val fs = graph.placesFs()
        val planned = planAutoTidy(fs, folders, now)
        if (planned.moves == 0) return Result.success()
        val result = PlanExecutor(fs).apply(planned.plan, now)
        // Through the shared history, so an open app sees it and its next save doesn't drop it.
        if (result.batch.changesFiles) graph.undoHistory.add(result.batch)
        val groups = tidyGroups(folders, result.batch.done.filterIsInstance<PlannedAction.Move>())
        if (groups.isEmpty()) return Result.success()
        val report = TidyReport(result.batch.appliedAtMillis, groups)
        graph.autoTidy.setReport(report)
        notify(applicationContext, report)
        return Result.success()
    }

    companion object {
        private const val NAME = "auto_tidy"
        private const val OLD_NAME = "auto_sort_downloads"
        private const val CHANNEL = "auto_tidy"
        private const val NOTIFICATION_ID = 3

        /** The hour of the day the run aims for, on the phone's clock. */
        private const val HOUR = 22

        /** Schedules the evening run while any folder is on, and cancels it once none is. */
        fun schedule(context: Context, on: Boolean) {
            val wm = WorkManager.getInstance(context)
            wm.cancelUniqueWork(OLD_NAME) // the old Download-only daily sort
            if (!on) {
                wm.cancelUniqueWork(NAME)
                return
            }
            val req = daily().setInitialDelay(millisUntilHour(HOUR, System.currentTimeMillis()), TimeUnit.MILLISECONDS).build()
            // KEEP: turning another folder on doesn't move tonight's run.
            wm.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, req)
        }

        /** Aims the run after the one now ending at the next [HOUR]. The running one is left to finish. */
        private fun scheduleNext(context: Context) {
            val now = System.currentTimeMillis()
            val req = daily().setNextScheduleTimeOverride(now + millisUntilHour(HOUR, now)).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.UPDATE, req)
        }

        private fun daily() = PeriodicWorkRequestBuilder<AutoTidyWorker>(1, TimeUnit.DAYS)
            .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())

        /** Time from [now] until the next [hour]:00 on the phone's clock. */
        internal fun millisUntilHour(hour: Int, now: Long): Long {
            val next = Calendar.getInstance().apply {
                timeInMillis = now
                set(Calendar.HOUR_OF_DAY, hour)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
                if (timeInMillis <= now) add(Calendar.DAY_OF_YEAR, 1)
            }
            return next.timeInMillis - now
        }

        private fun notify(context: Context, report: TidyReport) {
            val nm = context.getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CHANNEL) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL, context.getString(R.string.auto_tidy_title), NotificationManager.IMPORTANCE_LOW),
                )
            }
            val res = context.resources
            val text = report.groups.take(3).joinToString(", ") {
                res.getString(R.string.auto_tidy_note_in, it.moved, it.folder.substringAfterLast('/'))
            }
            val open = PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val undo = PendingIntent.getBroadcast(
                context,
                1,
                Intent(context, AutoTidyUndoReceiver::class.java).putExtra(AutoTidyUndoReceiver.EXTRA_AT, report.at),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val n = Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_logo)
                .setContentTitle(res.getQuantityString(R.plurals.auto_tidy_tidied, report.total, report.total))
                .setContentText(text)
                .setContentIntent(open)
                .setAutoCancel(true)
                .addAction(Notification.Action.Builder(null, context.getString(R.string.files_undo), undo).build())
                .build()
            runCatching { nm.notify(NOTIFICATION_ID, n) }
        }

        fun cancelNotification(context: Context) {
            context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
        }
    }
}

/** Undo on the Auto-tidy notification: puts that run's files back, kept alive like any file move. */
class AutoTidyUndoReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val at = intent.getLongExtra(EXTRA_AT, -1)
        AutoTidyWorker.cancelNotification(context)
        if (at < 0) return
        val graph = AppGraph.get(context)
        val label = context.getString(R.string.auto_tidy_putting_back)
        graph.fileWork.run(label, onFailure = {}) {
            val back = GraphAutoTidyFiles(graph).undo(at)
            if (graph.autoTidy.report.value?.at == at) graph.autoTidy.setReport(null)
            if (back == null) {
                context.getString(R.string.auto_tidy_gone)
            } else {
                context.resources.getQuantityString(R.plurals.auto_tidy_undone, back, back)
            }
        }
    }

    companion object {
        const val EXTRA_AT = "at"
    }
}
