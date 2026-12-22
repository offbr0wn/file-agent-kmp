package dev.fileagent.desktop.chat

import dev.fileagent.agent.ExecutionResult
import dev.fileagent.agent.FileAgent
import dev.fileagent.agent.MediaInspector
import dev.fileagent.agent.PictureClue
import dev.fileagent.agent.PictureFinder
import dev.fileagent.agent.PicturePrint
import dev.fileagent.agent.Plan
import dev.fileagent.agent.PlanExecutor
import dev.fileagent.agent.UndoBatch
import dev.fileagent.app.MediaKind
import dev.fileagent.app.chat.PictureClues
import dev.fileagent.app.fileKind
import dev.fileagent.desktop.data.PlacesRepository
import dev.fileagent.desktop.data.Undone
import dev.fileagent.desktop.data.undoFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Base64

/** The disk, for the chat. */
interface ChatFiles {
    /** [plan] with each file's size and date, for its card. */
    fun describe(plan: Plan): ChatPlan

    /** Carries [plan] out. [onStep] gets (step, steps) and [onBytes] (bytes done, bytes in all) of a copy or zip. */
    fun apply(plan: Plan, nowMillis: Long, onStep: (Int, Int) -> Unit, onBytes: (Long, Long) -> Unit): ExecutionResult

    fun undo(batch: UndoBatch): Undone

    /** Keeps a small copy of a picture for the chat. Null when it isn't a picture the app can read. */
    fun savePicture(file: String): String?
}

class DiskChatFiles(private val places: PlacesRepository, private val pictures: File) : ChatFiles {
    override fun describe(plan: Plan): ChatPlan {
        val fs = places.fileSystem()
        return ChatPlan.of(plan) { runCatching { fs.info(it) }.getOrNull() }
    }

    override fun apply(plan: Plan, nowMillis: Long, onStep: (Int, Int) -> Unit, onBytes: (Long, Long) -> Unit): ExecutionResult =
        PlanExecutor(places.fileSystem()).apply(plan, nowMillis, onStep, onBytes)

    override fun undo(batch: UndoBatch): Undone = undoFiles(places, batch)

    override fun savePicture(file: String): String? = runCatching {
        val from = File(file)
        if (from.length() > MAX_PICTURE_BYTES) return@runCatching null
        val picture = Picture.read(from.readBytes()) ?: return@runCatching null
        pictures.mkdirs()
        val small = File(pictures, "${System.currentTimeMillis()}-${(1000..9999).random()}.jpg")
        small.writeBytes(picture.jpeg(PICTURE_PIXELS))
        PictureClues.save(small, PictureClue(from.name, from.length(), picture.width, picture.height, picture.look()))
        small.path
    }.getOrNull()
}

/** Lets the AI look inside the pictures in the folders of its chat. */
class PictureLook(private val places: PlacesRepository, private val names: List<String>) :
    MediaInspector,
    PictureFinder {
    override suspend fun details(path: String): String? = withContext(Dispatchers.IO) {
        read(path)?.let { "size in pixels: ${it.width} x ${it.height}" }
    }

    override suspend fun look(path: String): List<FileAgent.ImageInput> = withContext(Dispatchers.IO) {
        listOfNotNull(
            read(path)?.let { FileAgent.ImageInput("image/jpeg", Base64.getEncoder().encodeToString(it.jpeg(LOOK_PIXELS))) },
        )
    }

    override suspend fun print(path: String): PicturePrint? = withContext(Dispatchers.IO) {
        read(path)?.let { PicturePrint(it.width, it.height, it.look()) }
    }

    private fun read(path: String): Picture? = runCatching {
        val fs = places.fileSystem(names)
        if (fileKind(path) != MediaKind.Image || (fs.info(path)?.sizeBytes ?: 0) > MAX_PICTURE_BYTES) return null
        fs.openIn(path).use { Picture.read(it.readBytes()) }
    }.getOrNull()
}

private const val MAX_PICTURE_BYTES = 60L * 1024 * 1024
private const val PICTURE_PIXELS = 1568
private const val LOOK_PIXELS = 1024
