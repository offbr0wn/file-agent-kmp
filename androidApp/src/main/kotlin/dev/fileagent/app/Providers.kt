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
