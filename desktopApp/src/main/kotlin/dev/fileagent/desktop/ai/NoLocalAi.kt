package dev.fileagent.desktop.ai

import dev.fileagent.llm.AssistantTurn
import dev.fileagent.llm.LlmClient
import dev.fileagent.llm.ToolSpec
import kotlinx.serialization.json.JsonObject

/** Stands in for the AI that runs on the computer itself, until the app has one. Nothing can pick it. */
object NoLocalAi : LlmClient {
    override suspend fun complete(system: String, messages: List<JsonObject>, tools: List<ToolSpec>): AssistantTurn =
        error("There is no AI on this computer")
}
