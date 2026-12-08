package dev.fileagent.rules

import dev.fileagent.agent.Plan
import dev.fileagent.agent.PlannedAction
import dev.fileagent.fs.FileSystemGateway
import dev.fileagent.fs.join

/**
 * No-LLM sorter for background runs: files in [sourceDir] go into
 * [sourceDir]/Sorted/<Category>. Fast, free, predictable.
 */
class RuleSorter(
    private val fs: FileSystemGateway,
    private val categories: Map<String, Set<String>> = DEFAULT_CATEGORIES,
    private val minAgeMillis: Long = 60 * 60 * 1000L, // skip files still downloading
) {
    fun plan(sourceDir: String, nowMillis: Long): Plan {
        val sortedRoot = join(sourceDir, "Sorted")
        val actions = mutableListOf<PlannedAction>()
        val madeDirs = mutableSetOf<String>()
        val taken = mutableSetOf<String>()

        if (!fs.exists(sortedRoot)) {
            actions += PlannedAction.Mkdir(sortedRoot, "Sorted root")
            madeDirs += sortedRoot
        }

        fs.list(sourceDir)
            .filter { !it.isDir && !it.name.startsWith(".") }
            .filter { nowMillis - it.modifiedMillis >= minAgeMillis }
            .forEach { file ->
                val category = categories.entries.firstOrNull { file.extension in it.value }?.key ?: "Other"
                val dir = join(sortedRoot, category)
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
