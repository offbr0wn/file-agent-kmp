package dev.fileagent.desktop

import dev.fileagent.agent.AgentDevice
import dev.fileagent.agent.FileAgent
import dev.fileagent.agent.UndoBatch
import dev.fileagent.app.Provider
import dev.fileagent.app.account.AccountRepository
import dev.fileagent.app.account.HostedAccount
import dev.fileagent.app.account.HostedAccountApi
import dev.fileagent.app.ai.AiRepository
import dev.fileagent.app.ai.ProviderLlm
import dev.fileagent.app.chat.AgentRunner
import dev.fileagent.app.chat.ChatStore
import dev.fileagent.app.chat.FreeSpaceScanner
import dev.fileagent.app.chat.SpaceJunkFinder
import dev.fileagent.app.data.HistoryUndo
import dev.fileagent.app.data.UndoHistory
import dev.fileagent.desktop.account.AccountViewModel
import dev.fileagent.desktop.ai.AiViewModel
import dev.fileagent.desktop.ai.DownloadedModel
import dev.fileagent.desktop.ai.LocalLlm
import dev.fileagent.desktop.ai.SavedAiSettings
import dev.fileagent.desktop.ai.SmallAiPaths
import dev.fileagent.desktop.chat.ChatMemory
import dev.fileagent.desktop.chat.ChatNotes
import dev.fileagent.desktop.chat.ChatViewModel
import dev.fileagent.desktop.chat.DiskChatFiles
import dev.fileagent.desktop.chat.PictureLook
import dev.fileagent.desktop.data.JsonFile
import dev.fileagent.desktop.data.KnownFolders
import dev.fileagent.desktop.data.Place
import dev.fileagent.desktop.data.PlacesRepository
import dev.fileagent.desktop.data.ValuesFile
import dev.fileagent.desktop.data.computerLock
import dev.fileagent.desktop.data.undoTyped
import dev.fileagent.desktop.files.DiskFilesData
import dev.fileagent.desktop.files.FilesViewModel
import dev.fileagent.desktop.places.DiskPlacesData
import dev.fileagent.desktop.places.PlacesViewModel
import dev.fileagent.desktop.sort.DiskSortData
import dev.fileagent.desktop.sort.SortViewModel
import dev.fileagent.desktop.update.GitHubReleases
import dev.fileagent.desktop.update.MacInstaller
import dev.fileagent.desktop.update.UpdateMemory
import dev.fileagent.desktop.update.UpdateStep
import dev.fileagent.desktop.update.UpdateViewModel
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import kotlinx.coroutines.Dispatchers
import kotlinx.serialization.builtins.ListSerializer
import java.io.File

/** Builds the app's parts once. The window lives as long as the app, so the ViewModels do too. */
class DesktopGraph(os: HostOs, dataFolder: File = os.dataFolder(), bigFiles: File = os.bigFilesFolder()) {
    private val undoFile = JsonFile(File(dataFolder, "undo.json"), ListSerializer(UndoBatch.serializer()), emptyList())
    private val history = UndoHistory(undoFile::load) { undoFile.save(it.takeLast(UNDO_KEPT)) }
    private val places = PlacesRepository(JsonFile(File(dataFolder, "places.json"), ListSerializer(Place.serializer()), emptyList()))

    private val http = HttpClient(OkHttp) {
        // Big folders make long AI requests: allow up to 3 min of silence per call.
        install(HttpTimeout) {
            connectTimeoutMillis = 30_000
            socketTimeoutMillis = 180_000
            requestTimeoutMillis = 300_000
        }
    }
    private val saved = ValuesFile(File(dataFolder, "settings.json"))
    private val lock = computerLock(os, dataFolder)
    private val hosted = HostedAccount(http, saved, lock)
    private val account = AccountRepository(HostedAccountApi(hosted))
    private val localModel = DownloadedModel(http, File(bigFiles, "ai"), saved, os.runsLocalAi(), Dispatchers.IO)
    private val aiSettings = SavedAiSettings(http, saved, lock) { localModel.state.value.ready }
    private val ai = AiRepository(aiSettings)
    private val memory = ChatMemory(saved)
    private val llm = ProviderLlm(http, aiSettings, hosted, LocalLlm(localModel.file, File(bigFiles, "ai-cache"), saved)) { model ->
        runner.note(ChatNotes.freeModel(model.name))
        ai.sync()
    }
    private val device = if (os == HostOs.Windows) AgentDevice.Windows else AgentDevice.Mac
    private val runner: AgentRunner = AgentRunner(
        newAgent = ::agent,
        store = ChatStore(File(dataFolder, "chats")),
        defaultPlaces = { memory.chatPlaces(places.places.value.map { it.name }) },
        onPlacesChosen = memory::choosePlaces,
        onNewMessage = llm::newMessage,
        errorText = ChatNotes::error,
    )

    val placesViewModel = PlacesViewModel(DiskPlacesData(places, KnownFolders(os)), os.asksPerFolder, Dispatchers.IO)
    val filesViewModel = FilesViewModel(DiskFilesData(places), Dispatchers.IO)
    val sortViewModel = SortViewModel(DiskSortData(places), history, Dispatchers.IO)
    val aiViewModel = AiViewModel(ai, localModel, Dispatchers.IO)
    val accountViewModel = AccountViewModel(account)
    val chatViewModel = ChatViewModel(
        runner,
        DiskChatFiles(places, File(dataFolder, "chat-images")),
        places.places,
        history,
        ai,
        account,
        Dispatchers.IO,
    )

    private val updateMemory = UpdateMemory(saved)
    private val installer = MacInstaller.forThisMac(http, File(bigFiles, "update"), os)
    val updateViewModel = UpdateViewModel(
        GitHubReleases(http, GitHubReleases.fileFor(System.getProperty("os.arch").orEmpty())),
        installer,
        updateMemory,
        Dispatchers.IO,
    )

    /** The very last thing: a new version that is ready takes this one's place, and opens if it was asked to. */
    fun swapVersion() {
        val update = updateViewModel.state.value
        if (update.step != UpdateStep.Ready) return
        updateMemory.swappingTo = update.found?.build
        installer.swap(reopen = update.restarting)
    }

    /** Before the app closes: an answer under way is stopped, and the open chat saved. */
    suspend fun close() = runner.close()

    /** An AI that sees only the folders called [names]. */
    private fun agent(names: List<String>): FileAgent {
        val fs = places.fileSystem(names)
        val pictures = PictureLook(places, names)
        val all = places.places.value
        // The AI on this computer is a small one: shorter lists and fewer steps suit it better.
        val small = aiSettings.provider == Provider.Local
        return FileAgent(
            if (small) SmallAiPaths(llm, names.singleOrNull()) else llm,
            fs,
            maxSteps = if (small) 24 else 40,
            maxListing = if (small) 60 else 200,
            memory = { memory.factsFor(names, all.map { it.name }) },
            onRemember = memory::remember,
            media = pictures,
            canSee = {
                val now = aiSettings.provider
                now == Provider.Hosted || aiSettings.models(now).firstOrNull { it.id == aiSettings.modelFor(now) }?.vision != false
            },
            modelName = { aiSettings.provider.let { if (it == Provider.Hosted) it.label else aiSettings.modelFor(it) } },
            undo = HistoryUndo(history) { undoTyped(places, history, it) },
            placeWhere = { name -> all.firstOrNull { it.name == name }?.let { "the folder ${it.path}" } },
            pictures = pictures,
            junk = SpaceJunkFinder({ FreeSpaceScanner(fs::list, fs::openIn, installerTypes = device.installers) }),
            device = device,
            small = small,
        )
    }

    private companion object {
        const val UNDO_KEPT = 50
    }
}
