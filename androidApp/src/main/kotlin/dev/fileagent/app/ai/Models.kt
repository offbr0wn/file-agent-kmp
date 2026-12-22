package dev.fileagent.app.ai

import dev.fileagent.app.Provider
import android.content.SharedPreferences
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * One model a provider offers.
 * [vision]: true if it can look at pictures, false if not, null if the provider did not say.
 */
data class ModelInfo(val id: String, val name: String, val vision: Boolean?) {
    fun toJson(): JSONObject = JSONObject().put("id", id).put("name", name).apply { if (vision != null) put("vision", vision) }

    companion object {
        fun fromJson(o: JSONObject) = ModelInfo(
            id = o.getString("id"),
            name = o.optString("name").ifBlank { prettyModelName(o.getString("id")) },
            vision = if (o.has("vision")) o.getBoolean("vision") else null,
        )
    }
}

/**
 * Short, readable name for a model id.
 * "claude-sonnet-5-5" -> "Claude Sonnet 5.5", "deepseek/deepseek-v4.1-flash-1017" -> "DeepSeek V4.1 Flash".
 */
fun prettyModelName(id: String): String {
    val parts = id.substringAfterLast('/').split('-', '_', ' ').filter { it.isNotBlank() }
    val out = mutableListOf<String>()
    for (p in parts) {
        val isNum = p.all { it.isDigit() }
        when {
            // Dates and build numbers (20250929, 1017) make names long: drop them.
            isNum && p.length >= 4 -> {}
            // "5" "5" -> "5.5"
            isNum && out.isNotEmpty() && out.last().last().isDigit() -> out[out.lastIndex] = out.last() + "." + p
            p.equals("deepseek", true) -> out += "DeepSeek"
            p.length <= 3 && p.any { it.isDigit() } -> out += p.uppercase() // v4.1 -> V4.1
            else -> out += p.replaceFirstChar { it.uppercase() }
        }
    }
    return out.joinToString(" ").ifBlank { id }
}

/**
 * The model to move to when the saved pick isn't offered any more. For Gemini that's a Flash model:
 * Google's free plan gives Pro models no quota at all, so a free key could never use them.
 */
fun startingModel(p: Provider, list: List<ModelInfo>): ModelInfo? {
    if (p == Provider.Gemini) {
        list.firstOrNull { "flash" in it.id && "lite" !in it.id }?.let { return it }
        list.firstOrNull { "flash" in it.id }?.let { return it }
    }
    return list.firstOrNull()
}

/** Room for Gemini's reply, thinking included. */
const val GEMINI_MAX_TOKENS = 32_768

/** Gemini 2.5 and newer think, and take reasoning_effort. Older ones (1.5, 2.0) refuse it. */
fun geminiThinks(model: String): Boolean {
    val id = model.substringAfterLast('/').lowercase()
    if (!id.startsWith("gemini")) return false
    val version = Regex("""gemini-(\d+(?:\.\d+)?)""").find(id)?.groupValues?.get(1)?.toDoubleOrNull()
    // Aliases like gemini-flash-latest point at a current, thinking model.
    return version == null || version >= 2.5
}

/**
 * True when Google says the key's free plan has no quota at all for this model ("free_tier ... limit: 0"),
 * as it does for Gemini Pro. Waiting won't help; only another model or billing will.
 */
fun noFreeQuota(err: Throwable): Boolean =
    err is dev.fileagent.llm.AiApiException && err.status == 429 && "free_tier" in err.reason &&
        Regex("""limit:\s*0\b""").containsMatchIn(err.reason)

/** Asks each provider which models it has, and remembers the answer. [baseUrlFor] gives Other's typed address. */
class ModelCatalog(
    private val http: HttpClient,
    private val prefs: SharedPreferences,
    private val baseUrlFor: (Provider) -> String = { it.baseUrl },
) {

    /** What we know right now: the last list fetched, or the built-in list. */
    fun list(p: Provider): List<ModelInfo> = runCatching {
        val a = JSONArray(prefs.getString("models_${p.name}", null) ?: return p.defaults)
        (0 until a.length()).map { ModelInfo.fromJson(a.getJSONObject(it)) }
    }.getOrNull()?.takeIf { it.isNotEmpty() } ?: p.defaults

    /** True once a live list has been fetched for [p]. */
    fun isLive(p: Provider): Boolean = prefs.contains("models_${p.name}")

    /** Info for [id]; a typed name we have never seen gets a pretty name and unknown vision. */
    fun info(p: Provider, id: String): ModelInfo =
        list(p).firstOrNull { it.id == id } ?: p.defaults.firstOrNull { it.id == id } ?: ModelInfo(id, prettyModelName(id), null)

    /** Where [p] lists its models. */
    private fun modelsUrl(p: Provider): String = if (p == Provider.Custom) {
        baseUrlFor(p).takeIf { it.isNotBlank() }?.let { "$it/models" }.orEmpty()
    } else {
        p.modelsUrl
    }

    /** Fetches the live list. Returns null (and keeps the old list) if it fails. */
    suspend fun refresh(p: Provider, key: String): List<ModelInfo>? = withContext(Dispatchers.IO) {
        val url = modelsUrl(p)
        if (key.isBlank() || !p.ownKey || url.isBlank()) return@withContext null
        runCatching {
            val res = http.get(url) {
                if (p == Provider.Claude) {
                    header("x-api-key", key)
                    header("anthropic-version", "2023-06-01")
                } else {
                    header("Authorization", "Bearer $key")
                }
            }
            if (!res.status.isSuccess()) return@runCatching null
            val text = res.bodyAsText()
            // Most servers answer {"data": [...]}; some (Together) send the bare list.
            val data = (if (text.trimStart().startsWith("[")) JSONArray(text) else JSONObject(text).optJSONArray("data"))
                ?: return@runCatching null
            val objects = (0 until data.length()).map { data.getJSONObject(it) }
                // Newest first, where the provider says when each model came out.
                .sortedByDescending { it.optLong("created", 0L) }
            val models = objects.mapNotNull { parse(p, it) }.distinctBy { it.id }
            models.takeIf { it.isNotEmpty() }?.also { list ->
                prefs.edit().putString("models_${p.name}", JSONArray(list.map { it.toJson() }).toString()).apply()
            }
        }.getOrNull()
    }

    private fun parse(p: Provider, o: JSONObject): ModelInfo? {
        val id = o.optString("id").ifBlank { return null }
        return when (p) {
            Provider.Local, Provider.Hosted -> null
            Provider.Claude -> {
                if (!id.startsWith("claude")) return null
                val life = o.optString("lifecycle")
                if (life.isNotBlank() && life != "active") return null
                val caps = o.optJSONObject("capabilities")
                val vision = caps?.optJSONObject("image_input")?.optBoolean("supported") ?: true
                ModelInfo(
                    id,
                    o.optString("display_name").ifBlank {
                        prettyModelName(id)
                    }.removePrefix("Claude ").let { "Claude $it" },
                    vision,
                )
            }
            Provider.DeepSeek -> {
                val mods = o.optJSONArray("input_modalities")
                val vision = mods?.let { a -> (0 until a.length()).any { a.optString(it) == "image" } }
                val name = o.optString("name").replace('-', ' ').ifBlank { prettyModelName(id) }
                ModelInfo(id, name, vision)
            }
            Provider.OpenAI -> {
                val chat = id.startsWith("gpt-") || Regex("^o\\d").containsMatchIn(id)
                if (!chat || "instruct" in id || NOT_CHAT.containsMatchIn(id) || DATED.containsMatchIn(id)) return null
                ModelInfo(id, prettyModelName(id).replace("Gpt", "GPT"), null)
            }
            Provider.Gemini -> {
                val bare = id.removePrefix("models/")
                if (!bare.startsWith("gemini") || NOT_CHAT.containsMatchIn(bare)) return null
                ModelInfo(bare, o.optString("display_name").ifBlank { prettyModelName(bare) }, true)
            }
            Provider.Mistral -> {
                val caps = o.optJSONObject("capabilities")
                if (caps != null && (!caps.optBoolean("completion_chat", true) || !caps.optBoolean("function_calling", true))) return null
                if (NOT_CHAT.containsMatchIn(id)) return null
                ModelInfo(id, prettyModelName(id), caps?.optBoolean("vision"))
            }
            Provider.Groq -> {
                if (!o.optBoolean("active", true) || NOT_CHAT.containsMatchIn(id)) return null
                ModelInfo(id, prettyModelName(id), null)
            }
            Provider.OpenRouter -> {
                // Only models that can call tools: File Agent works through them.
                val params = o.optJSONArray("supported_parameters")
                if (params != null && (0 until params.length()).none { params.optString(it) == "tools" }) return null
                val mods = o.optJSONObject("architecture")?.optJSONArray("input_modalities")
                val vision = mods?.let { a -> (0 until a.length()).any { a.optString(it) == "image" } }
                ModelInfo(id, o.optString("name").ifBlank { prettyModelName(id) }, vision)
            }
            Provider.XAI -> {
                if (!id.startsWith("grok") || NOT_CHAT.containsMatchIn(id)) return null
                ModelInfo(id, prettyModelName(id), null)
            }
            Provider.Custom -> if (NOT_CHAT.containsMatchIn(id)) null else ModelInfo(id, prettyModelName(id), null)
        }
    }

    private companion object {
        /**
         * Models that can't chat with tools: speech, pictures out, search, embeddings and safety filters.
         * Not "instruct": only OpenAI's old one can't chat. Elsewhere it marks the chat models (Llama 3.3 70B Instruct).
         */
        val NOT_CHAT = Regex(
            "embed|audio|realtime|tts|transcribe|whisper|image|imagen|imagine|video|veo|search|moderation|" +
                "codex|deep-research|guard|orpheus|playai|aqa|live|robotics|computer-use|ocr",
            RegexOption.IGNORE_CASE,
        )

        /** Dated copies like gpt-5-2025-08-07 repeat the plain name. */
        val DATED = Regex("-\\d{4}-\\d{2}-\\d{2}$")
    }
}
