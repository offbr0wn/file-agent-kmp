package dev.fileagent.app.autotidy

import android.content.SharedPreferences
import dev.fileagent.agent.PlanExecutor
import dev.fileagent.app.AppGraph
import dev.fileagent.app.PlaceType
import dev.fileagent.rules.RuleSorter

/** Keeps Auto-tidy's folders and last report in the app's preferences. */
class PrefsAutoTidyStore(private val prefs: SharedPreferences) : AutoTidyStore {
    override fun loadFolders(): List<TidyFolder> {
        val saved = prefs.getString(FOLDERS, null)
        if (saved != null) return AutoTidyRepository.foldersFromJson(saved)
        // Anyone who had the old "Daily auto-sort" on keeps Download sorted by kind.
        return if (prefs.getBoolean(OLD_AUTO_SORT, false)) listOf(TidyFolder("Download")) else emptyList()
    }

    override fun saveFolders(folders: List<TidyFolder>) {
        prefs.edit().putString(FOLDERS, AutoTidyRepository.foldersToJson(folders)).remove(OLD_AUTO_SORT).apply()
    }

    override fun loadReport(): TidyReport? = AutoTidyRepository.reportFromJson(prefs.getString(REPORT, null))

    override fun saveReport(report: TidyReport?) {
        prefs.edit().apply { if (report == null) remove(REPORT) else putString(REPORT, AutoTidyRepository.reportToJson(report)) }.apply()
    }

    private companion object {
        const val FOLDERS = "auto_tidy_folders"
        const val REPORT = "auto_tidy_report"
        const val OLD_AUTO_SORT = "auto_sort"
    }
}

/** Auto-tidy's file work over the saved places. */
class GraphAutoTidyFiles(private val graph: AppGraph) : AutoTidyFiles {
    override fun candidates(): List<String> = graph.placesRepository.places.value.filter { it.type == PlaceType.Local }.map { it.name }

    override fun photosOnly(path: String): Boolean = runCatching { RuleSorter(graph.placesFs()).photosOnly(path) }.getOrDefault(false)

    override fun undo(at: Long): Boolean {
        val batch = graph.undoHistory.take(at) ?: return false
        try {
            PlanExecutor(graph.placesFs()).undo(batch, System.currentTimeMillis())
        } catch (e: Exception) {
            graph.undoHistory.add(batch) // nothing was put back: keep it for another try
            throw e
        }
        return true
    }
}
