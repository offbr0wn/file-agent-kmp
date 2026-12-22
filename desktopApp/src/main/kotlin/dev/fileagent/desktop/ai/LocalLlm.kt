package dev.fileagent.desktop.ai

import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.ThinkingConfig
import com.google.ai.edge.litertlm.tool
import dev.fileagent.app.data.SavedValues
import dev.fileagent.llm.AssistantTurn
import dev.fileagent.llm.LlmClient
import dev.fileagent.llm.ToolSpec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/** The AI on this computer did not start, or could not finish a reply. The library's own words are in [cause]. */
class LocalAiException(cause: Throwable, val started: Boolean = true) : Exception("The AI on this computer has a problem", cause)

/**
 * Runs the AI on the computer itself with Google's LiteRT-LM. Nothing is sent anywhere.
 * It speaks the same message shape as the online AIs, so the agent does not care which is used.
 */
class LocalLlm(private val model: File, private val cache: File, private val saved: SavedValues) : LlmClient {
    private var engine: Engine? = null
    private var graphicsUnproven = false
    private var calls = 0
    private val lock = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var rest: Job? = null

    /** Gives the memory back (about 3 GB). */
    suspend fun unload() = lock.withLock { close() }

    private fun close() {
        runCatching { engine?.close() }
        engine = null
    }

    override suspend fun complete(system: String, messages: List<JsonObject>, tools: List<ToolSpec>): AssistantTurn {
        rest?.cancel()
        return try {
            lock.withLock { withContext(Dispatchers.Default) { answer(system, messages, tools) } }
        } finally {
            rest = scope.launch {
                delay(REST_AFTER_MS)
                unload()
            }
        }
    }

    private suspend fun answer(system: String, messages: List<JsonObject>, tools: List<ToolSpec>): AssistantTurn {
        check(model.isFile) { "The AI for this computer is not downloaded" }
        val local = LocalMessages.toLocal(messages)
        check(local.isNotEmpty()) { "Nothing to send" }
        val fixed = system.length + tools.sumOf { it.description.length + it.inputSchema.toString().length }
        var budget = (MAX_TOKENS - REPLY_TOKENS) * CHARS_PER_TOKEN - fixed
        while (true) {
            // A long chat can outgrow the small model's memory, so the oldest messages are left out.
            val kept = local.drop(LocalMessages.fitFrom(local.map { it.chars }, local.map { it.startsTurn }, budget)).map { it.message }
            val config = ConversationConfig(
                systemInstruction = Contents.of(system),
                initialMessages = kept.dropLast(1),
                tools = tools.map { tool(LocalMessages.SpecTool(it)) },
                // The app runs the tools itself, so every change still goes through the plan.
                automaticToolCalling = false,
                thinkingConfig = ThinkingConfig(enableThinking = false),
            )
            val reply = try {
                load().createConversation(config).use { it.ask(kept.last()) }
            } catch (e: CancellationException) {
                graphicsWork()
                throw e
            } catch (e: LocalAiException) {
                throw e
            } catch (e: Exception) {
                // Still too long (the guess at its size was low): try again with half as much.
                if (isTooLong(e) && kept.size > 1 && budget > MIN_BUDGET) {
                    budget /= 2
                    continue
                }
                // The library can fail to read a tool call the model wrote (for example an empty
                // path). Read it ourselves so the chat carries on; otherwise say so plainly.
                val read = (if (LocalToolCalls.isParseError(e)) LocalToolCalls.recover(e) else null) ?: throw LocalAiException(e)
                graphicsWork()
                return turn(read.text, read.calls)
            }
            graphicsWork()
            return turn(
                reply.contents.contents.filterIsInstance<Content.Text>().joinToString("") { it.text },
                reply.toolCalls.map { it.name to (LocalMessages.toJson(it.arguments) as? JsonObject ?: JsonObject(emptyMap())) },
            )
        }
    }

    private fun turn(text: String, asked: List<Pair<String, JsonObject>>) =
        LocalMessages.turn(LocalToolCalls.cleanText(text), asked) { "local_${++calls}" }

    /** The library answers in one go and can't hear a coroutine being stopped, so Stop is passed on to it. */
    private suspend fun Conversation.ask(question: Message): Message = coroutineScope {
        val answered = AtomicBoolean(false)
        val stop = launch(Dispatchers.IO, CoroutineStart.UNDISPATCHED) {
            try {
                awaitCancellation()
            } finally {
                if (!answered.get()) runCatching { cancelProcess() }
            }
        }
        val reply = try {
            sendMessage(question)
        } catch (e: Exception) {
            ensureActive()
            throw e
        } finally {
            answered.set(true)
            stop.cancel()
        }
        ensureActive()
        reply
    }

    /**
     * The graphics chip is much faster, but not every computer can run the model on it. A note is
     * saved before trying and only taken back once it worked, so a computer that crashes on it uses
     * the slower, safe way next time.
     */
    private fun load(): Engine {
        engine?.let { return it }
        cache.mkdirs()
        if (saved.get(GRAPHICS_BAD) == null) {
            saved.put(GRAPHICS_BAD to "trying")
            start(Backend.GPU())?.let {
                graphicsUnproven = true
                return it
            }
        }
        return start(Backend.CPU()) ?: throw LocalAiException(startProblem ?: IllegalStateException("It did not start"), started = false)
    }

    private var startProblem: Throwable? = null

    private fun start(backend: Backend): Engine? {
        val config = EngineConfig(model.path, backend, maxNumTokens = MAX_TOKENS, cacheDir = cache.path)
        // A missing part of the system is an Error, not an Exception: the other way may still work.
        return runCatching { Engine(config).also { it.initialize() } }.onFailure { startProblem = it }.getOrNull()?.also { engine = it }
    }

    private fun graphicsWork() {
        if (!graphicsUnproven) return
        graphicsUnproven = false
        saved.put(GRAPHICS_BAD to null)
    }

    private companion object {
        const val GRAPHICS_BAD = "local_graphics_bad"
        const val MAX_TOKENS = 8192

        /** Room kept for the model's reply. */
        const val REPLY_TOKENS = 1024

        /** A careful guess: file names and paths split into more tokens than plain words. */
        const val CHARS_PER_TOKEN = 3
        const val MIN_BUDGET = 2000
        const val REST_AFTER_MS = 5 * 60_000L

        fun isTooLong(e: Throwable) = generateSequence(e) { it.cause }.any { it.message.orEmpty().contains("too long", ignoreCase = true) }
    }
}
