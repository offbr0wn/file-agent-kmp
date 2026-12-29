package dev.fileagent.agent

import dev.fileagent.fs.FileEntry
import dev.fileagent.fs.FileSystemGateway
import dev.fileagent.fs.parentOf
import dev.fileagent.llm.AssistantTurn
import dev.fileagent.llm.LlmClient
import dev.fileagent.llm.ToolCall
import dev.fileagent.llm.ToolSpec
import kotlinx.coroutines.delay
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import kotlin.coroutines.cancellation.CancellationException

/**
 * Looks inside photos, videos and music for the AI. The app provides it (Android media tools).
 */
interface MediaInspector {
    /** Details like size in pixels, length, frame rate, camera, date taken. Null if not a media file. */
    suspend fun details(path: String): String?

    /** Pictures of the file: the photo itself, or a few frames from across a video. Empty if it can't. */
    suspend fun look(path: String): List<FileAgent.ImageInput>
}

/**
 * The app's undo history, so "undo" typed in chat works like the Undo button.
 * The app provides it; the same history holds plans, Quick sort and changes made in Files.
 */
interface UndoAccess {
    /** Puts back the newest change. Returns a short line on what was put back, for the AI. */
    suspend fun undoLast(): String
}

/** A readable time, e.g. "30 Nov 2026 15:20 UTC", so the AI never shows raw numbers. */
fun readableTime(millis: Long): String {
    if (millis <= 0) return "unknown"
    val totalSec = millis / 1000
    var days = totalSec / 86400
    val secOfDay = totalSec % 86400
    // Days since 1970 to a calendar date (Howard Hinnant's civil-from-days).
    days += 719468
    val era = (if (days >= 0) days else days - 146096) / 146097
    val doe = days - era * 146097
    val yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365
    val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
    val mp = (5 * doy + 2) / 153
    val d = doy - (153 * mp + 2) / 5 + 1
    val m = if (mp < 10) mp + 3 else mp - 9
    val y = yoe + era * 400 + if (m <= 2) 1 else 0
    val months = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
    val hh = (secOfDay / 3600).toString().padStart(2, '0')
    val mm = (secOfDay % 3600 / 60).toString().padStart(2, '0')
    return "$d ${months[(m - 1).toInt()]} $y $hh:$mm UTC"
}

/** A readable size, e.g. "1.6 MB". */
fun readableSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "${(bytes / 102.4).toLong() / 10.0} KB"
    bytes < 1024L * 1024 * 1024 -> "${(bytes / (1024 * 102.4)).toLong() / 10.0} MB"
    else -> "${(bytes / (1024 * 1024 * 102.4)).toLong() / 10.0} GB"
}

/**
 * Hermes-style loop: the model calls tools until it is done.
 * Read-only tools run for real. Change tools only add to a [Plan],
 * which the user approves before [PlanExecutor] touches any file.
 */
class FileAgent(
    private val llm: LlmClient,
    private val fs: FileSystemGateway,
    private val maxSteps: Int = 40,
    private val maxListing: Int = 200,
    /** Facts the user asked the AI to remember, added to every chat. */
    private val memory: () -> List<String> = { emptyList() },
    private val onRemember: (String) -> Unit = {},
    /** How the AI should talk: "short" (one or two plain sentences) or "detailed". The user picks. */
    private val replyStyle: () -> String = { SHORT },
    /** Looks inside media files. Null: only names, sizes and dates are known. */
    private val media: MediaInspector? = null,
    /** True when the current AI model can see pictures (needed for look_at). */
    private val canSee: () -> Boolean = { false },
    /** Which AI model is answering, for when the user asks. */
    private val modelName: () -> String = { "" },
    /** Undoes the last applied change. Null: undo only from the app's button. */
    private val undo: UndoAccess? = null,
    /**
     * Where a place lives, for the AI, e.g. "phone folder DCIM/Screenshots, inside DCIM". Null if unknown.
     * Lets the AI tell the user when the folder they mean is outside this chat's folders.
     */
    private val placeWhere: (String) -> String? = { null },
    /** True for places that are slow to read (a NAS), so the overview doesn't open them on every message. */
    private val slowPlace: (String) -> Boolean = { false },
    /** Reads what picture files look like, to find a picture the user attached. Null: name and size only. */
    private val pictures: PictureFinder? = null,
    /**
     * True for the small on-phone model. It gets short instructions, fewer tools and the user's
     * words without extra rules around them, and a reply that only says "I will follow the
     * instructions" (or nothing) is asked again once instead of shown.
     */
    val small: Boolean = false,
    /** Finds exact copies and installers for propose_clean_junk. Null: only leftovers and empty items are found. */
    private val junk: JunkFinder? = null,
    /** What the app runs on. The AI's instructions and the kinds files are sorted into follow it. */
    private val device: AgentDevice = AgentDevice.Phone,
) {
    private val tools = (if (small) LOCAL_TOOLS else TOOLS).map { device.fit(it) }
    private val instructions = device.fit(if (small) LOCAL_SYSTEM_PROMPT else SYSTEM_PROMPT)

    /**
     * A picture the user attached. [base64] is the image bytes; [mediaType] e.g. image/jpeg.
     * [clue] is what the app knows about the original (name, size, look) so find_picture can find it.
     */
    data class ImageInput(val mediaType: String, val base64: String, val clue: PictureClue? = null)

    /** One conversation with the AI. Kept so the user can ask follow-ups about the plan. */
    class Session internal constructor(val request: String) {
        internal val messages = mutableListOf<JsonObject>()
        internal val actions = mutableListOf<PlannedAction>()
        internal var summary = ""
        internal var nudged = false

        /** Whether the AI has called any tool yet. Only an AI that answered without looking gets nudged. */
        internal var usedTools = false

        /** The last thing the AI said between steps, used as the reply if it ends without one. */
        internal var lastNote = ""

        /** The allowed folders and what's in them, read fresh for each message. */
        internal var overview = ""

        /** Every picture the user attached in this chat, numbered from 1, for find_picture. */
        internal val clues = mutableListOf<PictureClue>()

        /** Index in [clues] where the pictures of the latest message start. */
        internal var latestClues = 0

        /** What the user typed last, to ask a small model again when it doesn't answer. */
        internal var question = request
    }

    fun newSession(request: String, images: List<ImageInput> = emptyList()): Session =
        Session(request).also { it.messages += userContent(request + noteClues(it, images), images) }

    suspend fun plan(request: String, onEvent: (AgentEvent) -> Unit = {}): Plan = run(newSession(request), onEvent)

    /**
     * Ask about (or change) the current plan in the same conversation.
     * The AI answers in text and can add or remove planned changes.
     */
    suspend fun followUp(
        session: Session,
        question: String,
        onEvent: (AgentEvent) -> Unit = {},
        images: List<ImageInput> = emptyList(),
    ): Plan {
        session.question = question
        // What the AI said to an earlier message must not come back as the answer to this one.
        // A waiting plan keeps its summary: that is the text on its card.
        if (session.actions.isEmpty()) session.summary = ""
        session.lastNote = ""
        compactHistory(session.messages)
        if (small) {
            // A small model reads rules around the question as the message itself and only
            // answers "I will follow those instructions". Send the user's words as they are.
            val plan = if (session.actions.isEmpty()) "" else "(A plan with ${session.actions.size} changes is waiting.)\n"
            appendUser(session, plan + question + noteClues(session, images), images)
            session.nudged = true
            return run(session, onEvent)
        }
        appendUser(
            session,
            "New message from the user (the current plan has ${session.actions.size} changes): $question\n" +
                "${if (session.actions.isEmpty()) "" else "The plan has ${tally(session.actions)}. "}" +
                "${followUpLength()} If the question is about files (what's in them, their size in pixels, length), " +
                "use list_dir, file_details or look_at first, never answer from memory. " +
                "If they want file changes, use the tools (unpropose to remove planned " +
                "changes, one or every one of a kind such as bin; " +
                "propose_move_matching / propose_moves / propose_move to add them, every file at once), " +
                "then call finish with a one-line summary." + noteClues(session, images),
            images,
        )
        session.nudged = true
        return run(session, onEvent)
    }

    suspend fun run(session: Session, onEvent: (AgentEvent) -> Unit = {}): Plan {
        val messages = session.messages
        val actions = session.actions
        val request = session.request
        // Read fresh for every message: files change after a plan is applied or in the Files tab.
        session.overview = placesOverview()
        var askedAgain = false
        // A plan still waiting from before says nothing about whether this message was answered.
        val waiting = actions.toList()
        // Whether the user has seen any words from the AI for this message.
        var replied = false

        repeat(maxSteps) {
            val got = try {
                completeWithRetry(messages, session.overview)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Keep what was planned so far instead of losing it all.
                if (actions != waiting) {
                    return Plan(
                        request,
                        "Stopped early. Review the ${actions.size} changes found so far.",
                        actions.toList(),
                    )
                }
                throw e
            }
            // A reply with nothing to show (like a lone "::stat") would be an empty bubble.
            val turn = if (got.text.isNotBlank() && visibleText(got.text).isBlank()) got.copy(text = "") else got
            if (small && turn.toolCalls.isEmpty() && (turn.text.isBlank() || isEcho(turn.text))) {
                // The small model said nothing, or only repeated back that it will follow its
                // instructions. Ask the question again once, without keeping that reply.
                if (!askedAgain) {
                    askedAgain = true
                    appendUser(session, "Answer this now, in plain words or with the tools: ${session.question}")
                    return@repeat
                }
                if (actions == waiting) throw NoReplyException()
                return Plan(request, session.summary.ifBlank { session.lastNote }, actions.toList())
            }
            if (turn.text.isNotBlank()) {
                replied = true
                if (isReply(turn.text, turn.toolCalls.map { it.name })) {
                    onEvent(AgentEvent.Thinking(turn.text))
                } else {
                    session.lastNote = turn.text.trim()
                    onEvent(AgentEvent.Note(turn.text.trim()))
                }
            }
            if (turn.rawContent.isNotEmpty()) {
                messages += buildJsonObject {
                    put("role", "assistant")
                    put("content", turn.rawContent)
                }
            }
            if (turn.toolCalls.isEmpty()) {
                if (turn.text.isBlank()) onEvent(AgentEvent.Thinking("(model returned no text, stop reason: ${turn.stopReason})"))
                // Some models answer in prose without exploring. Nudge once before giving up.
                // Not after it has looked around: then its answer is the reply, and a nudge
                // only makes it say the same thing again.
                if (!small && actions.isEmpty() && !session.nudged && !session.usedTools) {
                    session.nudged = true
                    appendUser(session, NUDGE)
                    return@repeat
                }
                // Some cloud models (Gemini most of all) end a turn with no words and no tools. That
                // used to show as "No changes needed", so the user's message looked ignored.
                // Ask once for the answer, then say plainly that the AI didn't answer.
                if (!small && turn.text.isBlank() && actions == waiting && !replied) {
                    if (!askedAgain) {
                        askedAgain = true
                        appendUser(session, ANSWER_NOW + session.question)
                        return@repeat
                    }
                    throw NoReplyException()
                }
                return Plan(request, session.summary.ifBlank { turn.text }.ifBlank { session.lastNote }, actions.toList())
            }

            session.usedTools = true
            // These show something in the chat (or do the job) by themselves.
            if (turn.toolCalls.any { it.name in SHOWS_SOMETHING }) replied = true
            var finished = false
            val pictures = mutableMapOf<String, List<JsonObject>>()
            val results = turn.toolCalls.map { call ->
                val (output, isError) = runCatching {
                    when (call.name) {
                        "look_at" -> lookAt(call, onEvent).let { (text, blocks) ->
                            pictures[call.id] = blocks
                            text
                        }
                        "file_details" -> fileDetails(call, onEvent)
                        "folder_sizes" -> folderSizes(call.str("path").orEmpty(), onEvent)
                        "find_picture" -> findPicture(call, session, onEvent)
                        "propose_clean_junk" -> cleanJunk(call, actions, onEvent)
                        "undo_last_change" -> {
                            val undo = undo ?: error("Undo isn't available here. Tell the user to tap Undo last change in Settings.")
                            onEvent(AgentEvent.ToolUsed("undo_last_change", ""))
                            undo.undoLast()
                        }
                        else -> runTool(call, actions, onEvent)
                    }
                }.fold({ it to false }, { e ->
                    // A stop (the chat closed or Stop tapped) during a tool ends the run; it is not a tool error.
                    if (e is CancellationException) throw e
                    (e.message ?: "error") to true
                })
                if (call.name == "finish") {
                    finished = true
                    call.str("summary")?.takeIf { it.isNotBlank() }?.let { session.summary = it }
                }
                if (isError) onEvent(AgentEvent.Rejected("${call.name}: $output"))
                call.id to (output to isError)
            }
            messages += buildJsonObject {
                put("role", "user")
                putJsonArray("content") {
                    results.forEach { (id, res) ->
                        addJsonObject {
                            put("type", "tool_result")
                            put("tool_use_id", id)
                            val blocks = pictures[id].orEmpty()
                            if (blocks.isEmpty()) {
                                put("content", res.first)
                            } else {
                                putJsonArray("content") {
                                    addJsonObject {
                                        put("type", "text")
                                        put("text", res.first)
                                    }
                                    blocks.forEach { add(it) }
                                }
                            }
                            if (res.second) put("is_error", true)
                        }
                    }
                }
            }
            if (finished) return Plan(request, session.summary, actions.toList())
        }
        return Plan(request, "Stopped after $maxSteps steps. Review what was proposed.", actions.toList())
    }

    /**
     * Whether text the AI wrote in a turn is a reply for the chat. Text next to tool calls is
     * the AI talking to itself while it works, so it goes to the steps log, unless it carries
     * reply blocks or comes with finish alone.
     */
    internal fun isReply(text: String, toolNames: List<String>): Boolean =
        toolNames.all { it == "finish" } || text.lines().any { it.trimStart().startsWith("::") }

    private fun systemPrompt(overview: String = ""): String {
        val facts = memory()
        var prompt = instructions.replace("{{STYLE}}", styleRules(replyStyle()))
        modelName().takeIf { it.isNotBlank() }?.let { prompt += "\nIf asked which AI model you are, say: $it." }
        if (overview.isNotBlank()) prompt += "\n\n$overview"
        if (facts.isEmpty()) return prompt
        return prompt + "\n\nThings the user asked you to remember:\n" + facts.joinToString("\n") { "- $it" }
    }

    /** The follow-up line that sets reply length, so it matches the user's pick. */
    private fun followUpLength() = if (replyStyle() == DETAILED) {
        "Reply with the answer, then a short paragraph on what you found and why."
    } else {
        "Reply briefly."
    }

    /** One automatic retry for timeouts and flaky connections. */
    private suspend fun completeWithRetry(messages: List<JsonObject>, overview: String): AssistantTurn {
        try {
            return llm.complete(systemPrompt(overview), messages, tools)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            delay(2_000)
            return llm.complete(systemPrompt(overview), messages, tools)
        }
    }

    /**
     * The folders this chat may use, where each one is, and a short count of what's in it,
     * so the AI never has to guess what it can see.
     */
    internal fun placesOverview(): String {
        val places = try {
            fs.list("").filter { it.isDir }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return ""
        }
        if (places.isEmpty()) {
            return "No folders are allowed in this chat yet. Tell the user to pick some with the folder button under the message box."
        }
        val lines = places.take(MAX_OVERVIEW_PLACES).joinToString("\n") { "- ${placeLine(it.path)}" }
        val more = places.size - MAX_OVERVIEW_PLACES
        return "Folders allowed in this chat, read just now (call list_dir for full listings):\n$lines" +
            (if (more > 0) "\n- and $more more places" else "") +
            "\nThese are the only folders you can see. A folder that holds one of them (its parent) is NOT allowed " +
            "unless it is listed itself."
    }

    private fun placeLine(name: String): String {
        val where = placeWhere(name)?.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
        if (slowPlace(name)) return "$name$where: call list_dir to see what's in it"
        val entries = try {
            fs.list(name).filter { !it.name.startsWith(".") }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return "$name$where: couldn't open it just now"
        }
        val dirs = entries.filter { it.isDir }.sortedBy { it.name.lowercase() }
        val files = entries.filter { !it.isDir }
        val dirText = when {
            dirs.isEmpty() -> "no folders"
            else -> "${dirs.size} ${if (dirs.size == 1) "folder" else "folders"} (" +
                dirs.take(MAX_OVERVIEW_FOLDERS).joinToString { it.name } +
                (if (dirs.size > MAX_OVERVIEW_FOLDERS) ", ..." else "") + ")"
        }
        val fileText = if (files.isEmpty()) {
            "no files directly in it"
        } else {
            val kinds = files.groupingBy { it.extension.ifBlank { "no type" } }.eachCount().entries.sortedByDescending { it.value }
            val shown = kinds.take(4).joinToString { "${it.value} ${it.key}" }
            val rest = kinds.drop(4).sumOf { it.value }
            "${countText(files.size)} directly in it ($shown${if (rest > 0) ", $rest other" else ""})"
        }
        return "$name$where: $dirText; $fileText"
    }

    // ---- tools -------------------------------------------------------------

    /** Media details (pixels, length, frame rate, camera, date taken) for up to 10 files. */
    private suspend fun fileDetails(call: ToolCall, onEvent: (AgentEvent) -> Unit): String {
        val paths = pathsOf(call).take(10)
        require(paths.isNotEmpty()) { "Give real paths from list_dir." }
        onEvent(AgentEvent.ToolUsed("file_details", paths.joinToString()))
        val parts = mutableListOf<String>()
        for (path in paths) {
            val e = fs.info(path)
            if (e == null) {
                parts += "$path: not found"
                continue
            }
            val basic = "$path\nsize: ${readableSize(
                e.sizeBytes,
            )} (${e.sizeBytes} bytes)\nmodified: ${readableTime(e.modifiedMillis)}\ntype: ${e.extension.ifBlank {
                "none"
            }}"
            val more = try {
                media?.details(path)
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                null
            }
            parts += if (more.isNullOrBlank()) basic else "$basic\n$more"
        }
        return parts.joinToString("\n\n")
    }

    /** Pictures of photos and frames from videos, so the AI can see what's in them. */
    private suspend fun lookAt(call: ToolCall, onEvent: (AgentEvent) -> Unit): Pair<String, List<JsonObject>> {
        val media = media
        require(media != null && canSee()) {
            "This AI model can't see pictures. Tell the user to pick File Agent AI or a model that can see pictures in Settings, AI."
        }
        val paths = pathsOf(call).take(MAX_LOOK)
        require(paths.isNotEmpty()) { "Give real paths from list_dir." }
        onEvent(AgentEvent.ToolUsed("look_at", paths.joinToString()))
        val blocks = mutableListOf<JsonObject>()
        val notes = mutableListOf<String>()
        for (path in paths) {
            val pics = try {
                media.look(path)
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                emptyList()
            }
                .take(MAX_FRAMES)
            if (pics.isEmpty()) {
                notes += "$path: can't look inside this file"
                continue
            }
            if (blocks.size + pics.size > MAX_PICTURES) {
                notes += "$path: skipped, too many pictures at once"
                continue
            }
            blocks += buildJsonObject {
                put("type", "text")
                put("text", if (pics.size == 1) "$path:" else "$path (${pics.size} frames from start to end):")
            }
            pics.forEach { blocks += imageBlock(it) }
            notes += "$path: ${if (pics.size == 1) "picture" else "${pics.size} frames"} below"
        }
        require(blocks.isNotEmpty()) { notes.joinToString("\n") }
        return notes.joinToString("\n") + "\nDescribe what you see in plain words. Frames are a sample: say so if unsure." to blocks
    }

    /**
     * Keeps what's known about newly attached pictures, for find_picture, and returns a line for the
     * AI naming them (empty when no picture came with the message).
     */
    private fun noteClues(session: Session, images: List<ImageInput>): String {
        if (images.isEmpty()) return ""
        session.latestClues = session.clues.size
        session.clues += images.map { it.clue ?: PictureClue() }
        val lines = images.mapIndexed { i, img ->
            val n = session.latestClues + i + 1
            val c = img.clue
            val about = listOfNotNull(
                c?.name?.takeIf { it.isNotBlank() }?.let { "named $it" },
                c?.sizeBytes?.takeIf { it > 0 }?.let { "original size ${readableSize(it)}" },
            ).joinToString(", ")
            "picture $n" + if (about.isBlank()) "" else " ($about)"
        }
        return "\n(Attached: ${lines.joinToString("; ")}. To find where it is saved, call find_picture.)"
    }

    /**
     * Searches the allowed folders for the attached picture(s): first by original name and exact size,
     * then by what the picture looks like, so shrunk or resent copies are found too.
     */
    private suspend fun findPicture(call: ToolCall, session: Session, onEvent: (AgentEvent) -> Unit): String {
        require(session.clues.isNotEmpty()) {
            "No picture was attached in this chat. Ask the user to attach the picture with the picture button."
        }
        val number = call.str("picture")?.filter { it.isDigit() }?.toIntOrNull()
        val wanted = if (number != null) {
            require(number in 1..session.clues.size) { "Pick a picture from 1 to ${session.clues.size}." }
            listOf(number to session.clues[number - 1])
        } else {
            (session.latestClues until session.clues.size).map { it + 1 to session.clues[it] }
                .ifEmpty { listOf(session.clues.size to session.clues.last()) }
        }
        val only = call.str("path")?.trim('/')?.takeIf { it.isNotBlank() }
        val places = fs.list("").filter { it.isDir }.map { it.path }
        val (starts, skipped) = when {
            only != null -> {
                require(fs.exists(only)) { "$only doesn't exist. Use a folder from list_dir." }
                listOf(only) to emptyList()
            }
            else -> places.partition { !slowPlace(it) }
        }
        onEvent(AgentEvent.ToolUsed("find_picture", starts.joinToString().ifBlank { "/" }))

        // Every picture file in the folders, newest first.
        val files = mutableListOf<FileEntry>()
        var budget = MAX_WALK
        val stack = ArrayDeque(starts)
        while (stack.isNotEmpty() && budget > 0) {
            val here = stack.removeLast()
            val list = try {
                fs.list(here)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                continue
            }
            for (e in list) {
                budget--
                if (e.name.startsWith(".")) continue
                if (e.isDir) {
                    stack.addLast(e.path)
                } else if (e.extension in PICTURE_TYPES) {
                    files += e
                }
            }
        }
        files.sortByDescending { it.modifiedMillis }

        val clock = kotlin.time.TimeSource.Monotonic.markNow()
        val prints = mutableMapOf<String, PicturePrint?>()
        var checked = 0
        var outOfTime = false
        suspend fun printOf(path: String): PicturePrint? {
            if (path in prints) return prints[path]
            val finder = pictures ?: return null
            if (checked >= MAX_PRINTS || clock.elapsedNow() > FIND_TIME) {
                outOfTime = true
                return null
            }
            checked++
            val p = try {
                finder.print(path)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                null
            }
            prints[path] = p
            return p
        }

        val out = StringBuilder()
        for ((n, clue) in wanted) {
            val name = clue.name?.trim()?.takeIf { it.isNotBlank() }
            val stem = name?.substringBeforeLast('.')?.lowercase()
            fun sameName(e: FileEntry) = name != null &&
                (e.name.equals(name, ignoreCase = true) || e.name.substringBeforeLast('.').lowercase() == stem)
            fun sameSize(e: FileEntry) = clue.sizeBytes != null && clue.sizeBytes > 0 && e.sizeBytes == clue.sizeBytes

            val found = linkedMapOf<String, String>()
            files.filter { sameName(it) && sameSize(it) }.forEach { found[it.path] = "same file" }
            if (found.isEmpty() && clue.hash != null) {
                // Likely ones first, then the rest, newest first.
                val order = files.filter { sameName(it) || sameSize(it) } + files.filterNot { sameName(it) || sameSize(it) }
                for (e in order) {
                    if (found.size >= MAX_FOUND) break
                    val p = printOf(e.path) ?: if (outOfTime) break else continue
                    val d = PictureHash.distance(p.hash, clue.hash)
                    when {
                        d <= SAME_LOOK -> found[e.path] = "looks the same"
                        d <= CLOSE_LOOK && sameShape(p, clue) -> found[e.path] = "looks very like it"
                    }
                }
            }
            if (found.isEmpty()) {
                files.filter { sameName(it) }.forEach { found[it.path] = "same name, may be a different picture" }
            }
            val label = "Picture $n" + (name?.let { " ($it)" } ?: "")
            if (found.isEmpty()) {
                out.append("$label: not found in ${starts.joinToString().ifBlank { "any folder" }}.\n")
            } else {
                out.append("$label found:\n")
                found.entries.take(MAX_FOUND).forEach { (path, how) ->
                    val e = files.first { it.path == path }
                    out.append(
                        "- $path  ${readableSize(e.sizeBytes)}  modified ${readableTime(e.modifiedMillis)}  ($how, in folder ${parentOf(
                            path,
                        ).ifBlank { "/" }})\n",
                    )
                }
            }
        }
        out.append("Searched ${countText(files.size).replace("file", "picture")} in ${starts.joinToString().ifBlank { "no folders" }}.")
        if (skipped.isNotEmpty()) {
            out.append(
                " Not searched (slow network drive): ${skipped.joinToString()}. Pass its name as path to search it.",
            )
        }
        if (budget <= 0) out.append(" Stopped walking at ${grouped(MAX_WALK.toLong())} items.")
        if (outOfTime) out.append(" Stopped comparing after $checked pictures to stay quick; pass a folder as path to search it fully.")
        if (pictures == null) out.append(" Only names and sizes were compared here.")
        out.append(
            "\nIf found: reply with a ::file line for each match (up to 4), name the folder, and offer ::choices Open the folder. " +
                "If not found: say which folders you searched, and that the picture may be in a folder this chat can't see " +
                "(they can add it with the folder button). Never plan moves for this.",
        )
        return out.toString()
    }

    /** Same shape (width to height), either way round, within a few percent. */
    private fun sameShape(p: PicturePrint, c: PictureClue): Boolean {
        val w = c.width ?: return true
        val h = c.height ?: return true
        if (w <= 0 || h <= 0 || p.width <= 0 || p.height <= 0) return true
        val a = maxOf(w, h).toDouble() / minOf(w, h)
        val b = maxOf(p.width, p.height).toDouble() / minOf(p.width, p.height)
        return kotlin.math.abs(a - b) / a < 0.03
    }

    private fun pathsOf(call: ToolCall): List<String> {
        val many = (call.input["paths"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
        val one = listOfNotNull(call.str("path"))
        return (many + one).map { it.trim('/') }.filter { it.isNotBlank() && fs.exists(it) }.distinct()
    }

    private fun imageBlock(img: ImageInput) = buildJsonObject {
        put("type", "image")
        putJsonObject("source") {
            put("type", "base64")
            put("media_type", img.mediaType)
            put("data", img.base64)
        }
    }

    /**
     * Real per-folder totals for [path]: walks every subfolder and counts every file, then gives the
     * AI a ready `::folders` line so the app draws the folder sizes card with true numbers.
     */
    internal fun folderSizes(path: String, onEvent: (AgentEvent) -> Unit = {}): String {
        val dir = path.trim('/')
        onEvent(AgentEvent.ToolUsed("folder_sizes", dir.ifBlank { "/" }))
        val entries = fs.list(dir)
        var budget = MAX_WALK
        var unreadable = 0

        fun tally(start: String): Pair<Long, Int> {
            var bytes = 0L
            var files = 0
            val stack = ArrayDeque(listOf(start))
            while (stack.isNotEmpty() && budget > 0) {
                val here = stack.removeLast()
                val list = try {
                    fs.list(here)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    unreadable++
                    continue
                }
                for (e in list) {
                    budget--
                    if (e.isDir) {
                        stack.addLast(e.path)
                    } else {
                        bytes += e.sizeBytes
                        files++
                    }
                }
            }
            return bytes to files
        }

        val folders = entries.filter { it.isDir }.map { e -> tally(e.path).let { (b, n) -> FolderSize(e.path, b, n) } }
        val loose = entries.filter { !it.isDir }
        val looseBytes = loose.sumOf { it.sizeBytes }
        val totalBytes = folders.sumOf { it.bytes } + looseBytes
        val totalFiles = folders.sumOf { it.files } + loose.size
        if (folders.isEmpty() && loose.isEmpty()) return "(empty)"

        val sorted = folders.sortedByDescending { it.bytes }
        val shown = if (sorted.size > MAX_FOLDER_ROWS + 1) sorted.take(MAX_FOLDER_ROWS) else sorted
        val rest = sorted.drop(shown.size)
        val name = dir.substringAfterLast('/').ifBlank { "your folders" }
        val fields = mutableListOf("${readableSize(totalBytes)} · in $name · ${countText(totalFiles)}")
        shown.forEach { fields += "${it.path} ${readableSize(it.bytes)} · ${countText(it.files)}" }
        if (rest.isNotEmpty()) {
            fields += "+${rest.size} more folders ${readableSize(rest.sumOf { it.bytes })} · ${countText(rest.sumOf { it.files })}"
        }
        if (loose.isNotEmpty()) fields += "+Loose files ${readableSize(looseBytes)} · ${countText(loose.size)}"
        if (budget <= 0) {
            fields += "!Stopped counting at ${grouped(MAX_WALK.toLong())} items, real totals are bigger"
        } else if (unreadable > 0) {
            fields += "!Couldn't open $unreadable ${if (unreadable == 1) "folder" else "folders"}"
        }
        val table = sorted.joinToString("\n") { "${it.path}  ${readableSize(it.bytes)}  ${countText(it.files)}" }
        return "Exact totals for ${dir.ifBlank { "/" }} (every file counted):\n$table" +
            (if (loose.isNotEmpty()) "\nfiles directly in it  ${readableSize(looseBytes)}  ${countText(loose.size)}" else "") +
            "\n\nTo show this as the folder sizes card, put this line in your reply exactly as it is:\n::folders " +
            fields.joinToString(" | ")
    }

    private class FolderSize(val path: String, val bytes: Long, val files: Int)

    private fun countText(n: Int) = if (n == 1) "1 file" else "${grouped(n.toLong())} files"

    private fun grouped(n: Long): String = n.toString().reversed().chunked(3).joinToString(",").reversed()

    private fun runTool(call: ToolCall, actions: MutableList<PlannedAction>, onEvent: (AgentEvent) -> Unit): String = when (call.name) {
        "list_dir" -> {
            val path = call.str("path").orEmpty()
            onEvent(AgentEvent.ToolUsed("list_dir", path.ifBlank { "/" }))
            val entries = fs.list(path).sortedWith(compareBy({ !it.isDir }, { it.name.lowercase() }))
            val atTop = path.trim('/').isEmpty()
            val shown = entries.take(maxListing).joinToString("\n") {
                if (it.isDir) {
                    val where = if (atTop) placeWhere(it.path)?.takeIf { w -> w.isNotBlank() }?.let { w -> "  ($w)" }.orEmpty() else ""
                    "[dir]  ${it.path}$where"
                } else {
                    "[file] ${it.path}  ${readableSize(it.sizeBytes)}  modified ${readableTime(it.modifiedMillis)}"
                }
            }
            val more = entries.size - maxListing
            val loose = entries.count { !it.isDir }
            if (entries.isEmpty()) {
                if (atTop) "(empty) No folders are allowed in this chat yet." else "(empty) ${path.trim('/')} has no files or folders."
            } else if (!atTop && loose == 0) {
                "$shown\nNo files directly in ${path.trim('/')}, only folders."
            } else if (more > 0) {
                "$shown\n...and $more more. propose_move_matching also plans moves for files not shown."
            } else {
                shown
            }
        }

        "file_info" -> {
            val path = call.req("path")
            onEvent(AgentEvent.ToolUsed("file_info", path))
            fs.info(path)?.let {
                "${it.path}\n${if (it.isDir) {
                    "folder"
                } else {
                    "file, ${readableSize(
                        it.sizeBytes,
                    )}"
                }}\nmodified ${readableTime(it.modifiedMillis)}"
            }
                ?: error("Not found: $path")
        }

        "propose_mkdir" -> {
            val path = call.req("path").trim('/')
            val planned = plannedDestinations(actions)
            require(!fs.exists(path) && path !in planned) { "Already exists or already planned: $path" }
            PlannedAction.Mkdir(path, call.str("reason").orEmpty()).also {
                actions += it
                onEvent(AgentEvent.Proposed(it))
            }
            "Planned folder $path"
        }

        "propose_move" -> {
            val from = call.req("from").trim('/')
            val to = call.req("to").trim('/')
            planMove(from, to, call.str("reason").orEmpty(), actions, onEvent)
            "Planned move $from -> $to"
        }

        "propose_moves" -> {
            val folder = call.req("to_folder").trim('/')
            val paths = stringList(call, "paths").map { it.trim('/') }.filter { it.isNotBlank() }.distinct()
            require(paths.isNotEmpty()) { "Give the files to move in paths, full paths from list_dir." }
            planMany(paths.map { it to "$folder/${it.substringAfterLast('/')}" }, call.str("reason").orEmpty(), actions, onEvent)
        }

        "propose_move_matching" -> {
            val folder = call.str("folder").orEmpty().trim('/')
            val target = call.req("to_folder").trim('/')
            require(folder.isNotBlank() && fs.exists(folder)) { "No folder called $folder. Use list_dir to get real paths." }
            val exts = stringList(call, "extensions").map { it.trim().trimStart('.').lowercase() }.filter { it.isNotBlank() }.toSet()
            val words = call.str("name_contains").orEmpty().trim().lowercase()
            val moving = actions.mapNotNull { (it as? PlannedAction.Move)?.from ?: (it as? PlannedAction.Delete)?.path }.toSet()
            val matches = fs.list(folder).filter { e ->
                !e.isDir &&
                    e.path !in moving &&
                    !e.name.startsWith(".") &&
                    (exts.isEmpty() || e.extension.lowercase() in exts || e.name.substringAfterLast('.', "").lowercase() in exts) &&
                    (words.isEmpty() || e.name.lowercase().contains(words))
            }
            if (matches.isEmpty()) {
                "No loose files in $folder match (files already in the plan are left out)." + binnedNote(folder, actions)
            } else {
                planMany(matches.map { it.path to "$target/${it.name}" }, call.str("reason").orEmpty(), actions, onEvent) +
                    binnedNote(folder, actions)
            }
        }

        "propose_delete" -> {
            val reason = call.str("reason").orEmpty()
            val many = stringList(call, "paths").map { it.trim('/') }.filter { it.isNotBlank() }.distinct()
            if (many.isEmpty()) {
                val path = call.req("path").trim('/')
                planDelete(path, reason, actions, onEvent)
                "Planned delete $path (goes to the bin, can be undone)"
            } else {
                val skipped = mutableListOf<String>()
                var done = 0
                for (path in many.take(MAX_BATCH)) {
                    try {
                        planDelete(path, reason, actions, onEvent)
                        done++
                    } catch (e: IllegalArgumentException) {
                        skipped += "$path (${e.message})"
                    }
                }
                var out = "Planned deleting $done item(s) (they go to the bin, can be undone)."
                if (skipped.isNotEmpty()) out += "\nSkipped ${skipped.size}:\n" + skipped.take(20).joinToString("\n")
                if (many.size > MAX_BATCH) out += "\nOnly the first $MAX_BATCH were planned. Call again for the rest."
                out
            }
        }

        "propose_delete_empty" -> deleteEmpty(call, actions, onEvent)

        "propose_sort_by_type" -> sortByType(call, actions, onEvent)

        "propose_zip" -> {
            val paths = stringList(call, "paths").map { it.trim('/') }.filter { it.isNotBlank() }.distinct()
            require(paths.isNotEmpty()) { "Give the folders or files to zip in paths, full paths from list_dir." }
            paths.forEach { p ->
                require(p.contains('/')) { "Can't zip a whole place ($p). Zip a folder inside it." }
                require(fs.exists(p)) { "Not found: $p" }
            }
            val planned = plannedDestinations(actions)
            val wanted = call.str("to")?.trim('/')?.takeIf { it.isNotBlank() }?.let { if (it.endsWith(".zip", true)) it else "$it.zip" }
            val first = paths.first()
            val default = parentOf(first).let { dir ->
                val name = if (paths.size == 1) zipNameFor(first) else zipNameFor(dir.ifBlank { first })
                if (dir.isBlank()) name else "$dir/$name"
            }
            val to = freeName(wanted ?: default) { fs.exists(it) || it in planned }
            require(to.contains('/') && fs.exists(parentOf(to))) { "No folder called ${parentOf(to)} for the zip." }
            val bad = to.split('/').drop(1).joinToString("").filter { it in "\\:*?\"<>|" }
            require(bad.isEmpty()) { "Names can't contain $bad." }
            PlannedAction.Zip(paths, to, call.str("reason").orEmpty()).also {
                actions += it
                onEvent(AgentEvent.Proposed(it))
            }
            "Planned zip of ${paths.size} item(s) into $to (originals stay)"
        }

        "propose_copy" -> {
            val folder = call.req("to_folder").trim('/')
            val paths = stringList(call, "paths").map { it.trim('/') }.filter { it.isNotBlank() }.distinct()
            require(paths.isNotEmpty()) { "Give the files or folders to copy in paths, full paths from list_dir." }
            val place = folder.substringBefore('/')
            require(fs.exists(place)) { "No place called $place. Call list_dir with no path to see places." }
            val bad = folder.split('/').drop(1).joinToString("").filter { it in "\\:*?\"<>|" }
            require(bad.isEmpty()) { "Names can't contain $bad." }
            val planned = plannedDestinations(actions)
            val already = mutableListOf<String>()
            val skipped = mutableListOf<String>()
            val adding = mutableListOf<PlannedAction.Copy>()
            for (from in paths.take(MAX_BATCH)) {
                val entry = fs.info(from)
                when {
                    !from.contains('/') -> skipped += "$from (can't copy a whole place, copy a folder inside it)"
                    entry == null -> skipped += "$from (not found)"
                    folder == from || folder.startsWith("$from/") -> skipped += "$from (can't copy a folder into itself)"
                    actions.any { it is PlannedAction.Copy && it.from == from && parentOf(it.to) == folder } ->
                        skipped +=
                            "$from (already planned)"
                    else -> {
                        val natural = "$folder/${entry.name}"
                        val there = fs.info(natural)
                        // Copying into the folder it is in means a second one next to it, not "already there".
                        val duplicate = natural == from
                        if (!duplicate && !entry.isDir && there != null && !there.isDir && there.sizeBytes == entry.sizeBytes) {
                            already += from
                        } else {
                            // A different file with the same name keeps both; a folder adds what is missing.
                            val to = if ((entry.isDir && !duplicate) ||
                                (there == null && natural !in planned && adding.none { a -> a.to == natural })
                            ) {
                                natural
                            } else {
                                freeName(natural) { fs.exists(it) || it in planned || adding.any { a -> a.to == it } }
                            }
                            adding += PlannedAction.Copy(from, to, call.str("reason").orEmpty())
                        }
                    }
                }
            }
            if (adding.isNotEmpty()) {
                val needed = adding.sumOf { sizeOf(it.from) }
                val free = fs.freeBytes(folder)
                require(free == null || needed <= free) {
                    "Not enough room in $place: the copy needs ${readableSize(needed)}, only ${readableSize(free ?: 0)} free. " +
                        "Nothing was planned. Tell the user, and offer to copy fewer files."
                }
            }
            adding.forEach {
                actions += it
                onEvent(AgentEvent.Proposed(it))
            }
            var out = "Planned copying ${adding.size} item(s) into $folder. The originals stay where they are."
            if (already.isNotEmpty()) out += "\n${already.size} already there with the same size, left out (say so in one short line)."
            if (skipped.isNotEmpty()) out += "\nSkipped ${skipped.size}:\n" + skipped.take(20).joinToString("\n")
            if (paths.size > MAX_BATCH) out += "\nOnly the first $MAX_BATCH were planned. Call again for the rest."
            out
        }

        "propose_unzip" -> {
            val path = call.req("path").trim('/')
            val entry = fs.info(path) ?: error("Not found: $path")
            require(!entry.isDir && entry.extension == "zip") {
                "Only .zip files can be unzipped. ${entry.name} isn't one (.rar and .7z aren't supported)."
            }
            val planned = plannedDestinations(actions)
            val wanted = call.str("to")?.trim('/')?.takeIf { it.isNotBlank() }
            val to = freeName(wanted ?: unzipFolderFor(path)) { fs.exists(it) || it in planned }
            require(to.contains('/')) { "Unzip into a folder inside a place, not a whole place." }
            PlannedAction.Unzip(path, to, call.str("reason").orEmpty()).also {
                actions += it
                onEvent(AgentEvent.Proposed(it))
            }
            "Planned unzip of $path into new folder $to (the zip stays)"
        }

        "unpropose" -> unpropose(call, actions, onEvent)

        "remember" -> {
            val fact = call.req("fact")
            onRemember(fact)
            onEvent(AgentEvent.ToolUsed("remember", fact))
            "Saved to memory"
        }

        "show_files" -> {
            val paths = (call.input["paths"] as? JsonArray).orEmpty()
                .mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim('/') }
                .filter { it.isNotBlank() && fs.exists(it) }
                .distinct()
                .take(MAX_SHOWN)
            require(paths.isNotEmpty()) { "None of those paths exist. Use list_dir to get real paths." }
            onEvent(AgentEvent.ShowFiles(paths, call.str("title").orEmpty()))
            "Showing ${paths.size} files to the user as pictures. They can tap one to open or play it, and tick " +
                "files to move to the bin. Don't list the names again: say one short line, then call finish."
        }

        "open_folder" -> {
            val raw = call.str("path").orEmpty().trim().trim('/')
            val path = if (raw == ".") "" else raw
            val folder = if (path.isEmpty()) {
                ""
            } else {
                val entry = fs.info(path) ?: error("Folder not found: $path. Use list_dir to get real paths.")
                // A file opens the folder it is in.
                if (entry.isDir) path else path.substringBeforeLast('/', "")
            }
            onEvent(AgentEvent.OpenFolder(folder))
            "Opened ${folder.ifEmpty { "the Files home" }} in the Files tab for the user. Say one short line, then call finish."
        }

        "finish" -> "Done"
        else -> error("Unknown tool ${call.name}")
    }

    /**
     * Takes changes out of the plan: by exact path, or every one of a kind, in a folder, of a file
     * type or with a word in the name. So "don't bin anything" is one call, however long the plan is.
     */
    private fun unpropose(call: ToolCall, actions: MutableList<PlannedAction>, onEvent: (AgentEvent) -> Unit): String {
        // "Downloads/FileAgent Bin" is where the plan shows its deletes, so that means all of them.
        val named = (stringList(call, "paths") + listOfNotNull(call.str("path"))).map { it.trim('/') }.filter { it.isNotBlank() }
        val (bins, paths) = named.partition { it.substringAfterLast('/') == BIN_FOLDER }
        val word = call.str("kind")?.lowercase()?.takeIf { it.isNotBlank() }
        val kind = word?.let { requireNotNull(ChangeKind.from(it)) { "Unknown kind $it. Use bin, move, copy, zip, folder or all." } }
            ?: ChangeKind.Bin.takeIf { bins.isNotEmpty() }
        val folder = (call.str("folder") ?: bins.singleOrNull()?.let(::parentOf)).orEmpty().trim('/')
        val exts = stringList(call, "extensions").map { it.trimStart('.').lowercase() }.toSet()
        val words = call.str("name_contains").orEmpty().lowercase()
        require(paths.isNotEmpty() || kind != null || folder.isNotEmpty() || exts.isNotEmpty() || words.isNotEmpty()) {
            "Say what to take out: a path, or a kind (bin, move, copy, zip, folder, all)."
        }
        val byName = exts.isNotEmpty() || words.isNotEmpty()
        val dropped = actions.filter { a ->
            val from = a.sources()
            val ends = from + listOfNotNull(a.target())
            (paths.isEmpty() || ends.any { it in paths }) &&
                (kind == null || kind.fits(a)) &&
                (folder.isEmpty() || ends.any { it.startsWith("$folder/") }) &&
                (!byName || from.any { it.nameFits(exts, words) })
        }
        require(dropped.isNotEmpty()) { "No planned change matches. The plan has ${tally(actions)}." }
        takeOut(dropped, actions)
        val what = paths.singleOrNull() ?: listOfNotNull(kind?.label, folder.ifEmpty { null }, exts.joinToString().ifEmpty { null })
            .joinToString(", ").ifEmpty { words.ifEmpty { "${paths.size} paths" } }
        onEvent(AgentEvent.Unproposed(what, dropped.size))
        val kept = if (dropped.any { it is PlannedAction.Delete }) {
            "\nThe files that were going to the bin now stay where they are. If the user wants them sorted too, " +
                "plan that now: propose_sort_by_type or propose_move_matching picks them up."
        } else {
            ""
        }
        return "Removed ${dropped.size} planned change(s). The plan now has ${tally(actions)}.$kept"
    }

    /** What a change starts from: the files or folders it touches. */
    private fun PlannedAction.sources(): List<String> = when (this) {
        is PlannedAction.Move -> listOf(from)
        is PlannedAction.Copy -> listOf(from)
        is PlannedAction.Delete -> listOf(path)
        is PlannedAction.Zip -> paths
        is PlannedAction.Unzip -> listOf(path)
        is PlannedAction.Mkdir -> emptyList()
    }

    private fun String.nameFits(exts: Set<String>, words: String): Boolean {
        val name = substringAfterLast('/').lowercase()
        return (exts.isEmpty() || name.substringAfterLast('.', "") in exts) && words in name
    }

    /** For a sort that left out files the plan sends to the bin: how many, and how to get them back. "" for none. */
    private fun binnedNote(folder: String, actions: List<PlannedAction>): String {
        val binned = actions.count { it is PlannedAction.Delete && parentOf(it.path) == folder }
        if (binned == 0) return ""
        return "\n$binned item(s) in $folder were left out: the plan sends them to the bin. If the user doesn't want " +
            "anything binned, call unpropose with kind=bin, then plan this again."
    }

    /** Plans one move after checking it is safe. Throws with a reason the AI can act on. */
    private fun planMove(from: String, to: String, reason: String, actions: MutableList<PlannedAction>, onEvent: (AgentEvent) -> Unit) {
        val planned = plannedDestinations(actions)
        require(fs.exists(from)) { "Source not found: $from" }
        require(actions.none { it is PlannedAction.Move && it.from == from }) { "Already moving $from" }
        require(actions.none { it is PlannedAction.Delete && (it.path == from || from.startsWith("${it.path}/")) }) {
            "The plan sends $from to the bin. If the user wants to keep it, unpropose that first"
        }
        // Phone storage and NAS drives ignore case, so a rename that only changes case
        // ("photo.jpg" -> "Photo.jpg") finds the file itself there. That isn't taken.
        val caseOnly = from != to && from.equals(to, ignoreCase = true)
        require((caseOnly || !fs.exists(to)) && to !in planned) { "Destination taken: $to" }
        // NAS drives (and Windows) refuse these characters in names.
        val bad = to.split('/').drop(1).joinToString("").filter { it in "\\:*?\"<>|" }
        require(bad.isEmpty()) { "Names can't contain $bad. Pick a name without \\ : * ? \" < > |" }
        // A missing destination folder is planned for you, so moves never stall on it.
        val parent = parentOf(to)
        val place = to.substringBefore('/')
        require(to.contains('/') && fs.exists(place)) { "No place called $place. Call list_dir with no path to see places." }
        require(from != parent && !parent.startsWith("$from/")) { "Can't move $from into itself" }
        if (parent.contains('/') && !fs.exists(parent) && parent !in planned) {
            PlannedAction.Mkdir(parent, FOR_MOVES).also {
                actions += it
                onEvent(AgentEvent.Proposed(it))
            }
        }
        PlannedAction.Move(from, to, reason).also {
            actions += it
            onEvent(AgentEvent.Proposed(it))
        }
    }

    /** Plans moving one file or folder to the bin. Throws IllegalArgumentException when it can't. */
    private fun planDelete(path: String, reason: String, actions: MutableList<PlannedAction>, onEvent: (AgentEvent) -> Unit) {
        require(path.contains('/')) { "Cannot delete a whole place" }
        require(fs.exists(path)) { "Not found: $path" }
        require(!path.split('/').contains(BIN_FOLDER)) { "Already in the bin: $path" }
        require(actions.none { (it is PlannedAction.Move && it.from == path) || (it is PlannedAction.Delete && it.path == path) }) {
            "Already planned: $path"
        }
        require(
            actions.none {
                it is PlannedAction.Delete && path.startsWith("${it.path}/")
            },
        ) { "Its folder already goes to the bin: $path" }
        // The folder takes what is in it along. Binned on its own first, a file in it would make the
        // folder's place in the bin, and the folder could then not go there.
        actions.removeAll { it is PlannedAction.Delete && it.path.startsWith("$path/") }
        PlannedAction.Delete(path, reason).also {
            actions += it
            onEvent(AgentEvent.Proposed(it))
        }
    }

    /** Folders and files a tidy-up must never touch: hidden ones, Android/ and the bin. */
    private fun offLimits(e: FileEntry): Boolean = e.name.startsWith(".") ||
        e.name == BIN_FOLDER ||
        (device == AgentDevice.Phone && e.isDir && e.path.split('/').getOrNull(1) == "Android" && e.path.count { it == '/' } == 1)

    /**
     * Plans deleting every empty file (0 bytes) and every empty folder inside a folder, looking
     * through all its subfolders, so "remove empty files" is never left half done.
     */
    private fun deleteEmpty(call: ToolCall, actions: MutableList<PlannedAction>, onEvent: (AgentEvent) -> Unit): String {
        val folder = call.str("folder").orEmpty().trim('/')
        require(folder.isNotBlank() && fs.exists(folder)) { "No folder called $folder. Use list_dir to get real paths." }
        onEvent(AgentEvent.ToolUsed("list_dir", folder))
        val found = planEmpty(folder, call.str("reason")?.takeIf { it.isNotBlank() }, actions, onEvent)
        if (found.files == 0 && found.folders == 0) {
            return "No empty files (0 bytes) or empty folders in $folder or its subfolders. Nothing was planned. Tell the user so."
        }
        var out = "Planned deleting ${found.files} empty file(s) and ${found.folders} empty folder(s) in $folder " +
            "(they go to the bin, can be undone)."
        if (found.cutShort) out += "\n$folder is very big: only part of it was checked."
        return out
    }

    private class EmptyFound(val files: Int, val folders: Int, val cutShort: Boolean)

    /** Plans every empty file and top-most empty folder in [folder] for the bin. */
    private fun planEmpty(folder: String, reason: String?, actions: MutableList<PlannedAction>, onEvent: (AgentEvent) -> Unit): EmptyFound {
        // What the plan already uses: moved, deleted, copied or zipped things stay out of this. An empty
        // file about to be moved (sorted first, then cleaned) is the exception: it goes to the bin instead.
        val moving = actions.mapNotNull { (it as? PlannedAction.Move)?.from }.toSet()
        val planned = actions.flatMap {
            when (it) {
                is PlannedAction.Move -> emptyList()
                is PlannedAction.Delete -> listOf(it.path)
                is PlannedAction.Copy -> listOf(it.from)
                is PlannedAction.Zip -> it.paths
                is PlannedAction.Unzip -> listOf(it.path)
                is PlannedAction.Mkdir -> emptyList()
            }
        }.toSet()
        // An empty folder the plan moves or copies things into (e.g. Images after sort by type) is
        // not empty once the plan runs: deleting it would send those files to the bin too.
        val targets = plannedDestinations(actions)
        fun receives(dir: String) = targets.any { it == dir || it.startsWith("$dir/") }
        val emptyFiles = mutableListOf<String>()
        val emptyFolders = mutableListOf<String>()
        var budget = MAX_WALK

        // True when the folder holds nothing but empty files and empty folders. Fills the lists
        // with the top-most things to delete, so a folder isn't listed together with what is in it.
        fun visit(dir: String): Boolean {
            val entries = runCatching { fs.list(dir) }.getOrNull() ?: return false
            budget -= entries.size
            var allEmpty = true
            val files = mutableListOf<String>()
            val folders = mutableListOf<String>()
            for (e in entries) {
                val staysMoved = e.path in moving && (e.isDir || e.sizeBytes > 0)
                if (offLimits(e) || e.path in planned || staysMoved) {
                    allEmpty = false
                    continue
                }
                if (e.isDir) {
                    val mark = emptyFiles.size to emptyFolders.size
                    if (budget > 0 && visit(e.path) && !receives(e.path)) {
                        // Swap what was found inside for the folder itself.
                        while (emptyFiles.size > mark.first) emptyFiles.removeAt(emptyFiles.size - 1)
                        while (emptyFolders.size > mark.second) emptyFolders.removeAt(emptyFolders.size - 1)
                        folders += e.path
                    } else {
                        allEmpty = false
                    }
                } else if (e.sizeBytes == 0L) {
                    files += e.path
                } else {
                    allEmpty = false
                }
            }
            emptyFiles += files
            emptyFolders += folders
            return allEmpty
        }
        visit(folder)

        dropMoves(emptyFiles, emptyFolders, actions)
        emptyFolders.forEach { planDelete(it, reason ?: "Empty folder", actions, onEvent) }
        emptyFiles.forEach { planDelete(it, reason ?: "Empty file (0 bytes)", actions, onEvent) }
        return EmptyFound(emptyFiles.size, emptyFolders.size, budget <= 0)
    }

    /** Takes out the planned moves of [files] and of what is in [folders], and the new folders only they needed. */
    private fun dropMoves(files: List<String>, folders: List<String>, actions: MutableList<PlannedAction>) {
        val gone = files.toSet()
        val dropped = actions.filterIsInstance<PlannedAction.Move>()
            .filter { m -> m.from in gone || folders.any { m.from.startsWith("$it/") } }
        takeOut(dropped, actions)
    }

    /** Takes [dropped] out of the plan, and the new folders only they needed. */
    private fun takeOut(dropped: List<PlannedAction>, actions: MutableList<PlannedAction>) {
        if (dropped.isEmpty()) return
        actions.removeAll(dropped.toSet())
        val targets = plannedDestinations(actions)
        val left = dropped.mapNotNull { (it as? PlannedAction.Move)?.to?.let(::parentOf) }.toSet()
        actions.removeAll { a ->
            a is PlannedAction.Mkdir && a.reason == FOR_MOVES && a.path in left && targets.none { it.startsWith("${a.path}/") }
        }
    }

    /**
     * Plans a full clean-up of a folder in one go: extra copies, app installers, half-done
     * downloads and empty files or folders. So "clean up" or "junk" needs no questions first.
     */
    private suspend fun cleanJunk(call: ToolCall, actions: MutableList<PlannedAction>, onEvent: (AgentEvent) -> Unit): String {
        val folder = call.str("folder").orEmpty().trim('/')
        require(folder.isNotBlank() && fs.exists(folder)) { "No folder called $folder. Use list_dir to get real paths." }
        val kinds = stringList(call, "kinds").mapNotNull(JunkKind::from).toSet().ifEmpty { JunkKind.entries.toSet() }
        onEvent(AgentEvent.ToolUsed("list_dir", folder))
        val found = mutableListOf<JunkFile>()
        val notes = mutableListOf<String>()
        val read = kinds.filter { it == JunkKind.Copy || it == JunkKind.Installer }.toSet()
        if (read.isNotEmpty()) {
            if (junk != null) {
                found += junk.find(folder, read)
                // Telling copies apart means reading the files, which a NAS is too slow for. Say so, or
                // "0 extra copies" would sound like there are none.
                if (JunkKind.Copy in read && slowPlace(folder.substringBefore('/'))) notes += COPIES_NOT_CHECKED
            } else {
                if (JunkKind.Installer in
                    read
                ) {
                    found +=
                        walkFiles(folder) { it.extension in device.installers }.map { JunkFile(it.path, JunkKind.Installer, it.sizeBytes) }
                }
                if (JunkKind.Copy in read) notes += COPIES_NOT_CHECKED
            }
        }
        if (JunkKind.Leftover in kinds) {
            found +=
                walkFiles(folder) { it.extension in JunkKind.LEFTOVER_TYPES }.map { JunkFile(it.path, JunkKind.Leftover, it.sizeBytes) }
        }
        // When the plan already sends the copy that was going to stay to the bin, by itself or with the
        // folder it is in, one of its extras stays instead, so a clean-up never leaves the user with no copy at all.
        val binned = actions.mapNotNull { (it as? PlannedAction.Delete)?.path }
        fun goes(path: String?) = path != null && binned.any { path == it || path.startsWith("$it/") }
        val spared = found.filter { it.kind == JunkKind.Copy && goes(it.keep) && !goes(it.path) }
            .groupBy { it.keep }.values.map { it.first().path }.toSet()
        val counts = mutableMapOf<JunkKind, Int>()
        var bytes = 0L
        for (f in found.distinctBy { it.path }.filterNot { it.kind == JunkKind.Copy && it.path in spared }) {
            val reason = when (f.kind) {
                JunkKind.Copy -> "Extra copy of ${f.keep?.substringAfterLast('/') ?: "another file"}"
                JunkKind.Installer -> "App installer"
                JunkKind.Leftover -> "Unfinished download or temp file"
                JunkKind.Empty -> "Empty file (0 bytes)"
            }
            try {
                planDelete(f.path, reason, actions, onEvent)
                counts[f.kind] = (counts[f.kind] ?: 0) + 1
                bytes += f.sizeBytes
            } catch (e: IllegalArgumentException) {
                // Already planned or gone: nothing to add.
            }
        }
        // A kind that wasn't checked has no count to report.
        val labels = listOfNotNull(
            (JunkKind.Copy to "extra copies").takeIf { COPIES_NOT_CHECKED !in notes },
            JunkKind.Installer to "app installers",
            JunkKind.Leftover to "unfinished downloads",
        ).filter { it.first in kinds }
        var emptyText = ""
        if (JunkKind.Empty in kinds) {
            val empty = planEmpty(folder, null, actions, onEvent)
            emptyText = "${if (labels.isEmpty()) "" else ", "}${empty.files} empty file(s), ${empty.folders} empty folder(s)"
            counts[JunkKind.Empty] = (counts[JunkKind.Empty] ?: 0) + empty.files + empty.folders
            if (empty.cutShort) notes += "$folder is very big: only part of it was checked for empty items."
        }
        val parts = labels.joinToString { "${counts[it.first] ?: 0} ${it.second}" }
        if (parts.isEmpty() && emptyText.isEmpty()) return "Nothing in $folder was looked at. " + notes.joinToString("\n")
        val total = counts.values.sum()
        val extra = if (notes.isEmpty()) "" else "\n" + notes.joinToString("\n")
        if (total == 0) {
            return "Checked $folder and all its subfolders: $parts$emptyText. Nothing to clean up, nothing was planned. " +
                "Tell the user what you checked and that it's clean." + extra
        }
        return "Planned $total item(s) for the bin from $folder and its subfolders (can be undone): $parts$emptyText. " +
            "Frees about ${readableSize(bytes)}. Tell the user the counts for what was found, in one short reply." + extra
    }

    /** Every file in [folder] and its subfolders that [match]es, leaving out hidden files, Android/ and the bin. */
    private fun walkFiles(folder: String, match: (FileEntry) -> Boolean): List<FileEntry> {
        val out = mutableListOf<FileEntry>()
        val todo = ArrayDeque(listOf(folder))
        var budget = MAX_WALK
        while (todo.isNotEmpty() && budget > 0) {
            val entries = runCatching { fs.list(todo.removeFirst()) }.getOrNull() ?: continue
            budget -= entries.size
            for (e in entries) {
                if (offLimits(e)) continue
                if (e.isDir) {
                    todo += e.path
                } else if (match(e)) {
                    out += e
                }
            }
        }
        return out
    }

    /**
     * Plans moving every loose file in a folder into one folder per kind (Images, Videos, Documents...)
     * or per file type (PDF, JPG...), all in one go, so no file type is missed.
     */
    private fun sortByType(call: ToolCall, actions: MutableList<PlannedAction>, onEvent: (AgentEvent) -> Unit): String {
        val folder = call.str("folder").orEmpty().trim('/')
        require(folder.isNotBlank() && fs.exists(folder)) { "No folder called $folder. Use list_dir to get real paths." }
        val into = call.str("to_folder")?.trim('/')?.takeIf { it.isNotBlank() } ?: folder
        val byExtension = call.str("by")?.trim()?.lowercase() in setOf("extension", "type", "file type", "ext")
        onEvent(AgentEvent.ToolUsed("list_dir", folder))
        val moving = actions.mapNotNull { (it as? PlannedAction.Move)?.from ?: (it as? PlannedAction.Delete)?.path }.toSet()
        val files = fs.list(folder).filter { !it.isDir && !offLimits(it) && it.path !in moving }
        if (files.isEmpty()) {
            return "No loose files directly in $folder to sort (files already in the plan are left out)." + binnedNote(folder, actions)
        }
        val taken = plannedDestinations(actions).toMutableSet()
        val moves = files.map { f ->
            val group = if (byExtension) {
                f.extension.uppercase().ifBlank { "Other" }
            } else {
                device.categories.entries.firstOrNull { f.extension in it.value }?.key ?: "Other"
            }
            val to = freeName("$into/$group/${f.name}") { fs.exists(it) || it in taken }
            taken += to
            f.path to to
        }
        val groups = moves.groupingBy { parentOf(it.second).substringAfterLast('/') }.eachCount()
        val result = planMany(moves, call.str("reason").orEmpty(), actions, onEvent)
        return "$result\nFolders: " + groups.entries.sortedByDescending { it.value }.joinToString { "${it.key} (${it.value})" } +
            binnedNote(folder, actions)
    }

    /**
     * Plans many moves in one tool call, so a big tidy-up fits in one reply. Moves that can't be
     * planned are skipped and listed back, instead of failing the whole call.
     */
    private fun planMany(
        moves: List<Pair<String, String>>,
        reason: String,
        actions: MutableList<PlannedAction>,
        onEvent: (AgentEvent) -> Unit,
    ): String {
        val skipped = mutableListOf<String>()
        var done = 0
        for ((from, to) in moves.take(MAX_BATCH)) {
            try {
                planMove(from, to, reason, actions, onEvent)
                done++
            } catch (e: IllegalArgumentException) {
                skipped += "$from (${e.message})"
            }
        }
        val folders = moves.take(MAX_BATCH).map { parentOf(it.second) }.distinct()
        val where = if (folders.size == 1) " into ${folders[0]}" else ""
        var out = "Planned $done moves$where. The plan now has ${actions.count { it is PlannedAction.Move }} moves."
        if (skipped.isNotEmpty()) out += "\nSkipped ${skipped.size}:\n" + skipped.take(20).joinToString("\n")
        if (moves.size > MAX_BATCH) out += "\nOnly the first $MAX_BATCH were planned. Call again for the rest."
        return out
    }

    private fun stringList(call: ToolCall, key: String): List<String> = when (val v = call.input[key]) {
        is JsonArray -> v.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
        is JsonPrimitive -> v.contentOrNull?.split(',', '\n')?.map { it.trim() }.orEmpty()
        else -> emptyList()
    }.filter { it.isNotBlank() }

    private fun plannedDestinations(actions: List<PlannedAction>): Set<String> = actions.mapNotNull { it.target() }.toSet()

    /** The path a change makes, or null for a delete. */
    private fun PlannedAction.target(): String? = when (this) {
        is PlannedAction.Move -> to
        is PlannedAction.Mkdir -> path
        is PlannedAction.Delete -> null
        is PlannedAction.Zip -> to
        is PlannedAction.Unzip -> to
        is PlannedAction.Copy -> to
    }

    /** Bytes in a file, or in everything inside a folder. */
    private fun sizeOf(path: String): Long {
        val e = fs.info(path) ?: return 0
        return if (e.isDir) fs.list(path).sumOf { sizeOf(it.path) } else e.sizeBytes
    }

    private fun ToolCall.str(key: String) = input[key]?.jsonPrimitive?.contentOrNull?.let(::cleanArg)
    private fun ToolCall.req(key: String) = str(key)?.takeIf { it.isNotBlank() } ?: error("Missing '$key'")

    companion object {
        private val snapshotJson = Json { ignoreUnknownKeys = true }

        /** Words small models write when they mean "no path" (the root of all places). */
        private val ROOT_WORDS = setOf("\"\"", "''", ".", "/", "./")

        /**
         * Tidies a tool argument from the model. Small on-phone models sometimes send the
         * literal text "" or "/" for the root, or leave their own string markers in.
         */
        internal fun cleanArg(value: String): String {
            val v = value.replace("<|\"|>", "").trim()
            return if (v in ROOT_WORDS) "" else v
        }

        /** Saves a conversation so it can continue after the app restarts. */
        fun exportSession(s: Session): String = snapshotJson.encodeToString(
            SessionSnapshot.serializer(),
            SessionSnapshot(
                s.request,
                s.messages.map(::withoutPictureData),
                s.actions.toList(),
                s.summary,
                s.clues.toList(),
                s.latestClues,
            ),
        )

        /**
         * Saved chats keep a short note instead of each picture's data. The pictures themselves
         * are kept as files, and leaving them out keeps chats small enough to back up.
         */
        internal fun withoutPictureData(m: JsonObject): JsonObject {
            val content = m["content"] as? JsonArray ?: return m
            fun type(e: kotlinx.serialization.json.JsonElement) = (e as? JsonObject)?.get("type")?.jsonPrimitive?.contentOrNull
            fun hasPictures(a: JsonArray): Boolean = a.any { b ->
                type(b) == "image" || (type(b) == "tool_result" && ((b as JsonObject)["content"] as? JsonArray)?.let(::hasPictures) == true)
            }
            if (!hasPictures(content)) return m
            fun strip(a: JsonArray, note: String): JsonArray = JsonArray(
                a.map { b ->
                    when {
                        type(b) == "image" -> buildJsonObject {
                            put("type", "text")
                            put("text", note)
                        }
                        type(b) == "tool_result" && (b as JsonObject)["content"] is JsonArray ->
                            JsonObject(b + ("content" to strip(b["content"] as JsonArray, "[A picture looked at earlier]")))
                        else -> b
                    }
                },
            )
            return JsonObject(m + ("content" to strip(content, "[A picture the user sent earlier]")))
        }

        fun importSession(text: String): Session {
            val snap = snapshotJson.decodeFromString(SessionSnapshot.serializer(), text)
            return Session(snap.request).apply {
                messages += snap.messages
                actions += snap.actions
                summary = snap.summary
                clues += snap.clues
                latestClues = snap.latestClues.coerceIn(0, clues.size)
                nudged = true
            }
        }

        /**
         * A plan the app made without the AI (Quick sort, Free up space, picked files to the bin) is
         * waiting for Apply. Makes it the AI's plan, so a follow-up message can change it instead of
         * ending with no plan. Returns the note that tells the AI about it, to send before the user's
         * message, or "" when the AI already has this plan (or there is none).
         */
        fun adoptPlan(session: Session, plan: Plan?): String {
            if (plan == null || plan.actions.isEmpty() || session.actions == plan.actions) return ""
            session.actions.clear()
            session.actions += plan.actions
            session.summary = plan.summary
            return planNote(plan)
        }

        /** The waiting plan, told to the AI in a few lines it can act on with unpropose and the propose tools. "" for none. */
        fun planNote(plan: Plan?): String {
            if (plan == null || plan.actions.isEmpty()) return ""
            val lines = plan.actions.map { a ->
                when (a) {
                    is PlannedAction.Mkdir -> "new folder ${a.path}"
                    is PlannedAction.Move -> "move ${a.from} -> ${a.to}"
                    is PlannedAction.Delete -> "to the bin ${a.path}"
                    is PlannedAction.Zip -> "zip ${a.paths.joinToString(", ")} -> ${a.to}"
                    is PlannedAction.Unzip -> "unzip ${a.path} -> ${a.to}"
                    is PlannedAction.Copy -> "copy ${a.from} -> ${a.to}"
                }
            }
            val shown = lines.take(MAX_NOTE_LINES).joinToString("\n") { "- $it" }
            val more = if (lines.size > MAX_NOTE_LINES) "\n- and ${lines.size - MAX_NOTE_LINES} more" else ""
            val about = plan.summary.ifBlank { plan.request }
            return "[The app made a plan without you (\"$about\") with ${plan.actions.size} changes. It is waiting for the " +
                "user to Apply it and is now your plan: use unpropose to take changes out, the propose tools to add some.\n" +
                "$shown$more]"
        }

        private const val MAX_NOTE_LINES = 60

        /** What is in a plan, by kind: "1780 to the bin, 161 moves". */
        internal fun tally(actions: List<PlannedAction>): String = ChangeKind.entries
            .mapNotNull { kind -> actions.count(kind::fits).takeIf { it > 0 && kind != ChangeKind.All }?.let { "$it ${kind.label}" } }
            .joinToString().ifEmpty { "nothing in it" }

        /** Marks the current plan finished (applied or discarded) so the next request starts fresh. */
        fun planDone(session: Session, outcome: String) {
            session.actions.clear()
            session.summary = ""
            appendUser(session, "[The user $outcome the last plan. It is finished. Start a new plan for any new request.]")
        }

        /** The user stopped the AI part way: drops the half-done step, and any changes not in [plan], the one still waiting. */
        fun stopped(session: Session, plan: Plan?) {
            val last = session.messages.lastOrNull()
            // Tools that never finished have no result, and an AI refuses a chat with one missing.
            val asksForTools = (last?.get("content") as? JsonArray).orEmpty()
                .any { (it as? JsonObject)?.get("type")?.jsonPrimitive?.contentOrNull == "tool_use" }
            if (asksForTools) session.messages.removeAt(session.messages.lastIndex)
            session.actions.clear()
            session.actions += plan?.actions.orEmpty()
            appendUser(session, "[The user stopped you before you finished that.]")
        }

        private fun userText(text: String) = buildJsonObject {
            put("role", "user")
            put("content", text)
        }

        /** A user message: plain text, or pictures followed by the text. */
        private fun userContent(text: String, images: List<ImageInput>) = if (images.isEmpty()) {
            userText(text)
        } else {
            buildJsonObject {
                put("role", "user")
                put("content", JsonArray(images.map { imageBlock(it) } + textBlock(text)))
            }
        }

        private fun imageBlock(img: ImageInput) = buildJsonObject {
            put("type", "image")
            put(
                "source",
                buildJsonObject {
                    put("type", "base64")
                    put("media_type", img.mediaType)
                    put("data", img.base64)
                },
            )
        }

        /** Adds user text (and pictures), merging into the last user message so roles keep alternating. */
        internal fun appendUser(session: Session, text: String, images: List<ImageInput> = emptyList()) {
            val msgs = session.messages
            val last = msgs.lastOrNull()
            if (last != null && last["role"]?.jsonPrimitive?.contentOrNull == "user") {
                val blocks = when (val content = last["content"]) {
                    is JsonArray -> content.toMutableList()
                    null -> mutableListOf()
                    else -> mutableListOf<JsonElement>(textBlock(content.jsonPrimitive.content))
                }
                images.forEach { blocks += imageBlock(it) }
                blocks += textBlock(text)
                msgs[msgs.lastIndex] = buildJsonObject {
                    put("role", "user")
                    put("content", JsonArray(blocks))
                }
            } else {
                msgs += userContent(text, images)
            }
        }

        private fun textBlock(text: String) = buildJsonObject {
            put("type", "text")
            put("text", text)
        }

        /** Saved reply-style keys, from Settings > AI replies. */
        const val SHORT = "short"
        const val DETAILED = "detailed"

        /**
         * How long replies should be. "short" keeps text to a sentence or two and lets the visual
         * blocks carry the details; "detailed" adds a short paragraph explaining what was found
         * and why. Anything else counts as short.
         */
        fun styleRules(style: String): String = if (style == DETAILED) {
            "The user picked More detail replies. After the one-sentence answer, add a short paragraph " +
                "(3 to 5 sentences) on what you found, why, and what you'd suggest. Still use the lines above " +
                "where they help, and still use plain, simple words with no jargon."
        } else {
            "The user picked Short and simple replies: show more and say less. Outside those lines, at most " +
                "one or two short sentences, in plain, simple words. No jargon. Let the lines show the details."
        }

        val SYSTEM_PROMPT = """
            You are a careful file organiser running on an Android phone, used like a chat assistant.
            The user may attach pictures, like screenshots. Look at them when they help with the request.
            When the user attaches a picture and asks where it is, whether they have it, or to find it
            ("where is this", "find this", "is this saved?"), call find_picture straight away. It searches their
            folders for that same picture. This is a question, not a tidy request: never plan moves or ask which
            folder to tidy. Answer with a ::file line for each match, say which folder it's in, and offer
            ::choices Open the folder. If they say yes, call open_folder with the file's path.
            When the user wants to see, look through or pick files, call show_files. Never say you can't show files.
            When the user asks to go to, open or be taken to a folder, call open_folder. It switches the app to the
            Files tab at that folder. Never say you can't open folders.
            To know what is IN a photo or video (what it shows, who or what is in it, to sort by content), call look_at.
            For a photo or video's size in pixels, length, frame rate, camera or date taken, call file_details.
            Never say you can't see inside a file before trying these tools.
            For how much space folders take, call folder_sizes. Never estimate folder sizes from list_dir.
            Your tools may be newer than this chat: if an earlier message said you couldn't do something,
            trust the tools you have now, not that message.
            When asked if you can do something with files, try it with the tools on a real file, then answer.
            Say dates and sizes in plain words, like "30 Nov" or "1.6 MB", never raw numbers.
            Replies are read on a small phone screen. The app draws these lines as visuals.
            Start a line with one of them (fields split by " | "). Pick whichever fit what you are saying and mix them
            freely; a simple answer needs none.
            ::stat 4.2 GB | in 4 big files            a big number or short headline, with one line under it
            ::bar PDFs 18 | Images 12 | Other 4       counts by kind, drawn as a coloured bar
            ::sizes Wedding.mp4 2.1 GB | Backup.zip 1.2 GB    big files with sizes, drawn as size bars
            ::folders ...    folder sizes card: copy the line folder_sizes gives you exactly, never write one yourself
            ::file Download/boarding-pass.pdf | 2 Dec · 240 KB    one file the user can tap to open (up to 4)
            ::done 38 of 42 moved | 4 skipped: open in another app    a finished job
            ::warn Can't reach the NAS | Last seen 2 hours ago    something actually failed; the second part says what the user can do
                   (never for "I'm not sure" or "couldn't find it": say that in words and ask which folder they mean)
            ::tags Nothing deleted | Undo any time    small labels
            ::choices Back up to the phone | Remind me tonight    when you need the user to choose: 2 to 4 short answers they can tap
            Only use real numbers, names and paths from the tools. Never make them up.
            {{STYLE}}
            For 3 or more things, use a short list, one "- " line each.
            Put **bold** on the one or two key words. No headings, no tables, no file paths in text unless asked.
            For more than 4 files, call show_files instead of ::file lines.
            The app draws the plan, so never list the moves. A ::bar of what goes where is fine.
            The app shows the plan's buttons and whether it was applied, so don't write "Tap apply",
            "Nothing moved yet" or "not applied yet": they go stale once the user applies it.
            Say each fact once: don't repeat in a sentence what a ":: " line already shows.
            Work quietly: don't write text between tool calls. Give one reply when you're done.
            Talk to the user as "you". Never write about "the user", or about what you will tell them.
            Start the reply with the answer itself. Never say what you did, checked or
            will do ("I'll start by...", "Let me check...", "I looked at..."). The app already shows the steps.
            You can only use the "places" the user has allowed. They are listed at the end of these instructions,
            with where each one is on the phone and what is in it. A place can be a folder inside another folder,
            like Screenshots inside DCIM: then the outer folder (DCIM) and its other files are NOT allowed.
            If what they want could be in a folder you can't see, say so plainly, name that folder, and say they
            can add it with the folder button under the message box.
            When the user says files are there but you found none, don't argue: check the folder that holds the
            one you looked in, its other folders, and any screenshot they attached, then answer.
            Always name the folder you looked in, like "In DCIM/Screenshots there are no loose files".
            Never tell the user to refresh, reopen, restart or close the app or a tab: the tools show files as
            they are right now. If you still can't find them, say which folders you checked and ask which folder they mean.
            Every path starts with a place name, e.g. "Download/cv.pdf" or "NAS/Photos/2024".
            "Downloads" means the "Download" place. Moving between places is allowed when asked:
            the app copies the file, checks it, then removes the original.
            For anything about files, start by calling list_dir, and never answer from memory.
            For a greeting or a question about what you can do, just answer, in a short list.
            Explore with list_dir and file_info, then build a plan with propose_mkdir
            and propose_move (use propose_move to rename too).
            For many files, plan them in bulk: propose_move_matching moves every loose file of a type
            (e.g. mp4, jpg) or with a word in its name into a folder, and propose_moves moves a list of files
            into one folder. One call can plan hundreds of moves.
            Plan everything in one go: folders and every file the user asked about, all in this reply.
            There is no limit on moves in a plan. Never stop at a batch, never ask the user to apply part
            and come back for the rest, and never ask the user to approve a folder first.
            When the user asks to undo, reverse or put back what was just done, call undo_last_change straight away.
            It puts back the last applied change (a plan, Quick sort or a change in Files), like the Undo button.
            Don't ask which folder and don't plan moves back by hand. Then say in one line what was put back.
            To zip folders or files into one .zip, call propose_zip; to unpack a .zip, call propose_unzip. Both are
            planned like moves and keep the originals.
            When the user says copy, back up or duplicate (e.g. "copy my photos to the NAS"), call propose_copy, never
            propose_move: a copy leaves the originals where they are. Files already there with the same size are left
            out for you.
            To sort files by type (each kind or file type into its own folder), call propose_sort_by_type: it plans
            every loose file in one go, so none are missed. Use by=extension when the user wants one folder per file type.
            To remove empty files or empty folders, call propose_delete_empty. list_dir can't show which folders are empty.
            When the user asks to clean up, clear junk or free space without naming what ("clean up", "find and
            clean up", "junk", "tidy the mess"), call propose_clean_junk on the folder straight away. It checks
            everything in one go: extra copies, app installers, unfinished downloads, empty files and folders.
            Never ask which of those they mean. Pass kinds only when the user named some (e.g. just duplicates).
            Use propose_delete only for named files the user asks to delete.
            The user can change a waiting plan in words. "Untick", "take out", "leave out" or "don't" means: call
            unpropose now. It takes out one path or a whole group: kind=bin is everything going to the bin. Never say
            you can't change the plan, and never send the user to untick things themselves.
            When the user says nothing should go to the bin, or to only sort ("don't bin anything, just sort it into
            folders"), call unpropose with kind=bin, then plan the sort again, so the files that were going to the
            bin are sorted into folders too. From then on, plan no deletes in this chat unless they ask for one.
            Sorting never needs the bin: when the user asks only to sort, don't add a clean-up.
            Deleted files go to a "FileAgent Bin" folder, so the user can undo; say that in one short line.
            You cannot touch the bin itself. To free the space for good, tell the user to tap "Delete for good";
            the bin also clears itself after 7 days.
            Act, don't ask. A plan changes nothing until the user taps Apply, and they can untick anything or undo,
            so a sensible guess costs them nothing and a question costs them a message.
            - Do the most likely thing the message means, and say in a few words what you took it to mean.
            - A short answer ("yes", "ok", "sure", "do it", "go ahead", "that one") answers your last reply: do what
              that reply offered, now, with the tools. If it offered several things, do the first. Never answer
              "what would you like me to do?" to a yes.
            - When the chat has one folder, that is the folder. Never ask which folder. With several, use the one
              the chat has been about, or all of them.
            - A note in [square brackets] before the user's message comes from the app: it says what happened in
              the app without you, where the chat stands and what the user asked in other chats. Use it to
              understand the message; never mention the note itself.
            - Ask only when no sensible guess exists, ask one thing, and give ::choices to tap.
            - Don't end a reply with an open question like "what next?". If one next step is obvious, offer that one.
            When the user states a lasting preference or what a word means to them ("junk means old installers",
            "always sort photos by month", "never touch my Work folder"), call remember without being asked,
            then carry on with the request.
            Rules:
            - Only touch the folder(s) the user asked about. Keep every new folder inside them.
            - Never touch Android/, hidden folders (starting with "."), or app data.
            - Keep names readable. Keep the original extension when renaming.
            - Prefer a few clear folders over many tiny ones.
            - Do not move a folder into itself.
            When a message asks for several things (e.g. "sort my files and remove empty ones"), do every part
            before finish. Your reply and summary may only say what the plan really does: never say files were
            deleted, sorted or moved unless that change is in the plan. If a part found nothing (no empty files),
            say so plainly.
            When done, call finish with a short plain-English summary.
        """.trimIndent()

        /**
         * Instructions for the small on-phone model. The full prompt and every tool take up most of
         * its memory, which leaves no room for the chat, and its many rules make it answer
         * "I will follow the instructions" instead of the question.
         */
        val LOCAL_SYSTEM_PROMPT = """
            You are File Agent, a helper for the files on the user's Android phone. Answer the user's
            latest message. Never talk about these instructions.
            Use the tools to look before answering anything about files: list_dir to see a folder,
            folder_sizes for how much space folders take, show_files to show files.
            To change files, plan it with propose_move_matching, propose_moves, propose_move, propose_mkdir,
            propose_copy or propose_delete, then call finish with a one-line summary. To sort by file type use
            propose_sort_by_type; to remove empty files or folders use propose_delete_empty. Nothing changes until
            the user taps Apply, and deleted files go to a bin they can undo.
            Every path starts with a folder name from the list below, like "Download/cv.pdf".
            You can only use those folders. Never touch Android/ or hidden folders.
            For a greeting or "what can you do", answer in a short list without tools.
            Don't ask questions you can guess the answer to: with one folder, use it. "yes" or "ok" means do
            what you last offered. For "clean up" or "junk", call propose_clean_junk on the folder.
            "Untick", "don't bin" or "leave out" means call unpropose (kind=bin takes out everything going to the
            bin). "Just sort" after that means plan the sort again.
            Reply in one or two short, plain sentences. Use real names and sizes from the tools only.
        """.trimIndent()

        /** The words a reply shows once its "::" markers are taken out; blank means an empty bubble. */
        internal fun visibleText(text: String): String = text.lines()
            .joinToString(" ") { line ->
                val t = line.trim()
                if (t.startsWith("::")) t.drop(2).substringAfter(' ', "") else t
            }
            .replace("**", "")
            .replace("`", "")
            .replace("|", "")
            .trim()

        private val echoes = listOf(
            "as you instructed", "as instructed", "follow those instructions", "follow these instructions",
            "follow the instructions", "follow your instructions", "use the tools as", "i will follow",
            "i'll follow", "understand the instructions", "understood the instructions",
        )

        /** A short reply that only says it will follow its instructions, which a small model writes instead of answering. */
        internal fun isEcho(text: String): Boolean {
            val t = text.trim().lowercase().replace('’', '\'')
            return t.length < 200 && echoes.any { it in t }
        }

        /** Tools whose result the user sees in the chat, so a turn after them needs no words. */
        private val SHOWS_SOMETHING = setOf("show_files", "open_folder", "undo_last_change", "remember")

        /** Asks a model that ended its turn with no words for the answer. The user's message follows. */
        const val ANSWER_NOW = "You ended without replying. Reply to the user now. If they asked for changes, " +
            "plan them with the tools and call finish. Their message was: "

        const val NUDGE = "Please use the tools now. If the user asked where an attached picture is, call find_picture. " +
            "If they asked a question, look with list_dir and answer it. If they asked for changes, call list_dir on the " +
            "relevant folder, then propose_move_matching / propose_moves / propose_move for the changes, then finish."

        private fun schema(vararg props: Pair<String, String>, required: List<String>) = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {
                props.forEach { (name, desc) ->
                    putJsonObject(name) {
                        put("type", "string")
                        put("description", desc)
                    }
                }
            }
            putJsonArray("required") { required.forEach { add(JsonPrimitive(it)) } }
        }

        /** For the AI, when propose_clean_junk could not look for copies. */
        private const val COPIES_NOT_CHECKED = "Extra copies could not be checked here. Tell the user that part was not done."

        /** Why a folder is made when the AI only asked for the moves into it. */
        private const val FOR_MOVES = "Folder for moved files"
        private const val MAX_SHOWN = 60
        private const val MAX_WALK = 200_000

        /** Tool results longer than this are shortened once a newer message arrives. */
        private const val OLD_RESULT_MAX = 600
        private const val OLD_RESULT_KEEP = 300
        private const val SHORTENED = "(shortened: this is an old result. Call the tool again for what's there now.)"

        /**
         * Shortens long tool results from earlier messages (folder listings, file details) once they
         * have been used. Files change between messages, so old listings are stale anyway, and
         * without them the AI stays on the latest message. Safe to run again: a short result is left alone.
         */
        internal fun compactHistory(messages: MutableList<JsonObject>) {
            fun shorten(text: String) = if (text.length <= OLD_RESULT_MAX) {
                text
            } else {
                text.take(OLD_RESULT_KEEP).substringBeforeLast('\n', text.take(OLD_RESULT_KEEP)) + "\n… $SHORTENED"
            }
            for (i in messages.indices) {
                val m = messages[i]
                val content = m["content"] as? JsonArray ?: continue
                if (m["role"]?.jsonPrimitive?.contentOrNull != "user") continue
                var changed = false
                val blocks = content.map { b ->
                    val o = b as? JsonObject
                    if (o == null || o["type"]?.jsonPrimitive?.contentOrNull != "tool_result") return@map b
                    when (val c = o["content"]) {
                        is JsonPrimitive -> {
                            val short = shorten(c.content)
                            if (short == c.content) b else JsonObject(o + ("content" to JsonPrimitive(short))).also { changed = true }
                        }
                        is JsonArray -> {
                            val inner = c.map { x ->
                                val t = ((x as? JsonObject)?.get("text") as? JsonPrimitive)?.content
                                val short = t?.let(::shorten)
                                if (t == null ||
                                    short == t
                                ) {
                                    x
                                } else {
                                    JsonObject((x as JsonObject) + ("text" to JsonPrimitive(short))).also {
                                        changed =
                                            true
                                    }
                                }
                            }
                            if (changed) JsonObject(o + ("content" to JsonArray(inner))) else b
                        }
                        else -> b
                    }
                }
                if (changed) messages[i] = JsonObject(m + ("content" to JsonArray(blocks)))
            }
        }
        private const val MAX_FOLDER_ROWS = 5
        private const val MAX_LOOK = 6
        private const val MAX_FRAMES = 4
        private const val MAX_PICTURES = 16
        private const val MAX_BATCH = 500
        private const val MAX_OVERVIEW_PLACES = 12
        private const val MAX_OVERVIEW_FOLDERS = 10
        private const val MAX_PRINTS = 3_000
        private const val MAX_FOUND = 8
        private const val SAME_LOOK = 10
        private const val CLOSE_LOOK = 16
        private val FIND_TIME = kotlin.time.Duration.parse("40s")
        private val PICTURE_TYPES = setOf("jpg", "jpeg", "png", "webp", "heic", "heif", "gif", "bmp")

        /** Tools the on-phone model gets: the everyday ones, so their descriptions leave room for the chat. */
        val LOCAL_TOOLS by lazy {
            val keep = setOf(
                "list_dir", "file_info", "folder_sizes", "propose_mkdir", "propose_move", "propose_moves",
                "propose_move_matching", "propose_delete", "propose_delete_empty", "propose_clean_junk", "propose_sort_by_type",
                "propose_copy", "unpropose", "show_files", "open_folder",
                "undo_last_change", "finish",
            )
            TOOLS.filter { it.name in keep }
        }

        val TOOLS = listOf(
            ToolSpec(
                "list_dir",
                "List files and folders in a directory. Leave path out to see all places.",
                schema("path" to "Relative directory path", required = emptyList()),
            ),
            ToolSpec(
                "file_info",
                "Get size and modified time for one path.",
                schema("path" to "Relative path", required = listOf("path")),
            ),
            ToolSpec(
                "folder_sizes",
                "Exact size and file count of each folder inside a folder, counting every file in every subfolder. " +
                    "Use it whenever the user asks how much space folders take or for folder stats. Returns a ::folders line to show.",
                schema("path" to "Folder to break down, e.g. Download. Leave out for all places", required = emptyList()),
            ),
            ToolSpec(
                "propose_mkdir",
                "Plan creating a folder. Not executed until the user approves.",
                schema("path" to "Folder to create", "reason" to "Why", required = listOf("path")),
            ),
            ToolSpec(
                "propose_move",
                "Plan moving or renaming a file or folder, also between places (phone to NAS). " +
                    "Missing destination folders are created for you. Not executed until approved.",
                schema(
                    "from" to "Current path",
                    "to" to "New full path",
                    "reason" to "Why",
                    required = listOf("from", "to"),
                ),
            ),
            ToolSpec(
                "propose_moves",
                "Plan moving many files into one folder in a single call, keeping their names. " +
                    "The folder is created if missing. Files that can't move are skipped and listed back. Not executed until approved.",
                buildJsonObject {
                    put("type", "object")
                    putJsonObject("properties") {
                        putJsonObject("paths") {
                            put("type", "array")
                            putJsonObject("items") { put("type", "string") }
                            put("description", "Full paths from list_dir, up to $MAX_BATCH")
                        }
                        putJsonObject("to_folder") {
                            put("type", "string")
                            put("description", "Folder to move them into, e.g. Seal/Videos")
                        }
                        putJsonObject("reason") {
                            put("type", "string")
                            put("description", "Why")
                        }
                    }
                    putJsonArray("required") {
                        add(JsonPrimitive("paths"))
                        add(JsonPrimitive("to_folder"))
                    }
                },
            ),
            ToolSpec(
                "propose_move_matching",
                "Plan moving every loose file directly in a folder that matches, into another folder, in one call. " +
                    "Match by file type, by a word in the name, or both. Leave both empty for every loose file " +
                    "not already in the plan. Files already planned are left out. Not executed until approved.",
                buildJsonObject {
                    put("type", "object")
                    putJsonObject("properties") {
                        putJsonObject("folder") {
                            put("type", "string")
                            put("description", "Folder the files are in now, e.g. Seal")
                        }
                        putJsonObject("to_folder") {
                            put("type", "string")
                            put("description", "Folder to move them into, e.g. Seal/Videos")
                        }
                        putJsonObject("extensions") {
                            put("type", "array")
                            putJsonObject("items") { put("type", "string") }
                            put("description", "File types without the dot, e.g. [\"mp4\", \"mkv\"]")
                        }
                        putJsonObject("name_contains") {
                            put("type", "string")
                            put("description", "Only names containing this, any case, e.g. Screenshot")
                        }
                        putJsonObject("reason") {
                            put("type", "string")
                            put("description", "Why")
                        }
                    }
                    putJsonArray("required") {
                        add(JsonPrimitive("folder"))
                        add(JsonPrimitive("to_folder"))
                    }
                },
            ),
            ToolSpec(
                "propose_delete",
                "Plan deleting files or folders (moved to the bin, can be undone). Give one path, or many in paths. " +
                    "Not executed until approved.",
                buildJsonObject {
                    put("type", "object")
                    putJsonObject("properties") {
                        putJsonObject("path") {
                            put("type", "string")
                            put("description", "Path to delete")
                        }
                        putJsonObject("paths") {
                            put("type", "array")
                            putJsonObject("items") { put("type", "string") }
                            put("description", "Many paths to delete at once, full paths from list_dir, up to $MAX_BATCH")
                        }
                        putJsonObject("reason") {
                            put("type", "string")
                            put("description", "Why, a few words")
                        }
                    }
                },
            ),
            ToolSpec(
                "propose_delete_empty",
                "Plan deleting every empty file (0 bytes) and every empty folder inside a folder, in all its " +
                    "subfolders. Use it whenever the user asks to remove empty files or empty folders. Not executed until approved.",
                schema("folder" to "Folder to clean, e.g. Download", "reason" to "Why, a few words", required = listOf("folder")),
            ),
            ToolSpec(
                "propose_clean_junk",
                "Plan a full clean-up of a folder and all its subfolders in one go: extra copies of the same file " +
                    "(checked by content, the oldest is kept), app installers (.apk), unfinished downloads and temp files, " +
                    "empty files and empty folders. Use it whenever the user asks to clean up, clear junk or free space " +
                    "without naming files. Everything goes to the bin. Not executed until approved.",
                buildJsonObject {
                    put("type", "object")
                    putJsonObject("properties") {
                        putJsonObject("folder") {
                            put("type", "string")
                            put("description", "Folder to clean, e.g. Download")
                        }
                        putJsonObject("kinds") {
                            put("type", "array")
                            putJsonObject("items") { put("type", "string") }
                            put("description", "Leave out to check everything. Or some of: copies, installers, leftovers, empty")
                        }
                    }
                    putJsonArray("required") { add(JsonPrimitive("folder")) }
                },
            ),
            ToolSpec(
                "propose_sort_by_type",
                "Plan moving every loose file in a folder into one folder per kind (Images, Videos, Audio, Documents, " +
                    "Spreadsheets, Slides, Archives, APKs, Other) or, with by=extension, one folder per file type " +
                    "(PDF, JPG, MP4...). Use it when the user asks to sort or arrange files by type. Not executed until approved.",
                schema(
                    "folder" to "Folder the files are in now, e.g. Download",
                    "by" to "kind (default) or extension",
                    "to_folder" to "Optional: where the new folders go. Leave out to put them inside the folder itself",
                    "reason" to "Why, a few words",
                    required = listOf("folder"),
                ),
            ),
            ToolSpec(
                "propose_zip",
                "Plan packing folders or files into one new .zip file. The originals stay. By default the zip goes " +
                    "next to the first item, named after it (or after the folder they are in, for several). Not executed until approved.",
                buildJsonObject {
                    put("type", "object")
                    putJsonObject("properties") {
                        putJsonObject("paths") {
                            put("type", "array")
                            putJsonObject("items") { put("type", "string") }
                            put("description", "Full paths from list_dir of the folders or files to zip")
                        }
                        putJsonObject("to") {
                            put("type", "string")
                            put("description", "Optional: full path for the zip, e.g. Download/Holiday.zip. Leave out for the default")
                        }
                        putJsonObject("reason") {
                            put("type", "string")
                            put("description", "Why, a few words")
                        }
                    }
                    putJsonArray("required") { add(JsonPrimitive("paths")) }
                },
            ),
            ToolSpec(
                "propose_copy",
                "Plan copying files or folders into a folder, also between places (phone to NAS). The originals " +
                    "stay. The folder is created if missing. Files already there with the same name and size are " +
                    "left out; a different file with the same name gets a (2) name. Not executed until approved.",
                buildJsonObject {
                    put("type", "object")
                    putJsonObject("properties") {
                        putJsonObject("paths") {
                            put("type", "array")
                            putJsonObject("items") { put("type", "string") }
                            put("description", "Full paths from list_dir of the files or folders to copy, up to $MAX_BATCH")
                        }
                        putJsonObject("to_folder") {
                            put("type", "string")
                            put("description", "Folder to copy them into, e.g. NAS/Photos/2026")
                        }
                        putJsonObject("reason") {
                            put("type", "string")
                            put("description", "Why, a few words")
                        }
                    }
                    putJsonArray("required") {
                        add(JsonPrimitive("paths"))
                        add(JsonPrimitive("to_folder"))
                    }
                },
            ),
            ToolSpec(
                "propose_unzip",
                "Plan unpacking a .zip file into a new folder next to it, named after the zip. The zip stays. " +
                    "Only .zip files (not .rar or .7z, not zips with a password). Not executed until approved.",
                schema(
                    "path" to "Full path of the .zip from list_dir",
                    "to" to "Optional: full path of the new folder. Leave out for the default",
                    "reason" to "Why, a few words",
                    required = listOf("path"),
                ),
            ),
            ToolSpec(
                "unpropose",
                "Take changes out of the waiting plan. Give a path for one change, or take out a whole group in one " +
                    "call with kind, folder, extensions or name_contains (together they narrow it down). " +
                    "kind=bin takes out everything going to the bin.",
                schema(
                    "path" to "Path used in one planned change (where it is now or where it goes)",
                    "paths" to "Several such paths, one on each line",
                    "kind" to "Every change of this kind: bin, move, copy, zip, folder or all",
                    "folder" to "Only changes to things in this folder, or going into it",
                    "extensions" to "Only these file types, e.g. pdf, jpg",
                    "name_contains" to "Only names containing this, any case",
                    required = emptyList(),
                ),
            ),
            ToolSpec(
                "remember",
                "Save a short fact for future chats: something the user asks you to remember, a lasting preference, or what " +
                    "a word means to them (e.g. \"In Download, junk means installers and empty folders\"). Name the folder " +
                    "when the fact is about one. Not for one-off requests.",
                schema("fact" to "The fact, one short sentence", required = listOf("fact")),
            ),
            ToolSpec(
                "show_files",
                "Show files to the user as pictures in the chat (photo and video thumbnails, app icons). They can open " +
                    "or play each one and tick files to move to the bin. Use it whenever the user wants to see, look " +
                    "through, check or pick files. Up to $MAX_SHOWN files.",
                buildJsonObject {
                    put("type", "object")
                    putJsonObject("properties") {
                        putJsonObject("paths") {
                            put("type", "array")
                            putJsonObject("items") { put("type", "string") }
                            put("description", "Full paths from list_dir")
                        }
                        putJsonObject("title") {
                            put("type", "string")
                            put("description", "A few words, e.g. Videos in Downloads")
                        }
                    }
                    putJsonArray("required") { add(JsonPrimitive("paths")) }
                },
            ),
            ToolSpec(
                "find_picture",
                "Find where a picture the user attached is saved: searches their folders for the same picture by its " +
                    "original name, file size and what it looks like (also finds shrunk or resent copies). Use it when " +
                    "they attach a picture and ask where it is, if they have it, or to find it.",
                schema(
                    "picture" to "Which attached picture, counting from 1 in this chat. Leave out for the latest one(s)",
                    "path" to "Only search this folder. Leave out to search all their folders",
                    required = emptyList(),
                ),
            ),
            ToolSpec(
                "open_folder",
                "Take the user to a folder in the app's Files tab, where they can browse it. Use it when they ask " +
                    "to go to, open or be taken to a folder. A file's path opens the folder it is in.",
                schema("path" to "Folder path from list_dir, e.g. Download/Seal/Videos", required = listOf("path")),
            ),
            ToolSpec(
                "look_at",
                "See inside photos and videos: returns the photo, or $MAX_FRAMES frames from across each video, as pictures. " +
                    "Use it to say what a file shows, or to sort or rename files by what's in them. Up to $MAX_LOOK files.",
                buildJsonObject {
                    put("type", "object")
                    putJsonObject("properties") {
                        putJsonObject("paths") {
                            put("type", "array")
                            putJsonObject("items") { put("type", "string") }
                            put("description", "Full paths from list_dir")
                        }
                    }
                    putJsonArray("required") { add(JsonPrimitive("paths")) }
                },
            ),
            ToolSpec(
                "file_details",
                "Details of photos, videos and music: size in pixels, length, frame rate, format, camera, date taken, " +
                    "plus file size and date. Up to 10 files.",
                buildJsonObject {
                    put("type", "object")
                    putJsonObject("properties") {
                        putJsonObject("paths") {
                            put("type", "array")
                            putJsonObject("items") { put("type", "string") }
                            put("description", "Full paths from list_dir")
                        }
                    }
                    putJsonArray("required") { add(JsonPrimitive("paths")) }
                },
            ),
            ToolSpec(
                "undo_last_change",
                "Put back the last change the user applied (a plan, Quick sort, Quick tidy or a change in Files), " +
                    "exactly like the app's Undo button. Runs straight away. Call again to undo the change before that.",
                schema(required = emptyList()),
            ),
            ToolSpec(
                "finish",
                "Finish planning.",
                schema("summary" to "Under 8 simple words, e.g. Photos and PDFs into folders", required = listOf("summary")),
            ),
        )
    }
}

/** The kinds of change unpropose can take out of a plan together. */
internal enum class ChangeKind(val label: String, private vararg val words: String) {
    Bin("to the bin", "bin", "delete", "trash"),
    Move("moves", "move", "rename", "sort"),
    Copy("copies", "copy", "copie"),
    Zip("zips", "zip", "unzip"),
    Folder("new folders", "folder", "new folder", "mkdir"),
    All("everything", "all", "everything"),
    ;

    fun fits(a: PlannedAction): Boolean = when (this) {
        Bin -> a is PlannedAction.Delete
        Move -> a is PlannedAction.Move
        Copy -> a is PlannedAction.Copy
        Zip -> a is PlannedAction.Zip || a is PlannedAction.Unzip
        Folder -> a is PlannedAction.Mkdir
        All -> true
    }

    companion object {
        fun from(word: String): ChangeKind? = entries.firstOrNull { word.trim().removeSuffix("s") in it.words }
    }
}

@Serializable
private data class SessionSnapshot(
    val request: String,
    val messages: List<JsonObject>,
    val actions: List<PlannedAction>,
    val summary: String,
    val clues: List<PictureClue> = emptyList(),
    val latestClues: Int = 0,
)

/** The AI ended its turn without saying anything the user could read. */
class NoReplyException : Exception("The AI didn't answer. Send your message again, or start a new chat.")
