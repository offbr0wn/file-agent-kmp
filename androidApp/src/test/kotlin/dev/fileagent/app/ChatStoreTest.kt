package dev.fileagent.app

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Chats saved by older builds (kind and status as plain strings) must still load, and save the same way. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ChatStoreTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val oldChat = """
        {"id":"c1","title":"Tidy","updated":5,"session":"","plan":"","places":[],"items":[
          {"kind":"user","text":"tidy downloads","status":""},
          {"kind":"activity","text":"list Download","status":"done"},
          {"kind":"plan","text":"Move 2 files","status":"applied"},
          {"kind":"note","text":"Moved 2","status":"undo:42"},
          {"kind":"something-new","text":"from a newer build","status":""},
          {"kind":"files","text":"Photos","status":"","images":["a.jpg"],"picked":["a.jpg"]}
        ]}
    """.trimIndent()

    @Test
    fun anOldChatLoadsWithTypes() {
        val dir = tmp.newFolder()
        File(dir, "c1.json").writeText(oldChat)
        val items = ChatStore(dir).load("c1")!!.items
        assertEquals(
            listOf(
                ChatItem(ChatKind.User, "tidy downloads"),
                ChatItem(ChatKind.Activity, "list Download", ChatStatus.Done),
                ChatItem(ChatKind.Plan, "Move 2 files", ChatStatus.Applied),
                ChatItem(ChatKind.Note, "Moved 2", undoAt = 42),
                ChatItem(ChatKind.Files, "Photos", images = listOf("a.jpg"), picked = listOf("a.jpg")),
            ),
            items,
        )
    }

    @Test
    fun savingWritesTheSameKeysAsBefore() {
        val dir = tmp.newFolder()
        File(dir, "c1.json").writeText(oldChat)
        val store = ChatStore(dir)
        store.save(store.load("c1")!!)
        val saved = org.json.JSONObject(File(dir, "c1.json").readText()).getJSONArray("items")
        val pairs = (0 until saved.length()).map { saved.getJSONObject(it).let { o -> o.getString("kind") to o.getString("status") } }
        assertEquals(
            listOf("user" to "", "activity" to "done", "plan" to "applied", "note" to "undo:42", "files" to ""),
            pairs,
        )
    }

    @Test
    fun chatListSeesRenamesAndNewChats() {
        val dir = tmp.newFolder()
        File(dir, "c1.json").writeText(oldChat)
        val store = ChatStore(dir)
        assertEquals(listOf("Tidy"), store.list().map { it.title })
        store.save(store.load("c1")!!.copy(title = "Sort"))
        store.save(store.load("c1")!!.copy(id = "c2", title = "New", updated = 9))
        assertEquals(listOf("New", "Sort"), store.list().map { it.title })
        store.delete("c2")
        assertEquals(listOf("Sort"), store.list().map { it.title })
    }

    @Test
    fun keysDontChange() {
        assertEquals(listOf("user", "assistant", "activity", "plan", "error", "note", "files"), ChatKind.entries.map { it.key })
        assertEquals(
            listOf("", "running", "done", "failed", "pending", "applied", "discarded"),
            ChatStatus.entries.map { it.key },
        )
    }
}
