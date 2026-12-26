package dev.fileagent.app.chat

import android.content.res.Resources
import dev.fileagent.app.R

/**
 * The words for a plan being applied, from strings.xml. The chat's plan cards use it for their
 * progress line and the ViewModel (through [ChatText]) for the "working" notification.
 */
interface ChatText {
    /** The notification line while [task] runs on [count] files ("Moving 12 files…", or "Moving…" for one). */
    fun working(task: ApplyTask, count: Int): String

    /** The progress line: "Moving 3 of 10", "Zipping Photos…", "Copying 4 files · 40%". */
    fun progress(p: ApplyProgress): String

    /** The notification line while Undo puts files back. */
    fun undoing(): String
}

class ResourceChatText(private val res: Resources) : ChatText {
    override fun working(task: ApplyTask, count: Int): String =
        if (count > 1) res.getString(R.string.files_work_many, verb(task), count) else res.getString(R.string.files_busy_dots, verb(task))

    override fun progress(p: ApplyProgress): String {
        val verb = verb(p.task)
        return when {
            !p.packing -> res.getString(R.string.chat_apply_step, verb, p.step, p.total)
            p.name != null && p.percent != null -> res.getString(R.string.chat_apply_named_percent, verb, p.name, p.percent)
            p.name != null -> res.getString(R.string.chat_apply_named, verb, p.name)
            p.percent != null -> res.getString(R.string.chat_apply_files_percent, verb, p.total, p.percent)
            else -> res.getString(R.string.files_work_many, verb, p.total)
        }
    }

    override fun undoing(): String = res.getString(R.string.files_putting_back)

    private fun verb(task: ApplyTask): String = res.getString(
        when (task) {
            ApplyTask.Move -> R.string.files_task_moving
            ApplyTask.Rename -> R.string.files_task_renaming
            ApplyTask.Copy -> R.string.files_task_copying
            ApplyTask.Zip -> R.string.files_task_zipping
            ApplyTask.Unzip -> R.string.files_task_unzipping
        },
    )
}
