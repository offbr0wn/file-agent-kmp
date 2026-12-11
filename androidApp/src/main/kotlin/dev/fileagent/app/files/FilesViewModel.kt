package dev.fileagent.app.files

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.fileagent.agent.PlannedAction
import dev.fileagent.agent.freeName
import dev.fileagent.agent.unzipFolderFor
import dev.fileagent.agent.zipNameFor
import dev.fileagent.app.AppGraph
import dev.fileagent.app.data.FileWorkRunner
import dev.fileagent.app.data.UndoHistory
import dev.fileagent.app.mvi.MviViewModel
import dev.fileagent.fs.FileEntry
import dev.fileagent.fs.join
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * A plain file manager over the saved places. Every change runs through the same executor as
 * chat plans and lands in the shared [UndoHistory], so Undo works from either place.
 */
class FilesViewModel(
    private val repo: FilesRepository,
    private val undo: UndoHistory,
    private val work: FileWorkRunner,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    /** Where search and Recently added are worked out, so typing never waits on them. */
    private val compute: CoroutineDispatcher = Dispatchers.Default,
    private val now: () -> Long = System::currentTimeMillis,
) : MviViewModel<FilesState, FilesIntent, FilesEffect>(FilesState()) {

    override fun onIntent(intent: FilesIntent) {
        when (intent) {
            FilesIntent.Opened -> {
                setState { copy(picked = emptySet(), note = null, undoAt = null) }
                indexedAt = 0L
                // Same folder again: keep its list on screen while it's read again, rather than blanking it.
                browse(current.path, keepEntries = true)
            }
            is FilesIntent.OpenAt -> {
                setState { copy(picked = emptySet(), note = null, undoAt = null) }
                indexedAt = 0L
                browse(intent.path, keepEntries = true)
            }
            is FilesIntent.Browse -> browse(intent.path)
            FilesIntent.Refresh -> refresh()
            FilesIntent.Back -> when {
                current.picking -> setState { copy(picked = emptySet()) }
                current.atRoot && current.searching -> setState { copy(query = "", find = null, found = null, everywhere = false) }
                current.atRoot -> sendEffect(FilesEffect.Close)
                else -> browse(current.path.substringBeforeLast('/', ""))
            }
            is FilesIntent.TogglePick -> setState {
                copy(picked = if (intent.path in picked) picked - intent.path else picked + intent.path)
            }
            FilesIntent.ClearPicks -> setState { copy(picked = emptySet()) }
            FilesIntent.PickAll -> setState { copy(picked = shown.orEmpty().map { it.path }.toSet()) }
            FilesIntent.Cut -> setState { copy(clip = picked.toList(), picked = emptySet(), note = null, undoAt = null) }
            FilesIntent.CancelClip -> setState { copy(clip = emptyList()) }
            FilesIntent.Paste -> paste()
            is FilesIntent.SetClipMode -> setState { copy(clipMode = intent.mode) }
            FilesIntent.BinPicked -> {
                val picked = current.picked.toList()
                if (picked.isNotEmpty()) run("Moving", "in bin", picked.map { PlannedAction.Delete(it, "Deleted in Files") })
            }
            FilesIntent.ZipPicked -> zipPicked()
            is FilesIntent.StartRename -> setState { copy(nameDialog = NameDialog.Rename(intent.path)) }
            FilesIntent.StartNewFolder -> setState { copy(nameDialog = NameDialog.NewFolder()) }
            FilesIntent.NameEdited -> setState {
                copy(nameDialog = nameDialog?.let { d -> if (d.problem == null) d else d.clearProblem() })
            }
            is FilesIntent.SubmitName -> submitName(intent.name)
            FilesIntent.CloseNameDialog -> setState { copy(nameDialog = null) }
            FilesIntent.Undo -> undoLast()
            is FilesIntent.SetSort -> setState { copy(sort = intent.sort) }
            is FilesIntent.SetKind -> setState { copy(kind = if (intent.kind == kind) null else intent.kind, picked = emptySet()) }
            FilesIntent.ToggleGrid -> setState { copy(grid = !grid) }
            FilesIntent.TidyHere -> if (!current.atRoot) sendEffect(FilesEffect.TidyFolder(current.path))
            is FilesIntent.Search -> {
                val was = current.query
                setState { copy(query = intent.query) }
                // While typing, wait for a short pause before looking, so each key press stays instant.
                // Clearing the box, or a first letter, answers straight away.
                refreshFound(pause = intent.query.isNotBlank() && was.isNotBlank())
            }
            is FilesIntent.Find -> {
                setState { copy(find = if (find == intent.filter) null else intent.filter, everywhere = false) }
                walkScope()
            }
            FilesIntent.ClearSearch -> {
                setState { copy(query = "", find = null, found = null, everywhere = false) }
                walkScope()
            }
            is FilesIntent.SetScope -> if (intent.names != current.scope) {
                setState { copy(scope = intent.names, everywhere = false, showUnticked = false) }
                walkScope()
            }
            is FilesIntent.ShowUnticked -> setState { copy(showUnticked = intent.show) }
            FilesIntent.LookEverywhere -> {
                setState { copy(everywhere = true) }
                walkScope()
            }
            FilesIntent.SharePicked -> {
                val files = current.entries.orEmpty().filter { !it.isDir && it.path in current.picked }.map { it.path }
                if (files.isNotEmpty()) {
                    sendEffect(FilesEffect.Share(files))
                    setState { copy(picked = emptySet()) }
                }
            }
        }
    }

    /** Every file in each place looked through so far, by place name, for search, quick filters and Recently added. */
    private val index = mutableMapOf<String, List<Indexed>>()

    /** The search being worked out now; a newer one cancels it, so old results never land. */
    private var findJob: Job? = null
    private var recentJob: Job? = null
    private val walking = mutableSetOf<String>()

    /** Places in [index] to walk again; what they had keeps showing until the new walk lands. */
    private val stale = mutableSetOf<String>()
    private var places: List<FileEntry> = emptyList()
    private var indexedAt = 0L

    /** Bumped when [index] is thrown away, so a walk that was still running doesn't fill it with old files. */
    private var generation = 0

    /**
     * Counts what is in each place, and looks through the places search uses again when the home
     * opens and the last look is over a minute old. Places that aren't ticked aren't walked at all.
     */
    private fun loadHome(found: List<FileEntry>) {
        places = found
        setState { copy(placeNames = found.map { it.name }) }
        if (indexedAt > 0 && now() - indexedAt < INDEX_MAX_AGE_MS) {
            walkScope()
            return
        }
        indexedAt = now()
        // Look again, but keep showing what we had (recently added, search) until each place is
        // walked, so the home doesn't empty and refill every time Files opens.
        stale += index.keys
        walking.clear()
        generation++
        viewModelScope.launch {
            val counts = mutableMapOf<String, Int>()
            for (place in found) {
                withContext(io) { runCatching { repo.list(place.path).size }.getOrNull() }?.let { counts[place.name] = it }
                setState { copy(counts = counts.toMap()) }
            }
        }
        walkScope()
    }

    /** Walks the places being looked in that haven't been walked yet, then updates what's shown. */
    private fun walkScope() {
        val gen = generation
        val todo = places.filter { it.name in current.lookingIn && (it.name !in index || it.name in stale) && it.name !in walking }
        refreshShown()
        if (todo.isEmpty()) {
            if (walking.isEmpty()) setState { copy(indexing = false) }
            return
        }
        walking += todo.map { it.name }
        setState { copy(indexing = true) }
        viewModelScope.launch {
            for (place in todo) {
                // Lower-cased names and kinds are worked out once here, not on every key press.
                val files = withContext(io) { repo.walk(place.path, WALK_MAX).map(::Indexed) }
                if (gen != generation) return@launch
                walking -= place.name
                stale -= place.name
                index[place.name] = files
                refreshShown()
            }
            setState { copy(indexing = walking.isNotEmpty()) }
        }
    }

    /** Recently added and the search results, from the places being looked in. */
    private fun refreshShown() {
        val looked = lookedIn()
        recentJob?.cancel()
        // Newest few in one pass, off the main thread: going through thousands of files here
        // held up the page sliding in.
        recentJob = viewModelScope.launch {
            val recent = withContext(compute) { newest(looked, RECENT) }
            setState { copy(recent = recent) }
        }
        refreshFound()
    }

    /** The indexed files of each place being looked in. Each list is never changed once stored. */
    private fun lookedIn(): List<List<Indexed>> = current.lookingIn.mapNotNull { index[it] }

    /**
     * Works out the search results off the main thread. With [pause], waits a moment first so
     * fast typing only searches once. A newer call cancels this one.
     */
    private fun refreshFound(pause: Boolean = false) {
        val st = current
        findJob?.cancel()
        if (!st.searching) {
            setState { copy(found = null) }
            return
        }
        val looked = lookedIn()
        val words = st.query.trim().lowercase()
        val filter = st.find
        findJob = viewModelScope.launch {
            if (pause) delay(TYPING_PAUSE_MS)
            val hits = withContext(compute) { search(looked, words, filter) }
            // Back or Clear may have ended this search while it ran.
            setState { if (searching && find == filter && query.trim().lowercase() == words) copy(found = hits) else this }
        }
    }

    /** Bumped for every [Landing] and [Refreshed], so the screen plays each one once. */
    private var lastId = 0L

    /**
     * Opens [path]. Keeps the result line when [keepNote], so it shows after a change. With
     * [keepEntries], looking again at the folder already open keeps its list on screen until the
     * new one is read, so rows can move into place rather than blink.
     */
    private fun browse(path: String, keepNote: Boolean = false, keepEntries: Boolean = false) {
        val p = path.trim('/')
        setState {
            val same = p == this.path
            copy(
                path = p,
                entries = if (keepEntries && same) entries else null,
                error = null,
                picked = emptySet(),
                note = if (keepNote) note else null,
                undoAt = if (keepNote) undoAt else null,
                landing = if (same) landing else null,
                refreshed = if (same) refreshed else null,
            )
        }
        viewModelScope.launch {
            val r = withContext(io) { runCatching { repo.list(p) } }
            setState {
                if (this.path != p) {
                    this
                } else {
                    copy(
                        entries = r.getOrDefault(emptyList()),
                        error = r.exceptionOrNull()?.let { e -> e.message ?: "Can't open this folder" } ?: error,
                    )
                }
            }
            if (p.isEmpty()) r.getOrNull()?.let(::loadHome)
        }
    }

    /** Pull to refresh: reads the open folder again and says which files are new. */
    private fun refresh() {
        val st = current
        if (st.atRoot || st.refreshing || st.busy != null) return
        val p = st.path
        val before = st.entries.orEmpty().map { it.path }.toSet()
        setState { copy(refreshing = true, error = null) }
        viewModelScope.launch {
            val r = withContext(io) { runCatching { repo.list(p) } }
            setState {
                if (this.path != p) {
                    copy(refreshing = false)
                } else {
                    val list = r.getOrNull()
                    val fresh = list.orEmpty().map { it.path }.filter { it !in before }.toSet()
                    copy(
                        refreshing = false,
                        entries = list ?: entries,
                        error = r.exceptionOrNull()?.let { e -> e.message ?: "Can't open this folder" },
                        refreshed = if (list != null) Refreshed(++lastId, fresh.size) else refreshed,
                        landing = if (fresh.isNotEmpty()) Landing(++lastId, LandingWhy.Refreshed, fresh) else landing,
                    )
                }
            }
        }
    }

    /** What arrived in the open folder after [done] ran, for the rows' landing. */
    private fun landingFor(done: List<PlannedAction>, renaming: Boolean): Landing? {
        val here = current.path
        val moves = done.filterIsInstance<PlannedAction.Move>().filter { it.to.substringBeforeLast('/', "") == here }
        if (moves.isEmpty()) return null
        return Landing(
            ++lastId,
            if (renaming) LandingWhy.Renamed else LandingWhy.Moved,
            moves.map { it.to }.toSet(),
            if (renaming) moves.associate { it.to to it.from } else emptyMap(),
        )
    }

    private fun paste() {
        val st = current
        if (st.atRoot || st.clip.isEmpty()) return
        if (st.clipMode == ClipMode.Copy) {
            // Copies into the same folder get a "(2)" name; files the same as one already there are skipped.
            val copies = st.clip.map { PlannedAction.Copy(it, join(st.path, it.substringAfterLast('/')), "Copied in Files") }
            setState { copy(clip = emptyList()) }
            return pack("Copying", copies)
        }
        val moves = st.clip
            .filter { it.substringBeforeLast('/', "") != st.path }
            .map { PlannedAction.Move(it, join(st.path, it.substringAfterLast('/')), "Moved in Files") }
        setState { copy(clip = emptyList()) }
        if (moves.isNotEmpty()) run("Moving", "moved", moves)
    }

    private fun submitName(raw: String) {
        val dialog = current.nameDialog ?: return
        val name = raw.trim()
        val problem = nameProblem(name) ?: if (dialog is NameDialog.NewFolder && current.atRoot) "Open a place first" else null
        if (problem != null) {
            setState { copy(nameDialog = dialog.withProblem(problem)) }
            return
        }
        setState { copy(nameDialog = null) }
        when (dialog) {
            is NameDialog.Rename -> {
                val to = join(dialog.path.substringBeforeLast('/', ""), name)
                if (to != dialog.path) run(RENAMING, "renamed", listOf(PlannedAction.Move(dialog.path, to, "Renamed in Files")))
            }
            is NameDialog.NewFolder ->
                run("Making folder", "folder made", listOf(PlannedAction.Mkdir(join(current.path, name), "Made in Files")))
            is NameDialog.Zip -> {
                val dir = dialog.paths.first().substringBeforeLast('/', "")
                val file = if (name.endsWith(".zip", ignoreCase = true)) name else "$name.zip"
                val to = freeName(join(dir, file)) { taken(it) }
                pack("Zipping", listOf(PlannedAction.Zip(dialog.paths, to, "Zipped in Files")))
            }
        }
    }

    /** True when [path] is already in the open folder's list. Files only knows what it has listed. */
    private fun taken(path: String): Boolean = current.entries.orEmpty().any { it.path == path }

    /** One picked zip unzips into a new folder; anything else asks for the new zip's name first. */
    private fun zipPicked() {
        val picked = current.picked.toList()
        if (picked.isEmpty() || current.busy != null) return
        val one = current.entries.orEmpty().firstOrNull { it.path == picked.singleOrNull() }
        if (one != null && !one.isDir && one.extension == "zip") {
            val to = freeName(unzipFolderFor(one.path)) { taken(it) }
            pack("Unzipping", listOf(PlannedAction.Unzip(one.path, to, "Unzipped in Files")))
            return
        }
        // One item: named after it. Several: named after the folder they are in.
        val suggested = if (picked.size == 1) {
            zipNameFor(picked.first())
        } else {
            zipNameFor(picked.first().substringBeforeLast('/', "").ifBlank { "Files" })
        }.removeSuffix(".zip")
        setState { copy(nameDialog = NameDialog.Zip(picked, suggested)) }
    }

    /**
     * A zip, unzip or copy from Files: a percent in the busy line, held open by the foreground
     * service, and Undo like every other change. Tapping Stop isn't offered here; the chat has it.
     */
    private fun pack(verb: String, actions: List<PlannedAction>) {
        if (current.busy != null || actions.isEmpty()) return
        val action = actions.first()
        indexedAt = 0L
        setState { copy(busy = "$verb…", note = null, undoAt = null, error = null, picked = emptySet()) }
        work.run("$verb…", onFailure = { setState { copy(busy = null) } }) {
            var lastPct = -1
            val result = withContext(io) {
                repo.pack(actions, now()) { done, total ->
                    val pct = if (total > 0) (done * 100 / total).toInt().coerceIn(0, 100) else 0
                    if (pct != lastPct) {
                        lastPct = pct
                        setState { copy(busy = "$verb · $pct%") }
                    }
                }
            }
            if (result.batch.changesFiles) undo.add(result.batch)
            val why = result.failures.firstOrNull()?.second?.take(90)
            val made = when (action) {
                is PlannedAction.Zip -> setOf(action.to)
                is PlannedAction.Unzip -> setOf(action.to)
                is PlannedAction.Copy -> result.batch.done.filterIsInstance<PlannedAction.Copy>().flatMap { it.made }.toSet()
                else -> emptySet()
            }
            val copied = result.batch.done.count { it is PlannedAction.Copy }
            setState {
                copy(
                    busy = null,
                    undoAt = result.batch.appliedAtMillis.takeIf { result.batch.changesFiles },
                    landing = if (why == null && made.isNotEmpty()) Landing(++lastId, LandingWhy.Moved, made) else landing,
                    note = when {
                        why != null -> null
                        action is PlannedAction.Zip -> "Zipped"
                        action is PlannedAction.Unzip -> "Unzipped"
                        copied == 0 -> if (result.skipped > 0) "Already here" else null
                        else -> buildString {
                            append("Copied $copied here, originals kept")
                            if (result.skipped > 0) append(", ${result.skipped} already here")
                        }
                    },
                    error = why?.let { w ->
                        when (action) {
                            is PlannedAction.Zip -> "Couldn't zip: $w"
                            is PlannedAction.Unzip -> "Couldn't unzip: $w"
                            else -> "Couldn't copy: $w"
                        }
                    },
                )
            }
            val err = current.error
            browse(current.path, keepNote = true, keepEntries = true)
            if (err != null) setState { copy(error = err) }
            err ?: current.note ?: "Done"
        }
    }

    /** Runs file manager changes through the same executor as plans, so Undo works. */
    private fun run(verb: String, doneWord: String, actions: List<PlannedAction>) {
        if (current.busy != null) return
        indexedAt = 0L // files moved: look again next time the home opens
        val total = actions.size
        setState { copy(busy = if (total > 1) "$verb 1 of $total" else verb, note = null, undoAt = null, error = null) }
        work.run(if (total > 1) "$verb $total files…" else "$verb…", onFailure = { setState { copy(busy = null) } }) {
            val result = withContext(io) {
                repo.apply(actions, now()) { i, n -> if (n > 1) setState { copy(busy = "$verb ${i + 1} of $n") } }
            }
            val done = result.batch.done.size
            if (result.batch.changesFiles) undo.add(result.batch)
            val why = result.failures.firstOrNull()?.second?.take(90)
            setState {
                copy(
                    busy = null,
                    undoAt = result.batch.appliedAtMillis.takeIf { result.batch.changesFiles },
                    landing = landingFor(result.batch.done, renaming = verb == RENAMING) ?: landing,
                    note = when {
                        done == 0 -> null
                        total == 1 -> doneWord.replaceFirstChar { c -> c.uppercase() }
                        else -> "$done $doneWord"
                    },
                    error = why?.let { w -> "${result.failures.size} failed: $w" },
                )
            }
            val err = current.error
            browse(current.path, keepNote = true, keepEntries = true)
            if (err != null) setState { copy(error = err) }
            err ?: current.note ?: "Done"
        }
    }

    /** Puts back the change the result line is about, and only that one. */
    private fun undoLast() {
        val at = current.undoAt
        val last = at?.let { undo.take(it) }
        if (last == null) {
            // Already undone (in the chat, say) or nothing to undo: just close the line.
            setState { copy(note = null, undoAt = null) }
            return
        }
        indexedAt = 0L
        work.run("Putting files back…", onFailure = {
            undo.add(last)
            setState { copy(busy = null) }
        }) {
            val problems = withContext(io) { repo.undo(last) }
            setState { copy(note = null, undoAt = null) }
            browse(current.path, keepEntries = true)
            if (problems.isNotEmpty()) setState { copy(error = "${problems.size} could not be put back") }
            if (problems.isEmpty()) "Undid it" else "${problems.size} could not be put back"
        }
    }

    /** The [n] most recently changed files, newest first, without sorting the whole list. */
    private fun newest(places: List<List<Indexed>>, n: Int): List<FileEntry> {
        val top = ArrayList<FileEntry>(n + 1)
        for (place in places) for (x in place) {
            val f = x.entry
            if (top.size == n && f.modifiedMillis <= top[n - 1].modifiedMillis) continue
            var i = top.size
            while (i > 0 && top[i - 1].modifiedMillis < f.modifiedMillis) i--
            top.add(i, f)
            if (top.size > n) top.removeAt(n)
        }
        return top
    }

    companion object {
        private const val RENAMING = "Renaming"
        private const val WALK_MAX = 5_000
        private const val RECENT = 5
        private const val MAX_FOUND = 200
        private const val BIG_FILE = 100L * 1024 * 1024
        private const val INDEX_MAX_AGE_MS = 60_000L

        /** How long typing has to pause before the search runs. Short enough to feel instant. */
        internal const val TYPING_PAUSE_MS = 120L

        /**
         * Files in [places] whose name holds [words] (already lower-case), narrowed by [filter],
         * newest (or largest) first, at most [MAX_FOUND]. Only the best [MAX_FOUND] are kept in
         * order, so a search matching thousands of files doesn't sort them all.
         */
        private fun search(places: List<List<Indexed>>, words: String, filter: FindFilter?): List<FileEntry> {
            val byBig = filter == FindFilter.BigFiles
            val rank: (FileEntry) -> Long = if (byBig) { f -> f.sizeBytes } else { f -> f.modifiedMillis }
            val top = ArrayList<FileEntry>(MAX_FOUND + 1)
            for (place in places) for (x in place) {
                if (words.isNotEmpty() && words !in x.lower) continue
                when {
                    filter == null -> Unit
                    byBig -> if (x.entry.sizeBytes < BIG_FILE) continue
                    else -> if (x.kind != filter.kind) continue
                }
                val r = rank(x.entry)
                if (top.size == MAX_FOUND && r <= rank(top[MAX_FOUND - 1])) continue
                // Ties keep the order they were found in, as the old stable sort did.
                var i = top.size
                while (i > 0 && rank(top[i - 1]) < r) i--
                top.add(i, x.entry)
                if (top.size > MAX_FOUND) top.removeAt(MAX_FOUND)
            }
            return top
        }

        /** Builds it from the app's graph, for `viewModel(factory = FilesViewModel.Factory)`. */
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val graph = AppGraph.get(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]!!)
                FilesViewModel(graph.filesRepository, graph.undoHistory, graph.fileWork)
            }
        }

        /** Why [name] can't be a file or folder name, or null when it can. */
        fun nameProblem(name: String): String? = when {
            name.isEmpty() -> "Type a name"
            name.any { it in "/\\:*?\"<>|" } -> "Don't use / \\ : * ? \" < > |"
            name == "." || name == ".." -> "Pick another name"
            else -> null
        }
    }
}

private fun NameDialog.withProblem(problem: String): NameDialog = when (this) {
    is NameDialog.Rename -> copy(problem = problem)
    is NameDialog.NewFolder -> copy(problem = problem)
    is NameDialog.Zip -> copy(problem = problem)
}

private fun NameDialog.clearProblem(): NameDialog = when (this) {
    is NameDialog.Rename -> copy(problem = null)
    is NameDialog.NewFolder -> copy(problem = null)
    is NameDialog.Zip -> copy(problem = null)
}

/** A walked file with what search compares, worked out once when the place is walked. */
private class Indexed(val entry: FileEntry) {
    val lower: String = entry.name.lowercase()
    val kind: FileKind? = FileKind.of(entry.name)
}
