package dev.fileagent.app

import dev.fileagent.app.account.HostedAccount
import dev.fileagent.app.account.Store
import dev.fileagent.app.ai.GEMINI_MAX_TOKENS
import dev.fileagent.app.ai.LocalAiException
import dev.fileagent.app.ai.LocalLlm
import dev.fileagent.app.ai.LocalModel
import dev.fileagent.app.ai.ModelCatalog
import dev.fileagent.app.ai.ModelInfo
import dev.fileagent.app.ai.geminiThinks
import dev.fileagent.app.ai.noFreeQuota
import dev.fileagent.app.ai.startingModel
import dev.fileagent.app.backup.CloudBackup
import dev.fileagent.app.chat.AgentRunner
import dev.fileagent.app.chat.ChatContext
import dev.fileagent.app.chat.ChatStore
import dev.fileagent.app.chat.FreeSpaceScanner
import dev.fileagent.app.chat.MediaLook
import dev.fileagent.app.chat.SpaceJunkFinder
import dev.fileagent.app.data.Vault
import dev.fileagent.app.nas.NasScanner
import android.content.Context
import android.os.Environment
import dev.fileagent.agent.FileAgent
import dev.fileagent.agent.PlanExecutor
import dev.fileagent.agent.UndoBatch
import dev.fileagent.app.account.AccountRepository
import dev.fileagent.app.account.HostedAccountApi
import dev.fileagent.app.ai.AiRepository
import dev.fileagent.app.ai.GraphAiSettings
import dev.fileagent.app.data.FileWorkRunner
import dev.fileagent.app.data.ForegroundFileWork
import dev.fileagent.app.data.HistoryUndo
import dev.fileagent.app.data.PlacesRepository
import dev.fileagent.app.data.UndoHistory
import dev.fileagent.app.files.FilesRepository
import dev.fileagent.app.files.PlacesFilesRepository
import dev.fileagent.fs.AndroidFileSystem
import dev.fileagent.fs.PlacesFileSystem
import dev.fileagent.fs.RootBackend
import dev.fileagent.fs.SmbFileSystem
import dev.fileagent.llm.AnthropicClient
import dev.fileagent.llm.AssistantTurn
import dev.fileagent.llm.LlmClient
import dev.fileagent.llm.OpenAiClient
import dev.fileagent.llm.ToolSpec
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** The request format a provider speaks. */
enum class AiFormat { Anthropic, OpenAi }

/**
 * AI providers. Claude and DeepSeek speak the Anthropic Messages format; the rest speak OpenAI's.
 * [defaults] are used until the live list is fetched from [modelsUrl] (fetched as soon as a key is typed).
 * Enum names are saved in settings: don't rename them.
 */
enum class Provider(
    val label: String,
    val keySite: String,
    val baseUrl: String,
    val modelsUrl: String,
    val defaults: List<ModelInfo>,
    val format: AiFormat = AiFormat.OpenAi,
    /** True for providers the user brings their own key for. */
    val ownKey: Boolean = true,
) {
    /** Our paid AI: no setup, runs on our server, paid for with the plan or top-ups. */
    Hosted(
        "File Agent AI",
        "",
        HostedAccount.SERVER,
        "",
        listOf(ModelInfo("deepseek-flash", "File Agent AI", true)),
        AiFormat.Anthropic,
        ownKey = false,
    ),
    Claude(
        "Claude",
        "console.anthropic.com",
        "https://api.anthropic.com",
        "https://api.anthropic.com/v1/models?limit=100",
        listOf(
            ModelInfo("claude-sonnet-5-5", "Claude Sonnet 5.5", true),
            ModelInfo("claude-haiku-5-5", "Claude Haiku 5.5", true),
            ModelInfo("claude-opus-5-5", "Claude Opus 5.5", true),
        ),
        AiFormat.Anthropic,
    ),
    DeepSeek(
        "DeepSeek",
        "platform.deepseek.com",
        "https://api.deepseek.com/anthropic",
        "https://api.deepseek.com/models",
        listOf(
            ModelInfo("deepseek-flash", "DeepSeek V4.1 Flash", true),
            ModelInfo("deepseek-v4-pro", "DeepSeek V4 Pro", false),
        ),
        AiFormat.Anthropic,
    ),
    OpenAI(
        "OpenAI",
        "platform.openai.com/api-keys",
        "https://api.openai.com/v1",
        "https://api.openai.com/v1/models",
        listOf(ModelInfo("gpt-5.5", "GPT 5.5", true)),
    ),
    Gemini(
        "Gemini",
        "aistudio.google.com/apikey",
        "https://generativelanguage.googleapis.com/v1beta/openai",
        "https://generativelanguage.googleapis.com/v1beta/openai/models",
        listOf(
            ModelInfo("gemini-flash-latest", "Gemini Flash", true),
            ModelInfo("gemini-pro-latest", "Gemini Pro", true),
        ),
    ),
    Mistral(
        "Mistral",
        "console.mistral.ai/api-keys",
        "https://api.mistral.ai/v1",
        "https://api.mistral.ai/v1/models",
        listOf(
            ModelInfo("mistral-medium-latest", "Mistral Medium", true),
            ModelInfo("mistral-large-latest", "Mistral Large", null),
            ModelInfo("mistral-small-latest", "Mistral Small", null),
        ),
    ),
    Groq(
        "Groq",
        "console.groq.com/keys",
        "https://api.groq.com/openai/v1",
        "https://api.groq.com/openai/v1/models",
        listOf(
            ModelInfo("openai/gpt-oss-120b", "GPT OSS 120b", false),
            ModelInfo("llama-3.3-70b-versatile", "Llama 3.3 70b Versatile", false),
        ),
    ),
    OpenRouter(
        "OpenRouter",
        "openrouter.ai/keys",
        "https://openrouter.ai/api/v1",
        "https://openrouter.ai/api/v1/models",
        listOf(ModelInfo("openrouter/auto", "Auto (OpenRouter picks)", null)),
    ),
    XAI(
        "Grok (xAI)",
        "console.x.ai",
        "https://api.x.ai/v1",
        "https://api.x.ai/v1/models",
        listOf(ModelInfo("grok-4-latest", "Grok 4", true)),
    ),

    /** Any OpenAI-compatible server (Together, Fireworks, Perplexity, LM Studio...): the user types its address. */
    Custom("Other", "", "", "", emptyList()),

    /** Runs on the phone itself: no key, no internet, nothing sent anywhere. */
    Local("On phone", "", "", "", listOf(ModelInfo("gemma-4-e2b", "Gemma 4 (on this phone)", false)), ownKey = false),
    ;

    /** The first built-in model, or "" when the provider has none (Other). */
    val model: String get() = defaults.firstOrNull()?.id.orEmpty()

    companion object {
        /** The bring-your-own-key providers, in the order the picker shows them. */
        val ownKeyProviders: List<Provider> get() = entries.filter { it.ownKey }
    }
}

/** Where a place is. [key] is what places.json saves, so old saves still load. */
enum class PlaceType(val key: String) {
    Local("local"),
    Smb("smb"),
    ;

    companion object {
        /** Anything unknown is a phone folder, as before. */
        fun from(key: String?) = entries.firstOrNull { it.key == key } ?: Local
    }
}

/** A folder the AI is allowed to use: on the phone, or an SMB share on a NAS. */
data class PlaceConfig(
    val name: String,
    val type: PlaceType,
    val enabled: Boolean = true,
    val localPath: String = "",
    val host: String = "",
    val share: String = "",
    val folder: String = "",
    val user: String = "",
    val password: String = "",
    /** The NAS's own name, like SHASHANK-NAS. Blank until known. */
    val server: String = "",
) {
    val description: String
        get() = if (type == PlaceType.Smb) {
            "NAS · ${server.ifBlank { host }}${if (folder.isBlank()) "" else " · $folder"}"
        } else {
            "Phone: /$localPath"
        }

    fun toJson(): JSONObject = JSONObject()
        .put("name", name).put("type", type.key).put("enabled", enabled)
        .put("localPath", localPath).put("host", host).put("share", share)
        .put("folder", folder).put("user", user).put("password", Vault.seal(password).orEmpty()) // not saved if it can't be locked
        .put("server", server)

    companion object {
        fun fromJson(o: JSONObject) = PlaceConfig(
            name = o.optString("name"), type = PlaceType.from(o.optString("type")),
            enabled = o.optBoolean("enabled", true), localPath = o.optString("localPath"),
            host = o.optString("host"), share = o.optString("share"), folder = o.optString("folder"),
            user = o.optString("user"), password = Vault.open(o.optString("password")),
            server = o.optString("server"),
        )
    }
}

/** Tiny manual DI. */
class AppGraph(context: Context) {
    private val prefs = context.getSharedPreferences("file_agent", Context.MODE_PRIVATE)
    private val undoFile = File(context.filesDir, "undo.json")
    private val json = Json { ignoreUnknownKeys = true }

    val fs = AndroidFileSystem(Environment.getExternalStorageDirectory())

    private val http = HttpClient(OkHttp) {
        // Big folders make long AI requests: allow up to 3 min of silence per call.
        install(HttpTimeout) {
            connectTimeoutMillis = 30_000
            socketTimeoutMillis = 180_000
            requestTimeoutMillis = 300_000
        }
    }

    /** The paid File Agent AI account. */
    val hosted = HostedAccount(http, prefs)

    /** Changes with every message the user sends; the server counts one message per id. */
    @Volatile var requestId: String = java.util.UUID.randomUUID().toString()

    /** The open chat, so the server can group its AI steps into one conversation in Sentry. */
    @Volatile var conversationId: String = ""

    /** The on-phone AI: its model file, and the engine that runs it. */
    val localModel = LocalModel(context, prefs)
    val localLlm = LocalLlm(context, localModel, prefs)

    /** Always calls the selected provider with the selected model. Built per call so a model change applies at once. */
    val llm: LlmClient = object : LlmClient {
        override suspend fun complete(system: String, messages: List<JsonObject>, tools: List<ToolSpec>): AssistantTurn {
            val p = provider
            if (p == Provider.Local) return localLlm.complete(system, messages, tools)
            if (p == Provider.Hosted) {
                val token = hosted.ensure()
                val id = requestId
                val chat = conversationId
                return AnthropicClient(
                    http,
                    apiKey = { token },
                    model = p.model,
                    baseUrl = p.baseUrl,
                    extraHeaders = { mapOf("x-request-id" to id, "x-conversation-id" to chat) },
                ).complete(system, messages, tools)
            }
            if (p.format == AiFormat.OpenAi) {
                val model = modelFor(p)
                return try {
                    openAi(p, model).complete(system, messages, tools)
                } catch (err: dev.fileagent.llm.AiApiException) {
                    // A free Gemini key gets no quota at all for Pro models: move to Flash and answer with that.
                    val flash = if (p == Provider.Gemini && noFreeQuota(err)) {
                        (startingModel(p, models.list(p))?.id ?: p.model).takeIf { it != model }
                    } else {
                        null
                    }
                    if (flash == null) throw err
                    setModel(p, flash)
                    runner.note(context.getString(R.string.chat_switched_to_free_model, models.info(p, flash).name))
                    openAi(p, flash).complete(system, messages, tools)
                }
            }
            return AnthropicClient(
                http,
                apiKey = { keyFor(p) },
                model = modelFor(p),
                baseUrl = p.baseUrl,
                disableThinking = p == Provider.DeepSeek,
            ).complete(system, messages, tools)
        }
    }

    private fun openAi(p: Provider, model: String) = OpenAiClient(
        http,
        apiKey = { keyFor(p) },
        model = model,
        baseUrl = baseUrlFor(p),
        // OpenAI's newer models refuse max_tokens.
        maxTokensField = if (p == Provider.OpenAI) "max_completion_tokens" else "max_tokens",
        extraHeaders = { if (p == Provider.OpenRouter) mapOf("X-Title" to "File Agent") else emptyMap() },
        // Gemini counts its thinking in max_tokens: at high effort it can spend them all and send back
        // no words, which looked like the message was ignored. Low effort leaves room and answers faster.
        maxTokens = if (p == Provider.Gemini) GEMINI_MAX_TOKENS else 8192,
        extraBody = if (p == Provider.Gemini && geminiThinks(model)) {
            mapOf("reasoning_effort" to kotlinx.serialization.json.JsonPrimitive("low"))
        } else {
            emptyMap()
        },
    )

    /** Which models each provider has, fetched live. */
    val models = ModelCatalog(http, prefs) { baseUrlFor(it) }

    /** Where to send requests for [p]. For Other it's the address the user typed, e.g. https://api.together.xyz/v1. */
    fun baseUrlFor(p: Provider): String = if (p == Provider.Custom) customBaseUrl else p.baseUrl

    var customBaseUrl: String
        get() = prefs.getString("base_url_Custom", "") ?: ""
        set(v) = prefs.edit().putString("base_url_Custom", v.trim().trimEnd('/')).commit().let { }

    /** The model id to send for [p]: the user's choice, or the provider's first model. */
    fun modelFor(p: Provider): String {
        val saved = prefs.getString("model_${p.name}", null)?.takeIf { it.isNotBlank() } ?: return p.model
        // Names like "deepseek/deepseek-v4.1-flash-1017" are reseller names. DeepSeek itself calls it deepseek-flash.
        if (p == Provider.DeepSeek && '/' in saved) return p.model.also { setModel(p, it) }
        return saved
    }

    fun setModel(p: Provider, model: String) = prefs.edit().putString("model_${p.name}", model.trim()).apply()

    // ---- memory: facts the AI keeps across chats ---------------------------

    fun loadMemory(): List<String> = runCatching {
        val arr = JSONArray(prefs.getString("memory", "[]"))
        (0 until arr.length()).map { arr.getString(it) }
    }.getOrDefault(emptyList())

    /**
     * The saved facts a chat with these [places] should hear: everything except facts that name
     * another of the user's folders, which would only distract the AI in this chat.
     */
    fun memoryFor(places: List<String>): List<String> = ChatContext.factsFor(loadMemory(), places, loadPlaces().map { it.name })

    fun saveMemory(facts: List<String>) {
        val arr = JSONArray()
        facts.takeLast(50).forEach { arr.put(it) }
        prefs.edit().putString("memory", arr.toString()).apply()
    }

    @Synchronized
    fun addMemory(fact: String) {
        val f = fact.trim()
        if (f.isEmpty()) return
        saveMemory(loadMemory().filterNot { it.equals(f, ignoreCase = true) } + f)
    }

    fun removeMemory(fact: String) = saveMemory(loadMemory() - fact)

    /** Finds NAS drives on the Wi-Fi. */
    val nasScanner = NasScanner(context)

    /** Saved chats, in app-private storage. */
    private val chatStore = ChatStore(File(context.filesDir, "chats"))

    init {
        tidyPlaceNames()
        runCatching { sealSecrets() }
    }

    /** Old place name -> new name, for chats saved before a rename. */
    private fun placeRenames(): Map<String, String> = runCatching {
        val o = JSONObject(prefs.getString("place_renames", "{}") ?: "{}")
        o.keys().asSequence().associateWith { o.getString(it) }
    }.getOrDefault(emptyMap())

    /** Background AI runs, shared by the screen and [AgentService]. Uses only the allowed places. */
    val runner = AgentRunner(
        newAgent = { names ->
            // The on-phone model is small: give it shorter folder listings and fewer steps.
            val small = provider == Provider.Local
            val mediaLook = MediaLook({ placesFs(names) }, ::localFileFor)
            FileAgent(
                llm, placesFs(names), maxSteps = if (small) 24 else 40, maxListing = if (small) 60 else 200,
                memory = { memoryFor(names) }, onRemember = { addMemory(it) }, replyStyle = { replyStyle.key },
                media = mediaLook,
                // File Agent AI (Claude Haiku) sees pictures; other models only if they say they can.
                canSee = {
                    provider == Provider.Hosted ||
                        (provider != Provider.Local && models.info(provider, modelFor(provider)).vision != false)
                },
                modelName = { if (provider == Provider.Hosted) "File Agent AI, powered by Claude Haiku" else modelFor(provider) },
                // All places, not just this chat's: the last change may be from Files or another chat.
                undo = HistoryUndo(undoHistory) { PlanExecutor(placesFs()).undo(it) },
                placeWhere = { name -> loadPlaces().firstOrNull { it.name == name }?.let(::whereForAi) },
                slowPlace = { name -> loadPlaces().firstOrNull { it.name == name }?.type == PlaceType.Smb },
                pictures = mediaLook,
                small = small,
                junk = SpaceJunkFinder(
                    scanner = { placesFs(names).let { fs -> FreeSpaceScanner(fs::list, fs::openIn) } },
                    slow = { name -> loadPlaces().firstOrNull { it.name == name }?.type == PlaceType.Smb },
                ),
            )
        },
        store = chatStore,
        defaultPlaces = { defaultChatPlaces() },
        fixPlaces = { names -> placeRenames().let { r -> names.map { r[it] ?: it }.distinct() } },
        onPlacesChosen = { lastChatPlaces = it },
        errorText = { err ->
            when {
                err is LocalAiException -> context.getString(R.string.chat_local_ai_mixed_up)
                err is dev.fileagent.agent.NoReplyException && provider == Provider.Local ->
                    context.getString(R.string.chat_local_ai_no_answer)
                else -> err.message ?: err.toString()
            }
        },
        onNewMessage = { chatId ->
            requestId = java.util.UUID.randomUUID().toString()
            conversationId = chatId
        },
        onChatsChanged = { backupSoon() },
    )

    /** Encrypted cloud backup of chats. Only runs while the app is open. */
    val backup = CloudBackup(context, hosted)

    /** Lives as long as the app process, so a file move isn't cut off when the screen closes. */
    val appScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main)

    /** The File Agent AI account (plan, messages left), shared by the chat and account screens. */
    val accountRepository by lazy { AccountRepository(HostedAccountApi(hosted)) }

    /** Payments: Stripe in the GitHub version, Google Play Billing in the Play version. */
    val store: Store by lazy { makeStore(context.applicationContext as android.app.Application, hosted) }

    /** The saved places, shared by every feature. */
    val placesRepository by lazy { PlacesRepository(::loadPlaces, ::savePlaces) }

    /** Files other apps send with "Open with" and "Share", for the viewer and the chat. */
    val incomingFiles: dev.fileagent.app.data.IncomingFiles by lazy {
        dev.fileagent.app.data.GraphIncomingFiles(context.applicationContext as android.app.Application, placesRepository)
    }

    /** The active AI, shared by the chat and the AI settings. */
    val aiRepository by lazy { AiRepository(GraphAiSettings(this)) }

    /** Auto-tidy's folders and last report, shared by Settings, Files, Home and the evening run. */
    val autoTidy by lazy {
        val app = context.applicationContext
        dev.fileagent.app.autotidy.AutoTidyRepository(dev.fileagent.app.autotidy.PrefsAutoTidyStore(prefs)).also { repo ->
            repo.onFoldersChanged = { AutoTidyWorker.schedule(app, it.isNotEmpty()) }
        }
    }

    /** Changes that can be undone, shared by chat plans and the file manager. */
    val undoHistory by lazy { UndoHistory(::loadUndo, ::saveUndo) }

    /** Runs file work held open by the foreground service. */
    val fileWork: FileWorkRunner = ForegroundFileWork(context.applicationContext, appScope)

    /** The file manager's view of the saved places. */
    val filesRepository: FilesRepository = PlacesFilesRepository { placesFs() }

    /** True while the screen is showing. Backups and polling only run then. */
    val foreground = kotlinx.coroutines.flow.MutableStateFlow(false)
    var inForeground: Boolean
        get() = foreground.value
        set(v) {
            foreground.value = v
            if (v) unloadJob?.cancel() else unloadLocalModelLater()
        }
    private var backupJob: kotlinx.coroutines.Job? = null
    private var unloadJob: kotlinx.coroutines.Job? = null

    /**
     * The on-phone model holds gigabytes of memory. Once the app has been out of sight for a
     * minute, give it back. It loads again on the next on-phone reply.
     */
    private fun unloadLocalModelLater() {
        unloadJob?.cancel()
        unloadJob = appScope.launch {
            kotlinx.coroutines.delay(60_000)
            if (!inForeground) localLlm.unload()
        }
    }

    /** Uploads chat changes a few seconds after they stop, while the app is open. */
    fun backupSoon() {
        if (!inForeground) return
        backupJob?.cancel()
        backupJob = appScope.launch {
            kotlinx.coroutines.delay(5_000)
            backup.sync()
        }
    }

    fun stopBackup() {
        backupJob?.cancel()
        backupJob = null
    }

    /** Folders a new chat starts with: the last chat's choice, else the first saved place. */
    fun defaultChatPlaces(): List<String> {
        val names = loadPlaces().map { it.name }
        val last = lastChatPlaces.filter { it in names }
        return last.ifEmpty { names.take(1) }
    }

    var lastChatPlaces: List<String>
        get() = runCatching {
            val arr = JSONArray(prefs.getString("last_chat_places", "[]"))
            (0 until arr.length()).map { arr.getString(it) }
        }.getOrDefault(emptyList())
        set(v) {
            val arr = JSONArray()
            v.forEach { arr.put(it) }
            prefs.edit().putString("last_chat_places", arr.toString()).apply()
        }

    // ---- places ------------------------------------------------------------

    private val storage = Environment.getExternalStorageDirectory()

    // NOTE: NAS passwords are stored in app-private settings. Use Keystore for a real release.
    fun loadPlaces(): List<PlaceConfig> {
        val raw = prefs.getString("places", null)
            ?: return listOf(PlaceConfig(name = "Download", type = PlaceType.Local, localPath = "Download"))
        // File lists ask this for every row they draw, so the saved text is only read again when it changes.
        parsedPlaces?.let { (text, list) -> if (text == raw) return list }
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { PlaceConfig.fromJson(arr.getJSONObject(it)) }
        }.getOrDefault(emptyList()).also { parsedPlaces = raw to it }
    }

    /** The places text last read, and what it held. */
    @Volatile
    private var parsedPlaces: Pair<String, List<PlaceConfig>>? = null

    /**
     * Older builds named NAS folders "192.168.1.65 Photos". Rename them to just the share
     * ("Photos") once, and carry the last chat's ticks over. Returns true if anything changed.
     */
    fun tidyPlaceNames(): Boolean {
        val places = loadPlaces()
        val taken = places.map { it.name }.toMutableSet()
        val renames = mutableMapOf<String, String>()
        val fixed = places.map { p ->
            val short = p.name.removePrefix(p.host).trim()
            if (p.type == PlaceType.Smb && p.host.isNotBlank() && p.name.startsWith(p.host + " ") && short.isNotBlank() && short !in taken) {
                taken += short
                renames[p.name] = short
                p.copy(name = short)
            } else {
                p
            }
        }
        if (renames.isEmpty()) return false
        savePlaces(fixed)
        val all = JSONObject(placeRenames() + renames)
        prefs.edit().putString("place_renames", all.toString()).apply()
        lastChatPlaces = lastChatPlaces.map { renames[it] ?: it }
        return true
    }

    fun savePlaces(places: List<PlaceConfig>) {
        val arr = JSONArray()
        places.forEach { arr.put(it.toJson()) }
        prefs.edit().putString("places", arr.toString()).apply()
        cached = null
    }

    /**
     * Where a place is, in words for the AI. A nested phone folder says which folder holds it,
     * so the AI knows that outer folder is not in the chat.
     */
    private fun whereForAi(p: PlaceConfig): String = when {
        p.type == PlaceType.Smb -> "NAS share ${p.share}${if (p.folder.isBlank()) "" else "/${p.folder.trim('/')}"}"
        p.localPath.isBlank() -> "the whole phone"
        p.localPath.contains('/') -> {
            val outer = p.localPath.trim('/').substringBeforeLast('/')
            "phone folder ${p.localPath.trim('/')}, inside $outer. Files directly in $outer are not in this chat"
        }
        else -> "phone folder ${p.localPath}"
    }

    /** Top-level folders on the phone, to offer as places. */
    fun phoneFolders(): List<String> = storage.listFiles()?.filter { it.isDirectory && !it.name.startsWith(".") && it.name != "Android" }
        ?.map { it.name }?.sorted().orEmpty()

    fun backendFor(p: PlaceConfig): RootBackend = if (p.type == PlaceType.Smb) {
        SmbFileSystem(p.host, p.share, p.user, p.password, p.folder)
    } else {
        AndroidFileSystem(java.io.File(storage, p.localPath))
    }

    /** The phone file behind a place path like "Download/x.apk", or null for NAS paths. */
    fun localFileFor(placePath: String): java.io.File? {
        val place = placePath.substringBefore('/')
        val rest = placePath.substringAfter('/', "")
        val cfg = loadPlaces().firstOrNull { it.name == place && it.type == PlaceType.Local } ?: return null
        return java.io.File(java.io.File(storage, cfg.localPath), rest)
    }

    private var cached: Pair<List<PlaceConfig>, PlacesFileSystem>? = null

    /**
     * The file system the AI and the plan executor use.
     * [names] limits it to one chat's folders; null means every saved place.
     */
    @Synchronized
    fun placesFs(names: Collection<String>? = null): PlacesFileSystem {
        val chosen = loadPlaces().filter { names == null || it.name in names }
        cached?.let { (cfg, fs) -> if (cfg == chosen) return fs }
        return PlacesFileSystem(chosen.associate { it.name to backendFor(it) }).also { cached = chosen to it }
    }

    var provider: Provider
        get() = runCatching { Provider.valueOf(prefs.getString("provider", null) ?: "") }
            // New installs start on File Agent AI; anyone who already saved a Claude key keeps Claude.
            .getOrDefault(if (prefs.contains("api_key_Claude") || prefs.contains("api_key")) Provider.Claude else Provider.Hosted)
        set(v) {
            prefs.edit().putString("provider", v.name).commit()
        }

    /** The saved key for [p], unlocked. Keys are stored locked by [Vault] and only ever sent to [p] itself. */
    fun keyFor(p: Provider): String = if (p ==
        Provider.Hosted
    ) {
        "hosted"
    } else if (p == Provider.Local) {
        (if (localModel.isReady) "on-phone" else "")
    } else {
        Vault.open(
            prefs.getString("api_key_${p.name}", null)
                ?: (if (p == Provider.Claude) prefs.getString("api_key", "") else "").orEmpty(),
        )
    }

    /** Saves [key] for [p], locked. False when the phone couldn't lock it: then nothing is saved. */
    fun setKey(p: Provider, key: String): Boolean {
        if (!p.ownKey) return false // no key to save
        val sealed = Vault.seal(key.trim()) ?: return false
        // commit(), not apply(): the key is on disk before this returns, even if the app is closed straight away.
        prefs.edit().putString("api_key_${p.name}", sealed).putString("own_key_provider", p.name).commit()
        return true
    }

    /** The own-key AI the user last saved a key for, so the sheet opens on it. */
    val ownKeyProvider: Provider
        get() = runCatching { Provider.valueOf(prefs.getString("own_key_provider", null) ?: "") }.getOrNull()?.takeIf { it.ownKey }
            ?: Provider.ownKeyProviders.firstOrNull { keyFor(it).isNotBlank() }
            ?: Provider.DeepSeek

    /** One-time: lock AI keys and NAS passwords that older builds saved as plain text. */
    private fun sealSecrets() {
        Provider.ownKeyProviders.forEach { p ->
            val plain = keyFor(p)
            val raw = prefs.getString("api_key_${p.name}", null)
            if (plain.isNotEmpty() && (raw == null || !Vault.isSealed(raw))) {
                // A plain-text key the phone can't lock is removed rather than left readable.
                if (!setKey(p, plain)) prefs.edit().remove("api_key_${p.name}").apply()
            }
        }
        if (prefs.contains("api_key")) prefs.edit().remove("api_key").apply()
        val places = prefs.getString("places", null)
        if (places != null && loadPlaces().any { it.password.isNotEmpty() } && !places.contains("\"password\":\"v1:")) {
            savePlaces(loadPlaces())
        }
    }

    /** Reading size: 1.0 normal, 1.15 large, 1.3 larger. */

    /** How the AI talks. */
    var replyStyle: ReplyStyle
        get() = ReplyStyle.from(prefs.getString("reply_style", null))
        set(v) = prefs.edit().putString("reply_style", v.key).apply()

    var theme: ThemeMode
        get() = ThemeMode.from(prefs.getString("theme", null))
        set(v) = prefs.edit().putString("theme", v.key).apply()

    /** The app's font. Nothing saved means Original, the phone's own font. */
    var font: AppFont
        get() = AppFont.from(prefs.getString("font", null))
        set(v) = prefs.edit().putString("font", v.key).apply()

    /** How cards and bars look. Nothing saved means Classic. */
    var style: AppStyle
        get() = AppStyle.from(prefs.getString("style", null))
        set(v) = prefs.edit().putString("style", v.key).apply()

    /** Glass style: less see-through, easier to read. */
    var glassEasyRead: Boolean
        get() = prefs.getBoolean("glass_easy_read", false)
        set(v) = prefs.edit().putBoolean("glass_easy_read", v).apply()

    /** False until the first-run guide is finished. People who used the app before it existed skip it. */
    var onboarded: Boolean
        get() = prefs.getBoolean("onboarded", prefs.contains("places") || prefs.contains("last_chat_places"))
        set(v) = prefs.edit().putBoolean("onboarded", v).apply()

    var textScale: Float
        get() = prefs.getFloat("text_scale", 1f)
        set(v) = prefs.edit().putFloat("text_scale", v).apply()

    var autoCheckUpdates: Boolean
        get() = prefs.getBoolean("auto_check_updates", true)
        set(v) = prefs.edit().putBoolean("auto_check_updates", v).apply()

    var dismissedUpdateBuild: Int
        get() = prefs.getInt("dismissed_update_build", 0)
        set(v) = prefs.edit().putInt("dismissed_update_build", v).apply()

    fun loadUndo(): List<UndoBatch> = runCatching { json.decodeFromString<List<UndoBatch>>(undoFile.readText()) }.getOrDefault(emptyList())

    fun saveUndo(batches: List<UndoBatch>) = undoFile.writeText(json.encodeToString(batches.takeLast(20)))

    companion object {
        @Volatile private var instance: AppGraph? = null
        fun get(context: Context) = instance ?: synchronized(this) {
            instance ?: AppGraph(context.applicationContext).also { instance = it }
        }
    }
}
