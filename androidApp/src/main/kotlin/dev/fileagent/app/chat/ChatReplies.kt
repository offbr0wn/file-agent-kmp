package dev.fileagent.app.chat

import dev.fileagent.rules.TidyCheck

/**
 * What the app itself writes into a chat for the free checks (Quick sort, Free up space). It is chat
 * content, saved with the chat, and its buttons are matched when tapped, so it is not in strings.xml.
 */
object ChatReplies {
    /** The note after Undo, when [failed] of its [steps] could not be put back. */
    internal fun undoNote(failed: Int, steps: Int): String = when {
        failed == 0 -> "Undid it"
        failed >= steps -> "Couldn't undo it"
        else -> "Undid part of it. %,d couldn't be put back".format(failed)
    }

    /** What the chat shows the user asked, for a Free up space check of [kinds]. */
    internal fun spaceRequest(kinds: Set<SpaceKind>) = when (kinds) {
        setOf(SpaceKind.Copies) -> "Find copies"
        setOf(SpaceKind.BigOld) -> "Find big old files"
        setOf(SpaceKind.Installers) -> "Find old installers"
        else -> FreeSpaceFind.REQUEST
    }

    /**
     * The reply when a check of [name] finds nothing to free: what it checked, and, when
     * [loose] files still sit at the top, that Quick sort can put them away. Its buttons run
     * Quick sort and the checks not done yet.
     */
    internal fun nothingToFree(name: String, scanned: Int, kinds: Set<SpaceKind>, loose: Int = 0): String {
        val checked = "Checked %,d %s".format(scanned, if (scanned == 1) "file" else "files")
        val (head, tags) = when (kinds) {
            setOf(SpaceKind.Copies) -> "No copies in $name." to listOf(checked, "No two files are the same")
            setOf(SpaceKind.BigOld) -> "No big old files in $name." to listOf(checked, "Nothing 100 MB+ untouched 6+ months")
            setOf(SpaceKind.Installers) -> "No old installers in $name." to listOf(checked, "No .apk files")
            else -> "Nothing to free up in $name." to listOfNotNull(
                checked,
                "No copies".takeIf { SpaceKind.Copies in kinds },
                "No big old files".takeIf { SpaceKind.BigOld in kinds },
                "No old installers".takeIf { SpaceKind.Installers in kinds },
            )
        }
        val lines = mutableListOf(head, "::tags " + tags.joinToString(" | "))
        if (loose > 0) {
            val files = if (loose == 1) "1 file is" else "%,d files are".format(loose)
            lines += "$files still loose at the top of $name. Quick sort can put them in folders, free."
        }
        val choices = listOfNotNull("Quick sort $name".takeIf { loose > 0 }) +
            SpaceKind.entries.filter { it !in kinds }.map { spaceRequest(setOf(it)) }
        if (choices.isNotEmpty()) lines += "::choices " + choices.take(3).joinToString(" | ")
        return lines.joinToString("\n")
    }

    /**
     * The reply when Quick sort finds nothing to move in [name]: why it's already tidy, with
     * real counts, and next steps to tap. Quick sort only moves loose files at the top.
     */
    internal fun tidyReply(name: String, check: TidyCheck): String {
        fun count(n: Int, one: String, many: String = one + "s") = "%,d %s".format(n, if (n == 1) one else many)
        val hidden = if (check.hidden > 0) "${count(check.hidden, "hidden file")} left alone" else null
        if (check.folders == 0 && check.filesInFolders == 0) {
            return listOfNotNull(
                "$name is empty, so there's nothing to sort.",
                hidden?.let { "::tags $it" },
                "::choices Find big files | Show folder sizes",
            ).joinToString("\n")
        }
        val files = if (check.moreThan) "%,d+ files".format(check.filesInFolders) else count(check.filesInFolders, "file")
        val folders = count(check.folders, "folder")
        val lines = mutableListOf<String>()
        if (check.sortedBefore) {
            lines += "$name is already tidy, so nothing needs to move."
            lines += "::stat 0 loose files | $files already ${if (check.filesInFolders == 1) "sits" else "sit"} in $folders"
            val kinds = check.kinds.take(3) + listOfNotNull(
                check.kinds.drop(3).sumOf { it.second }.takeIf { it > 0 }?.let { "Other" to it },
            )
            val merged = kinds.groupBy({ it.first }, { it.second }).map { (k, v) -> "$k ${v.sum()}" }
            if (merged.size > 1) lines += "::bar " + merged.joinToString(" | ")
            lines += "::tags " + listOfNotNull("Checked all of $name", "Nothing moved", hidden).joinToString(" | ")
            lines += "::choices Tidy inside the folders | Find big files | Show folder sizes"
        } else {
            lines += "$name is already tidy. Every file is inside a folder."
            val your = if (check.folders == 1) "your folder" else "${"%,d".format(check.folders)} of your folders"
            lines += "::stat 0 loose files | $files in $your"
            lines += "::tags " + listOfNotNull("Your folders stay as they are", hidden).joinToString(" | ")
            lines += "::choices Tidy inside the folders | Show folder sizes"
        }
        return lines.joinToString("\n")
    }
}
