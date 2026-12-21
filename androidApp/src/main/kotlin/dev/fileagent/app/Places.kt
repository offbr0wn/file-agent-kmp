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
