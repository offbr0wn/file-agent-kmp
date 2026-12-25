package dev.fileagent.desktop.ui

import androidx.compose.runtime.Composable
import dev.fileagent.agent.readableSize
import dev.fileagent.desktop.res.Res
import dev.fileagent.desktop.res.today
import dev.fileagent.desktop.res.yesterday
import dev.fileagent.fs.FileEntry
import dev.fileagent.rules.RuleSorter
import org.jetbrains.compose.resources.stringResource
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** What a file looks like in the list. Follows the folders Quick sort uses. */
enum class FileKind {
    Images,
    Documents,
    Videos,
    Archives,
    Installers,
    Other,
    ;

    companion object {
        private val byExtension: Map<String, FileKind> = RuleSorter.DESKTOP_CATEGORIES.flatMap { (category, extensions) ->
            val kind = when (category) {
                "Spreadsheets", "Slides" -> Documents
                else -> entries.find { it.name == category } ?: Other
            }
            extensions.map { it to kind }
        }.toMap()

        fun of(name: String): FileKind = byExtension[name.substringAfterLast('.', "").lowercase()] ?: Other
    }
}

/** "48 MB", not "48.0 MB", and "880 KB", not "880.6 KB". */
fun sizeLabel(bytes: Long): String = readableSize(bytes).replace(".0 ", " ").replace(tenthsOfKb, " KB")

private val tenthsOfKb = Regex("\\.\\d KB")

fun List<FileEntry>.totalSize(): Long = sumOf { if (it.isDir) 0L else it.sizeBytes }

/** "1,780" */
fun grouped(count: Int): String = String.format(Locale.UK, "%,d", count)

/** "Downloads › Sorted › Images" */
fun pathLabel(path: String): String = path.split('/').joinToString(" › ")

private val dayAndMonth = DateTimeFormatter.ofPattern("d MMM")
private val withYear = DateTimeFormatter.ofPattern("d MMM yyyy")

/** "Today", "Yesterday", "18 Dec", or "18 Dec 2024" for another year. */
@Composable
fun dayLabel(millis: Long, today: LocalDate = LocalDate.now()): String {
    if (millis <= 0) return ""
    val day = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate()
    return when {
        day == today -> stringResource(Res.string.today)
        day == today.minusDays(1) -> stringResource(Res.string.yesterday)
        day.year == today.year -> dayAndMonth.format(day)
        else -> withYear.format(day)
    }
}
