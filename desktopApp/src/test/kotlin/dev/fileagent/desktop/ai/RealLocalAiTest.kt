package dev.fileagent.desktop.ai

import dev.fileagent.agent.FileAgent
import dev.fileagent.agent.PlannedAction
import dev.fileagent.app.data.SavedValues
import dev.fileagent.desktop.HostOs
import dev.fileagent.desktop.data.JsonFile
import dev.fileagent.desktop.data.Place
import dev.fileagent.desktop.data.PlaceKind
import dev.fileagent.desktop.data.PlacesRepository
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.builtins.ListSerializer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Downloads the real AI and asks it to move a file. It is 2.5 GB, so it only runs where TRY_LOCAL_AI
 * names a folder to keep it in: see .github/workflows/local-ai.yml.
 */
class RealLocalAiTest {
    @get:Rule val tmp = TemporaryFolder()

    private class Values : SavedValues {
        val all = ConcurrentHashMap<String, String>()
        override fun get(name: String): String? = all[name]
        override fun put(vararg values: Pair<String, String?>) =
            values.forEach { (name, value) -> if (value == null) all.remove(name) else all[name] = value }
    }

    @Test
    fun plansAMoveWithTheRealAi() {
        val folder = System.getenv("TRY_LOCAL_AI").orEmpty()
        assumeTrue(folder.isNotEmpty())
        val saved = Values()
        val http = HttpClient(OkHttp) { install(HttpTimeout) }
        val model = DownloadedModel(http, File(folder), saved, HostOs.current.runsLocalAi(), Dispatchers.IO)
        assertTrue("this computer should be able to run it", model.fits)
        val began = System.currentTimeMillis()
        model.start()
        val end = runBlocking { withTimeout(20 * 60_000L) { model.state.first { it.ready || it.problem != null } } }
        assertTrue("$end", end.ready)
        println("Downloaded ${end.total} bytes in ${seconds(began)} s")

        val downloads = tmp.newFolder("Downloads")
        listOf("contract.pdf", "a.jpg", "b.jpg").forEach { File(downloads, it).writeText(it) }
        val places = PlacesRepository(JsonFile(File(tmp.root, "places.json"), ListSerializer(Place.serializer()), emptyList()))
        places.save(listOf(Place("Downloads", downloads.path, PlaceKind.Downloads)))
        val llm = LocalLlm(model.file, tmp.newFolder("cache"), saved)
        val agent = FileAgent(OneFolderLlm(llm, "Downloads"), places.fileSystem(), maxSteps = 24, maxListing = 60, small = true)
        val asked = System.currentTimeMillis()
        val plan =
            runBlocking { agent.run(agent.newSession("Move contract.pdf from Downloads into a new folder called Invoices"), ::println) }
        println("Answered in ${seconds(asked)} s, on the graphics chip: ${saved.get("local_graphics_bad") == null}")
        println("It said: ${plan.summary}\nIt planned: ${plan.actions}")
        val move = plan.actions.filterIsInstance<PlannedAction.Move>().single()
        assertEquals("Downloads/contract.pdf", move.from)
        assertTrue(move.to, move.to.startsWith("Downloads/Invoices"))
        runBlocking { llm.unload() }
    }

    private fun seconds(since: Long) = (System.currentTimeMillis() - since) / 1000
}
