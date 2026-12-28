package dev.fileagent.app.chat

import dev.fileagent.agent.Plan
import kotlinx.serialization.json.Json
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** What a chat line is. [key] is what the chat JSON saves, so old chats still load. */
enum class ChatKind(val key: String) {
    User("user"),
    Assistant("assistant"),

    /** The AI's tool steps, one per line. */
    Activity("activity"),
    Plan("plan"),
    Error("error"),
    Note("note"),

    /** Files the AI showed, which can be ticked. */
    Files("files"),
    ;

    companion object {
        fun from(key: String?) = entries.firstOrNull { it.key == key }
    }
}

/**
 * Where a chat line is. Activity: [Running] / [Done] / [Failed]. Plan: [Pending] / [Applied] / [Discarded].
 * [key] is what the chat JSON saves, and [Applied] / [Discarded] are also what the AI is told.
 */
enum class ChatStatus(val key: String) {
    None(""),
    Running("running"),
    Done("done"),
    Failed("failed"),
    Pending("pending"),
    Applied("applied"),
    Discarded("discarded"),
    ;

    companion object {
        fun from(key: String?) = entries.firstOrNull { it.key == key } ?: None
    }
}

/** One line in a chat. */
data class ChatItem(
    val kind: ChatKind,
    val text: String,
    val status: ChatStatus = ChatStatus.None,
    /** Pictures the user attached (files in the app's storage), or for "files" the paths shown. */
    val images: List<String> = emptyList(),
    /** For "files": the paths the user ticked. */
    val picked: List<String> = emptyList(),
    /** On a result note: the change it can undo (its time), while that is still the newest change. */
    val undoAt: Long? = null,
    /** On a plan card: a later message changed this plan, so it shows an Updated tag. Not saved. */
    val updated: Boolean = false,
)

data class ChatMeta(val id: String, val title: String, val updated: Long)

data class SavedChat(
    val id: String,
    val title: String,
    val updated: Long,
    val items: List<ChatItem>,
    /** The AI conversation, so a chat can continue after a restart. */
    val sessionJson: String?,
    /** A plan waiting for Apply / Discard. */
    val pendingPlan: Plan?,
    /** Folders this chat may use (place names). */
    val places: List<String> = emptyList(),
    /** How many of [items] the AI has seen; null for chats saved before this was kept. */
    val aiSeen: Int? = null,
)

/** Saves every chat as a small JSON file in the app's private storage. */
class ChatStore(private val dir: File, private val swap: (from: File, to: File) -> Unit = ::swapIn) {
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * Held while a chat file is read, swapped or deleted. Windows refuses to replace or delete a file
     * that is being read, so a save during a read of the chat list would be lost.
     */
    private val fileInUse = Any()

    init {
        dir.mkdirs()
    }

    fun newId(): String = System.currentTimeMillis().toString(36)

    /** File name -> (last change, size, meta), so the chat list doesn't read every saved chat again each time. */
    private val metaCache = java.util.concurrent.ConcurrentHashMap<String, Triple<Long, Long, ChatMeta>>()

    fun list(): List<ChatMeta> {
        val files = dir.listFiles { f -> f.extension == "json" }.orEmpty()
        metaCache.keys.retainAll(files.map { it.name }.toSet())
        return files.mapNotNull { f ->
            val changed = f.lastModified()
            val size = f.length()
            metaCache[f.name]?.takeIf { it.first == changed && it.second == size }?.let { return@mapNotNull it.third }
            runCatching {
                val o = JSONObject(read(f))
                ChatMeta(o.getString("id"), o.optString("title", "Chat"), o.optLong("updated"))
            }.getOrNull()?.also { metaCache[f.name] = Triple(changed, size, it) }
        }.sortedByDescending { it.updated }
    }

    fun load(id: String): SavedChat? = runCatching {
        val o = JSONObject(read(File(dir, "$id.json")))
        val arr = o.getJSONArray("items")
        SavedChat(
            id = o.getString("id"),
            title = o.optString("title", "Chat"),
            updated = o.optLong("updated"),
            // A kind this build doesn't know was never shown, so it is skipped.
            items = (0 until arr.length()).mapNotNull {
                val i = arr.getJSONObject(it)
                val status = i.optString("status")
                ChatItem(
                    ChatKind.from(i.getString("kind")) ?: return@mapNotNull null,
                    i.optString("text"),
                    ChatStatus.from(status),
                    i.optJSONArray("images")?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty(),
                    i.optJSONArray("picked")?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty(),
                    undoAt = undoAtFrom(status),
                )
            },
            sessionJson = o.optString("session").ifBlank { null },
            pendingPlan = o.optString("plan").ifBlank { null }
                ?.let { json.decodeFromString(Plan.serializer(), it) },
            places = o.optJSONArray("places")?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty(),
            aiSeen = o.optInt("aiSeen", -1).takeIf { it >= 0 },
        )
    }.getOrNull()

    private fun read(file: File): String = synchronized(fileInUse) { file.readText() }

    fun save(chat: SavedChat) {
        val items = JSONArray()
        chat.items.forEach {
            val o = JSONObject().put("kind", it.kind.key).put("text", it.text).put("status", it.undoAt?.let(::undoTag) ?: it.status.key)
            if (it.images.isNotEmpty()) o.put("images", JSONArray(it.images))
            if (it.picked.isNotEmpty()) o.put("picked", JSONArray(it.picked))
            items.put(o)
        }
        val o = JSONObject()
            .put("id", chat.id)
            .put("title", chat.title)
            .put("updated", chat.updated)
            .put("items", items)
            .put("session", chat.sessionJson ?: "")
            .put("plan", chat.pendingPlan?.let { json.encodeToString(Plan.serializer(), it) } ?: "")
            .put("places", JSONArray(chat.places))
        chat.aiSeen?.let { o.put("aiSeen", it) }
        writeWhole(File(dir, "${chat.id}.json"), o.toString())
        metaCache.remove("${chat.id}.json")
    }

    /**
     * Writes [text] to a file next to the chats folder first, then swaps it in with one rename.
     * Saves come from several threads at once (ticking pictures, a plan's result note) and the
     * app can be closed mid-save: writing straight into the chat file could leave half a file,
     * which loads as nothing and the chat disappears. The cloud backup could also send that half.
     * One save at a time, and a reader only ever sees the old chat or the new one.
     */
    @Synchronized
    private fun writeWhole(target: File, text: String) {
        val tmp = File(dir.parentFile ?: dir, ".${dir.name}-${target.name}.tmp")
        try {
            tmp.writeText(text)
            var tries = 0
            while (true) {
                try {
                    synchronized(fileInUse) { swap(tmp, target) }
                    break
                } catch (e: java.nio.file.FileSystemException) {
                    // On Windows a virus scanner or the search index can hold a file for a moment after
                    // it is written. Giving up at once lost the save, and the chat went back in time.
                    if (++tries == SWAP_TRIES) throw e
                    Thread.sleep(SWAP_WAIT_MS * tries)
                }
            }
        } finally {
            tmp.delete()
        }
    }

    fun delete(id: String) {
        // Pictures sent in this chat go too.
        load(id)?.items?.filter { it.kind == ChatKind.User }?.flatMap { it.images }?.forEach { runCatching { File(it).delete() } }
        synchronized(fileInUse) { File(dir, "$id.json").delete() }
        metaCache.remove("$id.json")
    }

    private companion object {
        /** About a second in all. */
        const val SWAP_TRIES = 8
        const val SWAP_WAIT_MS = 40L
    }
}

private fun swapIn(from: File, to: File) {
    java.nio.file.Files.move(
        from.toPath(),
        to.toPath(),
        java.nio.file.StandardCopyOption.REPLACE_EXISTING,
        java.nio.file.StandardCopyOption.ATOMIC_MOVE,
    )
}

/** Older builds (and this one) save a result note's undo link in "status" as "undo:<time>". */
internal fun undoTag(appliedAtMillis: Long) = "undo:$appliedAtMillis"

internal fun undoAtFrom(status: String): Long? = status.takeIf { it.startsWith("undo:") }?.removePrefix("undo:")?.toLongOrNull()
