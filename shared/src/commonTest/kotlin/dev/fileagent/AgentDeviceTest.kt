package dev.fileagent

import dev.fileagent.agent.AgentDevice
import dev.fileagent.agent.FileAgent
import dev.fileagent.agent.PlannedAction
import dev.fileagent.llm.AssistantTurn
import dev.fileagent.llm.LlmClient
import dev.fileagent.llm.ToolSpec
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Keeps everything the AI is told about the app: its instructions and its tools. */
private class Told : LlmClient {
    var words = ""
    override suspend fun complete(system: String, messages: List<JsonObject>, tools: List<ToolSpec>): AssistantTurn {
        words = system + "\n" + tools.joinToString("\n") { "${it.name}: ${it.description} ${it.inputSchema}" }
        val text = buildJsonObject {
            put("type", "text")
            put("text", "Hello")
        }
        return AssistantTurn("Hello", emptyList(), JsonArray(listOf(text)), "end_turn")
    }
}

class AgentDeviceTest {
    private suspend fun told(device: AgentDevice, small: Boolean): String {
        val llm = Told()
        val agent = FileAgent(llm, FakeFs(listOf("Downloads/a.txt")), small = small, device = device)
        agent.run(agent.newSession("hi"))
        return llm.words
    }

    @Test
    fun onAComputerTheAiHearsNothingAboutPhones() = runTest {
        val phoneOnly = Regex("[^\n]*(\\bphone\\b|Android|DCIM|APK|\\.apk|\\bDownload\\b|can tap|Files tab)[^\n]*")
        for (device in listOf(AgentDevice.Mac, AgentDevice.Windows)) {
            for (small in listOf(false, true)) {
                val left = phoneOnly.findAll(told(device, small)).map { it.value.trim() }.toList()
                assertEquals(emptyList(), left, "$device, small=$small")
            }
        }
        assertTrue("running on a Mac" in told(AgentDevice.Mac, small = false))
        assertTrue("a Windows PC" in told(AgentDevice.Windows, small = true))
    }

    @Test
    fun thePhoneKeepsItsOwnWords() = runTest {
        val words = told(AgentDevice.Phone, small = false)
        assertTrue("running on an Android phone" in words && "\"Downloads\" means the \"Download\" place" in words)
    }

    @Test
    fun sortingByTypeUsesTheComputersFolders() = runTest {
        val files = FakeFs(listOf("Downloads/setup.dmg", "Downloads/app.exe"))
        val llm = ScriptedLlm(
            listOf(
                listOf("propose_sort_by_type" to mapOf("folder" to "Downloads")),
                listOf("finish" to mapOf("summary" to "Sorted")),
            ),
        )
        val moves = FileAgent(llm, files, device = AgentDevice.Mac).plan("sort by type").actions.filterIsInstance<PlannedAction.Move>()
        assertEquals(2, moves.size)
        assertTrue(moves.all { "/Installers/" in it.to }, "$moves")
    }
}
