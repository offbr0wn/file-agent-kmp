package dev.fileagent.app.autotidy

/** A row in the Auto-tidy sheet: a folder that can be switched on, and how it sorts. */
data class TidyFolderRow(val path: String, val on: Boolean, val byMonth: Boolean)

data class AutoTidyState(
    /** The folders Auto-tidy is on for. Empty means it is off (the default). */
    val folders: List<TidyFolder> = emptyList(),
    /** Every folder to show in the sheet: the phone places, then any other folder turned on from Files. */
    val rows: List<TidyFolderRow> = emptyList(),
    /** The last run, until it is undone. Shown on Home while [TidyReport.seen] is false. */
    val report: TidyReport? = null,
    /** An Undo is running. */
    val undoing: Boolean = false,
    /** Undo couldn't find the change any more (already undone, or too old). */
    val undoGone: Boolean = false,
    /** How many files the last Undo put back, for the line that replaces the card. */
    val undone: Int? = null,
) {
    val on: Boolean get() = folders.isNotEmpty()

    fun isOn(path: String) = folders.any { it.path == path }
}

sealed interface AutoTidyIntent {
    /** Re-reads the phone places for the sheet. */
    data object Load : AutoTidyIntent

    /** Turns Auto-tidy on or off for a folder. A photo-only folder starts on By month. */
    data class SetOn(val path: String, val on: Boolean) : AutoTidyIntent

    data class SetByMonth(val path: String, val byMonth: Boolean) : AutoTidyIntent

    /** Puts the last run's files back. */
    data object Undo : AutoTidyIntent

    /** Hides the card, or the line left after an Undo. */
    data object Dismiss : AutoTidyIntent
}

/** Auto-tidy has no one-off effects. */
sealed interface AutoTidyEffect
