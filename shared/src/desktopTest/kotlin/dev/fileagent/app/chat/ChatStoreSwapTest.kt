package dev.fileagent.app.chat

import java.nio.file.AccessDeniedException
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** Windows can refuse to swap a chat file in while something else, like a virus scanner, looks at it. */
class ChatStoreSwapTest {
    private fun chat(text: String) = SavedChat("one", "Chat", 1, listOf(ChatItem(ChatKind.Note, text)), null, null)

    @Test
    fun aSaveRefusedForAMomentIsTriedAgain() {
        val folder = Files.createTempDirectory("chats").toFile()
        var refusals = 2
        val store = ChatStore(folder) { from, to ->
            if (refusals-- > 0) throw AccessDeniedException(to.path)
            Files.move(from.toPath(), to.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        }
        store.save(chat("Moved 5 files"))

        assertEquals("Moved 5 files", store.load("one")?.items?.single()?.text)
        folder.deleteRecursively()
    }

    @Test
    fun aSaveRefusedForGoodStillFailsAndLeavesNoLeftover() {
        val folder = Files.createTempDirectory("chats").toFile()
        val chats = folder.resolve("chats")
        val store = ChatStore(chats) { _, to -> throw AccessDeniedException(to.path) }

        assertFailsWith<AccessDeniedException> { store.save(chat("Moved 5 files")) }
        assertEquals(listOf("chats"), folder.list()?.toList())
        folder.deleteRecursively()
    }
}
