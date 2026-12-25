package dev.fileagent.agent

import dev.fileagent.rules.RuleSorter

/** What kind of junk a file is, for propose_clean_junk. */
enum class JunkKind(val key: String) {
    /** An extra copy of another file: same size and the same bytes inside. */
    Copy("copies"),

    /** An app installer (.apk and friends). */
    Installer("installers"),

    /** A download or temp file left half done (.crdownload, .part, .tmp). */
    Leftover("leftovers"),

    /** An empty file (0 bytes) or an empty folder. */
    Empty("empty"),
    ;

    companion object {
        fun from(key: String) = entries.firstOrNull { it.key == key.trim().lowercase() }

        /** File types of half-done downloads and temp files. */
        val LEFTOVER_TYPES = RuleSorter.UNFINISHED_TYPES + setOf("tmp", "temp")
    }
}

/** One file to clean up. [keep] is the copy that stays, for [JunkKind.Copy]. */
data class JunkFile(val path: String, val kind: JunkKind, val sizeBytes: Long, val keep: String? = null)

/**
 * Finds exact copies and app installers in a folder and its subfolders. The app provides it,
 * because telling copies apart means reading the files (the Free up space check).
 */
interface JunkFinder {
    suspend fun find(folder: String, kinds: Set<JunkKind>): List<JunkFile>
}
