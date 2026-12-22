package dev.fileagent.app.ai

import dev.fileagent.app.AiFormat
import dev.fileagent.app.Provider
import dev.fileagent.app.account.HostedAccount
import dev.fileagent.llm.AiApiException
import dev.fileagent.llm.AnthropicClient
import dev.fileagent.llm.AssistantTurn
import dev.fileagent.llm.LlmClient
import dev.fileagent.llm.OpenAiClient
import dev.fileagent.llm.ToolSpec
import io.ktor.client.HttpClient
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.util.UUID

/** Always calls the AI the person picked, with the model they picked. Read per call, so a change applies at once. */
class ProviderLlm(
    private val http: HttpClient,
    private val settings: AiSettings,
    private val hosted: HostedAccount,
    /** The AI that runs on this device. */
    private val local: LlmClient,
    /** A free Gemini key had no quota for the picked model, so this one answers instead. */
    private val onFreeModel: (ModelInfo) -> Unit = {},
) : LlmClient {
    /** Changes with every message the person sends; the server counts one message per id. */
    @Volatile private var requestId = UUID.randomUUID().toString()

    /** The open chat, so the server can group its AI steps into one conversation in Sentry. */
    @Volatile private var conversationId = ""

    /** Call once per message sent, before the AI runs. */
    fun newMessage(chatId: String) {
        requestId = UUID.randomUUID().toString()
        conversationId = chatId
    }

    override suspend fun complete(system: String, messages: List<JsonObject>, tools: List<ToolSpec>): AssistantTurn {
        val p = settings.provider
        return when {
            p == Provider.Local -> local.complete(system, messages, tools)
            p == Provider.Hosted -> hosted(p).complete(system, messages, tools)
            p.format == AiFormat.OpenAi -> openAiOrFree(p, system, messages, tools)
            else -> AnthropicClient(
                http,
                apiKey = { settings.keyFor(p) },
                model = settings.modelFor(p),
                baseUrl = p.baseUrl,
                disableThinking = p == Provider.DeepSeek,
            ).complete(system, messages, tools)
        }
    }

    private suspend fun hosted(p: Provider): LlmClient {
        val token = hosted.ensure()
        val id = requestId
        val chat = conversationId
        return AnthropicClient(
            http,
            apiKey = { token },
            model = p.model,
            baseUrl = p.baseUrl,
            extraHeaders = { mapOf("x-request-id" to id, "x-conversation-id" to chat) },
        )
    }

    private suspend fun openAiOrFree(p: Provider, system: String, messages: List<JsonObject>, tools: List<ToolSpec>): AssistantTurn {
        val model = settings.modelFor(p)
        return try {
            openAi(p, model).complete(system, messages, tools)
        } catch (err: AiApiException) {
            // A free Gemini key gets no quota at all for Pro models: move to Flash and answer with that.
            val list = settings.models(p)
            val flash = if (p == Provider.Gemini && noFreeQuota(err)) {
                (startingModel(p, list)?.id ?: p.model).takeIf { it != model }
            } else {
                null
            }
            if (flash == null) throw err
            settings.setModel(p, flash)
            onFreeModel(modelInfo(list, p, flash))
            openAi(p, flash).complete(system, messages, tools)
        }
    }

    private fun openAi(p: Provider, model: String) = OpenAiClient(
        http,
        apiKey = { settings.keyFor(p) },
        model = model,
        baseUrl = if (p == Provider.Custom) settings.customBaseUrl else p.baseUrl,
        // OpenAI's newer models refuse max_tokens.
        maxTokensField = if (p == Provider.OpenAI) "max_completion_tokens" else "max_tokens",
        extraHeaders = { if (p == Provider.OpenRouter) mapOf("X-Title" to "File Agent") else emptyMap() },
        // Gemini counts its thinking in max_tokens: at high effort it can spend them all and send back
        // no words, which looked like the message was ignored. Low effort leaves room and answers faster.
        maxTokens = if (p == Provider.Gemini) GEMINI_MAX_TOKENS else 8192,
        extraBody = if (p == Provider.Gemini && geminiThinks(model)) mapOf("reasoning_effort" to JsonPrimitive("low")) else emptyMap(),
    )
}
