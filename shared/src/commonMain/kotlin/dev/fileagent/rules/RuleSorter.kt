package dev.fileagent.rules

import dev.fileagent.agent.Plan
import dev.fileagent.agent.PlannedAction
import dev.fileagent.fs.FileSystemGateway
import dev.fileagent.fs.join

/**
 * No-LLM sorter for background runs: files in [sourceDir] go into
 * [sourceDir]/Sorted/<Category>, or into [sourceDir]/<yyyy-MM> by month. Fast, free, predictable.
 */
class RuleSorter(
    private val fs: FileSystemGateway,
    private val categories: Map<String, Set<String>> = DEFAULT_CATEGORIES,
    private val minAgeMillis: Long = 60 * 60 * 1000L, // skip files still downloading
    /** The phone's time zone offset at a moment, so a month folder matches the phone's calendar. */
    private val zoneOffsetMillis: (Long) -> Long = { 0L },
) {
    /** [byMonth] puts each file in a folder named after the month it was last changed, like 2026-12. */
    fun plan(sourceDir: String, nowMillis: Long, byMonth: Boolean = false): Plan {
        val sortedRoot = join(sourceDir, "Sorted")
        val actions = mutableListOf<PlannedAction>()
        val madeDirs = mutableSetOf<String>()
        val taken = mutableSetOf<String>()

        if (!byMonth && !fs.exists(sortedRoot)) {
            actions += PlannedAction.Mkdir(sortedRoot, "Sorted root")
            madeDirs += sortedRoot
        }

        fs.list(sourceDir)
            .filter { !it.isDir && !it.name.startsWith(".") && it.extension !in UNFINISHED_TYPES }
            .filter { nowMillis - it.modifiedMillis >= minAgeMillis }
            .forEach { file ->
                val category = if (byMonth) {
                    monthOf(
                        file.modifiedMillis + zoneOffsetMillis(file.modifiedMillis),
                    )
                } else {
                    categoryOf(file.extension)
                }
                val dir = if (byMonth) join(sourceDir, category) else join(sortedRoot, category)
                if (!fs.exists(dir) && dir !in madeDirs) {
                    actions += PlannedAction.Mkdir(dir, "Category $category")
                    madeDirs += dir
                }
                val target = uniqueName(dir, file.name, taken)
                taken += target
                actions += PlannedAction.Move(file.path, target, "${file.extension.ifBlank { "no ext" }} -> $category")
            }

        return Plan("Auto-sort $sourceDir", "Sorted ${actions.count { it is PlannedAction.Move }} files", actions)
    }

    /**
     * Why [sourceDir] has nothing to sort: what sits in it, so the app can explain an "already
     * tidy" result. Looks inside subfolders up to [maxFiles] files, so a huge folder stays quick.
     */
    fun tidyCheck(sourceDir: String, maxFiles: Int = 5000): TidyCheck {
        val top = fs.list(sourceDir)
        val sortedRoot = join(sourceDir, "Sorted")
        val hidden = top.count { !it.isDir && it.name.startsWith(".") }
        val dirs = top.filter { it.isDir && !it.name.startsWith(".") }
        val sortedDirs = if (dirs.any { it.path == sortedRoot }) fs.list(sortedRoot).count { it.isDir && !it.name.startsWith(".") } else 0
        val folders = dirs.size - (if (sortedDirs > 0) 1 else 0) + sortedDirs
        val kinds = mutableMapOf<String, Int>()
        var files = 0
        var skipped = false
        val queue = ArrayDeque(dirs.map { it.path })
        while (queue.isNotEmpty() && files < maxFiles) {
            val entries = runCatching { fs.list(queue.removeFirst()) }.getOrDefault(emptyList())
            for (e in entries) {
                if (e.name.startsWith(".")) continue
                if (e.isDir) {
                    queue.addLast(e.path)
                } else if (files >= maxFiles) {
                    skipped = true
                } else {
                    files++
                    val kind = categories.entries.firstOrNull { e.extension in it.value }?.key ?: "Other"
                    kinds[kind] = (kinds[kind] ?: 0) + 1
                }
            }
        }
        return TidyCheck(
            filesInFolders = files,
            moreThan = skipped || queue.isNotEmpty(),
            folders = folders,
            hidden = hidden,
            sortedBefore = sortedDirs > 0,
            kinds = kinds.entries.sortedByDescending { it.value }.map { it.key to it.value },
        )
    }

    /** The kind a file extension sorts into, or "Other". */
    fun categoryOf(extension: String): String = categories.entries.firstOrNull { extension.lowercase() in it.value }?.key ?: "Other"

    /**
     * True when the files directly in [dir] are all pictures or videos (and there is at least one),
     * so sorting by month suits it better than by kind. Looks at up to [maxFiles] files.
     */
    fun photosOnly(dir: String, maxFiles: Int = 200): Boolean {
        val files = runCatching { fs.list(dir) }.getOrDefault(emptyList())
            .filter { !it.isDir && !it.name.startsWith(".") && it.extension !in UNFINISHED_TYPES }.take(maxFiles)
        return files.isNotEmpty() && files.all { categoryOf(it.extension) == "Images" || categoryOf(it.extension) == "Videos" }
    }

    private fun uniqueName(dir: String, name: String, taken: Set<String>): String {
        val base = name.substringBeforeLast('.', name)
        val ext = name.substringAfterLast('.', "").let { if (it.isEmpty() || it == name) "" else ".$it" }
        var candidate = join(dir, name)
        var n = 1
        while (fs.exists(candidate) || candidate in taken) {
            candidate = join(dir, "$base ($n)$ext")
            n++
        }
        return candidate
    }

    companion object {
        /** Downloads a browser hasn't finished. Moving one breaks the download, so sorting leaves them alone. */
        val UNFINISHED_TYPES = setOf("crdownload", "part", "partial", "download", "opdownload")

        /** "2026-12" for a time in December 2026 (UTC: add the phone's offset first for local time). */
        fun monthOf(millis: Long): String {
            // Days since 1970 to a calendar date (Howard Hinnant's civil_from_days).
            val z = millis.floorDiv(86_400_000L) + 719_468
            val era = z.floorDiv(146_097L)
            val doe = z - era * 146_097
            val yoe = (doe - doe / 1460 + doe / 36_524 - doe / 146_096) / 365
            val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
            val mp = (5 * doy + 2) / 153
            val m = if (mp < 10) mp + 3 else mp - 9
            val y = yoe + era * 400 + if (m <= 2) 1 else 0
            return "$y-${m.toString().padStart(2, '0')}"
        }

        val DEFAULT_CATEGORIES = mapOf(
            "Images" to setOf("jpg", "jpeg", "png", "gif", "webp", "heic", "bmp", "svg"),
            "Videos" to setOf("mp4", "mkv", "mov", "webm", "avi", "3gp"),
            "Audio" to setOf("mp3", "m4a", "wav", "ogg", "flac", "aac", "opus"),
            "Documents" to setOf("pdf", "doc", "docx", "txt", "md", "rtf", "odt", "pages"),
            "Spreadsheets" to setOf("xls", "xlsx", "csv", "ods", "numbers"),
            "Slides" to setOf("ppt", "pptx", "odp", "key"),
            "Archives" to setOf("zip", "rar", "7z", "tar", "gz"),
            "APKs" to setOf("apk", "apks", "xapk"),
        )

        /** On a computer: the same kinds, with Mac and Windows installers in place of Android ones. */
        val DESKTOP_CATEGORIES = DEFAULT_CATEGORIES - "APKs" +
            ("Installers" to setOf("dmg", "pkg", "exe", "msi", "msix", "appx", "deb", "rpm", "apk"))
    }
}

/**
 * What a folder Quick sort found nothing to move in holds. [kinds] counts files by kind,
 * biggest first. [moreThan] is true when there were more files than were counted.
 */
data class TidyCheck(
    val filesInFolders: Int,
    val moreThan: Boolean,
    val folders: Int,
    val hidden: Int,
    val sortedBefore: Boolean,
    val kinds: List<Pair<String, Int>>,
)
