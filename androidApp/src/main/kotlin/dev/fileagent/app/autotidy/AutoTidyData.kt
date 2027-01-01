package dev.fileagent.app.autotidy

import dev.fileagent.agent.Plan
import dev.fileagent.agent.PlanExecutor
import dev.fileagent.agent.PlannedAction
import dev.fileagent.app.data.UndoHistory
import dev.fileagent.fs.FileSystemGateway
import dev.fileagent.rules.RuleSorter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/** A folder Auto-tidy sorts every evening. [path] is a place path like "Download" or "Download/Telegram". */
data class TidyFolder(val path: String, val byMonth: Boolean = false)

/** What one run did in one folder: [moved] files, and how many went [into] each folder (by name). */
data class TidyGroup(val folder: String, val moved: Int, val into: List<Pair<String, Int>>)

/**
 * The last run that moved something, for the Home card and the notification. [at] is the run's
 * time, which is also its undo batch's time, so Undo can find it.
 */
data class TidyReport(val at: Long, val groups: List<TidyGroup>, val seen: Boolean = false) {
    val total: Int get() = groups.sumOf { it.moved }
}

/** One run's plan across every folder, and what it will do per folder. */
data class AutoTidyPlan(val plan: Plan, val groups: List<TidyGroup>) {
    val moves: Int get() = groups.sumOf { it.moved }
}

/**
 * Plans one run over [folders]: by kind into <folder>/Sorted/<Kind>, or by month into <folder>/<yyyy-MM>.
 * Folders that are gone, or have nothing new, are skipped. Every folder lands in one plan, so one Undo
 * puts the whole run back.
 */
fun planAutoTidy(fs: FileSystemGateway, folders: List<TidyFolder>, nowMillis: Long, minAgeMillis: Long = 60 * 60 * 1000L): AutoTidyPlan {
    // Month folders follow the phone's calendar, not UTC: a photo from 00:30 on 1 July is July's.
    val zone = java.util.TimeZone.getDefault()
    val sorter = RuleSorter(fs, minAgeMillis = minAgeMillis, zoneOffsetMillis = { zone.getOffset(it).toLong() })
    val actions = mutableListOf<PlannedAction>()
    for (f in folders) {
        val plan = runCatching { if (fs.exists(f.path)) sorter.plan(f.path, nowMillis, f.byMonth) else null }.getOrNull() ?: continue
        if (plan.actions.none { it is PlannedAction.Move }) continue
        actions += plan.actions
    }
    val groups = tidyGroups(folders, actions.filterIsInstance<PlannedAction.Move>())
    return AutoTidyPlan(Plan(AUTO_TIDY_REQUEST, "Tidied ${groups.sumOf { it.moved }} files", actions), groups)
}

/** The request name Auto-tidy's runs carry in the undo history. */
const val AUTO_TIDY_REQUEST = "Auto-tidy"

/** [moves] counted per tidied folder, and per folder they went into, biggest first. */
fun tidyGroups(folders: List<TidyFolder>, moves: List<PlannedAction.Move>): List<TidyGroup> = folders.mapNotNull { f ->
    val mine = moves.filter { it.from.substringBeforeLast('/') == f.path }
    if (mine.isEmpty()) return@mapNotNull null
    val into = mine.groupingBy { it.to.substringBeforeLast('/').substringAfterLast('/') }.eachCount()
        .entries.sortedByDescending { it.value }.map { it.key to it.value }
    TidyGroup(f.path, mine.size, into)
}

/** Where the folders and the last report are kept. */
interface AutoTidyStore {
    fun loadFolders(): List<TidyFolder>

    fun saveFolders(folders: List<TidyFolder>)

    fun loadReport(): TidyReport?

    fun saveReport(report: TidyReport?)
}

/**
 * Auto-tidy's folders and its last report, shared by Settings, Files, Home and the evening job.
 * Off by default: no folders until the person turns one on.
 */
class AutoTidyRepository(private val store: AutoTidyStore) {
    private val _folders = MutableStateFlow(store.loadFolders())
    val folders: StateFlow<List<TidyFolder>> = _folders.asStateFlow()
    private val _report = MutableStateFlow(store.loadReport())
    val report: StateFlow<TidyReport?> = _report.asStateFlow()

    /** Called after the folders change, to schedule or cancel the evening job. */
    var onFoldersChanged: (List<TidyFolder>) -> Unit = {}

    @Synchronized
    fun setOn(path: String, on: Boolean, byMonth: Boolean = false) {
        val now = _folders.value
        val next = if (on) {
            if (now.any { it.path == path }) now else now + TidyFolder(path, byMonth)
        } else {
            now.filterNot { it.path == path }
        }
        if (next != now) setFolders(next)
    }

    @Synchronized
    fun setByMonth(path: String, byMonth: Boolean) {
        setFolders(_folders.value.map { if (it.path == path) it.copy(byMonth = byMonth) else it })
    }

    private fun setFolders(next: List<TidyFolder>) {
        store.saveFolders(next)
        _folders.value = next
        onFoldersChanged(next)
    }

    @Synchronized
    fun setReport(report: TidyReport?) {
        store.saveReport(report)
        _report.value = report
    }

    /** Hides the Home card. The report stays for the notification's Undo. */
    fun markSeen() {
        val r = _report.value ?: return
        if (!r.seen) setReport(r.copy(seen = true))
    }

    companion object {
        fun foldersToJson(folders: List<TidyFolder>): String = JSONArray().apply {
            folders.forEach { put(JSONObject().put("path", it.path).put("byMonth", it.byMonth)) }
        }.toString()

        fun foldersFromJson(text: String?): List<TidyFolder> = runCatching {
            val arr = JSONArray(text ?: return emptyList())
            (0 until arr.length()).map { arr.getJSONObject(it) }.map { TidyFolder(it.getString("path"), it.optBoolean("byMonth")) }
        }.getOrDefault(emptyList())

        fun reportToJson(r: TidyReport): String = JSONObject().put("at", r.at).put("seen", r.seen).put(
            "groups",
            JSONArray().apply {
                r.groups.forEach { g ->
                    put(
                        JSONObject().put("folder", g.folder).put("moved", g.moved).put(
                            "into",
                            JSONArray().apply { g.into.forEach { (name, n) -> put(JSONObject().put("name", name).put("n", n)) } },
                        ),
                    )
                }
            },
        ).toString()

        fun reportFromJson(text: String?): TidyReport? = runCatching {
            val o = JSONObject(text ?: return null)
            val groups = o.getJSONArray("groups").let { arr ->
                (0 until arr.length()).map { arr.getJSONObject(it) }.map { g ->
                    val into = g.getJSONArray("into").let { a -> (0 until a.length()).map { a.getJSONObject(it) }.map { it.getString("name") to it.getInt("n") } }
                    TidyGroup(g.getString("folder"), g.getInt("moved"), into)
                }
            }
            TidyReport(o.getLong("at"), groups, o.optBoolean("seen"))
        }.getOrNull()
    }
}

/** File work Auto-tidy's screens need. */
interface AutoTidyFiles {
    /** Phone folders Auto-tidy can be turned on for (the saved phone places). */
    fun candidates(): List<String>

    /** True when [path] holds only pictures and videos, so By month suits it. */
    fun photosOnly(path: String): Boolean

    /**
     * Puts the run made at [at] back, and returns how many files went back. Null when that change can't be
     * undone any more (already undone, too old to be in the undo history, or every file has gone since).
     */
    fun undo(at: Long): Int?
}

/** Undoes the run made at [at] from the shared [history]. See [AutoTidyFiles.undo]. */
fun undoTidy(history: UndoHistory, fs: () -> FileSystemGateway, at: Long, nowMillis: Long): Int? {
    val batch = history.take(at) ?: return null
    val stuck = try {
        val result = PlanExecutor(fs()).undoKeeping(batch, nowMillis)
        result.left?.let(history::giveBack) // the chat's Undo can try what is stuck again
        result.problems.size
    } catch (e: Exception) {
        history.giveBack(batch) // nothing was put back: keep it for another try
        throw e
    }
    // Files deleted or moved by hand since the run have nothing to put back.
    return (batch.done.count { it is PlannedAction.Move } - stuck).takeIf { it > 0 }
}
