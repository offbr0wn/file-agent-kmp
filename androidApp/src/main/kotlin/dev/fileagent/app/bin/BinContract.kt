package dev.fileagent.app.bin

/** Files deleted at one time (one chat change or one delete in Files). */
data class BinGroup(
    val deletedAtMillis: Long,
    /** Where the delete came from. */
    val source: BinSource,
    /** Whole days until the bin clears these by itself, at least 0. */
    val daysLeft: Int,
    val items: List<BinItem>,
)

enum class BinSource { Chat, Files, Unknown }

data class BinState(
    /** Null while the bins are being read. */
    val groups: List<BinGroup>? = null,
    /** [BinItem.placePath]s of the ticked files. */
    val picked: Set<String> = emptySet(),
    /** Putting back or deleting: buttons are off. */
    val busy: Boolean = false,
    /** The action that is running while [busy], so its button can show a spinner. */
    val running: BinIntent? = null,
    /** Result of the last action, shown at the bottom. */
    val note: BinNote? = null,
) {
    val pickedItems: List<BinItem> get() = groups.orEmpty().flatMap { it.items }.filter { it.placePath in picked }
}

sealed interface BinNote {
    /** [count] files are back; [folder] is where, when they all went to one folder. */
    data class PutBack(val count: Int, val folder: String?, val failed: Int) : BinNote

    data class Deleted(val count: Int, val failed: Int) : BinNote
}

sealed interface BinIntent {
    /** Reads the bins again. Sent each time the screen shows, as files may have been binned since. */
    data object Load : BinIntent

    /**
     * The screen closed. The ViewModel outlives it (it is kept by the activity), so forget the
     * list: the next open shows a spinner and a fresh read, never the list from last time.
     */
    data object Close : BinIntent

    data class Toggle(val item: BinItem) : BinIntent

    data object ClearPicked : BinIntent

    /** Puts back the ticked files. */
    data object PutBackPicked : BinIntent

    /** Puts back every file deleted at [deletedAtMillis]. */
    data class PutBackGroup(val deletedAtMillis: Long) : BinIntent

    /** Removes the ticked files for good. */
    data object DeletePicked : BinIntent

    /** Removes everything in the bins for good. */
    data object DeleteAll : BinIntent

    data object HideNote : BinIntent
}

/** The bin has no one-off effects. */
sealed interface BinEffect
