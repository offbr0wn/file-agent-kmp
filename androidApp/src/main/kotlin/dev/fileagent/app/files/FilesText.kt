package dev.fileagent.app.files

import android.content.res.Resources
import dev.fileagent.app.R

/**
 * The words for Files' state, from strings.xml. The screen uses it for its lines and the
 * ViewModel (through [FilesText]) for the "working" notification, so both say the same thing.
 */
interface FilesText {
    /** The notification line while [task] runs on [total] items. */
    fun working(task: FilesTask, total: Int): String

    /** The notification line when it's finished: the error, else the result, else "Done". */
    fun finished(note: FilesNote?, error: FilesError?): String

    fun undoing(): String

    /** After Undo: "Undid it", or how many files are stuck. */
    fun undone(stuck: Int): String
}

class ResourceFilesText(private val res: Resources) : FilesText {
    override fun working(task: FilesTask, total: Int): String =
        if (total > 1) res.getString(R.string.files_work_many, verb(task), total) else res.getString(R.string.files_busy_dots, verb(task))

    override fun finished(note: FilesNote?, error: FilesError?): String =
        error?.let(::error) ?: note?.let(::note) ?: res.getString(R.string.files_work_done)

    override fun undoing(): String = res.getString(R.string.files_putting_back)

    override fun undone(stuck: Int): String =
        if (stuck == 0) res.getString(R.string.files_undid_it) else res.getString(R.string.files_not_put_back, stuck)

    fun verb(task: FilesTask): String = res.getString(
        when (task) {
            FilesTask.Bin, FilesTask.Move -> R.string.files_task_moving
            FilesTask.Rename -> R.string.files_task_renaming
            FilesTask.NewFolder -> R.string.files_task_making_folder
            FilesTask.Copy -> R.string.files_task_copying
            FilesTask.Zip -> R.string.files_task_zipping
            FilesTask.Unzip -> R.string.files_task_unzipping
        },
    )

    /** "Moving 2 of 5", "Zipping · 40%", "Copying…" or "Renaming". */
    fun busy(b: FilesBusy): String = when {
        b.percent != null -> res.getString(R.string.files_busy_percent, verb(b.task), b.percent)
        b.total > 1 -> res.getString(R.string.files_busy_step, verb(b.task), b.step, b.total)
        b.task in PACKED -> res.getString(R.string.files_busy_dots, verb(b.task))
        else -> verb(b.task)
    }

    fun note(n: FilesNote): String = when (n) {
        is FilesNote.Done -> {
            val (one, many) = when (n.task) {
                FilesTask.Bin -> R.string.files_done_bin_one to R.string.files_done_bin
                FilesTask.Move -> R.string.files_done_moved_one to R.string.files_done_moved
                FilesTask.Rename -> R.string.files_done_renamed_one to R.string.files_done_renamed
                FilesTask.NewFolder -> R.string.files_done_folder_one to R.string.files_done_folder
                FilesTask.Copy -> R.string.files_done_copied_one to R.string.files_done_copied
                FilesTask.Zip -> R.string.files_done_zipped to R.string.files_done_zipped
                FilesTask.Unzip -> R.string.files_done_unzipped to R.string.files_done_unzipped
            }
            if (n.total == 1) res.getString(one) else res.getString(many, n.done)
        }
        FilesNote.Zipped -> res.getString(R.string.files_done_zipped)
        FilesNote.Unzipped -> res.getString(R.string.files_done_unzipped)
        is FilesNote.Copied -> when {
            n.copied == 0 -> res.getString(R.string.files_already_here)
            n.skipped > 0 -> res.getString(R.string.files_copied_here_skipped, n.copied, n.skipped)
            else -> res.getString(R.string.files_copied_here, n.copied)
        }
    }

    fun error(e: FilesError): String = when (e) {
        is FilesError.CantOpen -> e.reason ?: res.getString(R.string.files_cant_open)
        is FilesError.Failed -> when (e.task) {
            FilesTask.Zip -> res.getString(R.string.files_couldnt_zip, e.reason)
            FilesTask.Unzip -> res.getString(R.string.files_couldnt_unzip, e.reason)
            FilesTask.Copy -> res.getString(R.string.files_couldnt_copy, e.reason)
            else -> res.getString(R.string.files_failed, e.failed, e.reason)
        }
        is FilesError.NotPutBack -> res.getString(R.string.files_not_put_back, e.count)
    }

    fun problem(p: NameProblem): String = res.getString(
        when (p) {
            NameProblem.Empty -> R.string.files_name_empty
            NameProblem.BadCharacters -> R.string.files_name_bad_chars
            NameProblem.Dots -> R.string.files_name_dots
            NameProblem.NoPlaceOpen -> R.string.files_name_no_place
        },
    )

    private companion object {
        /** Zip, unzip and copy show a percent, and "…" before it starts. */
        val PACKED = setOf(FilesTask.Copy, FilesTask.Zip, FilesTask.Unzip)
    }
}
