package dev.fileagent.app.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatContextTest {
    private val tidy = ChatItem(
        ChatKind.Assistant,
        "Download is already tidy. Every file is inside a folder.\n::stat 0 loose files | 12 files in your folder\n" +
            "::choices Tidy inside the folders | Show folder sizes",
    )

    @Test
    fun theAiHearsWhatTheAppDidWithoutIt() {
        val items = listOf(
            ChatItem(ChatKind.User, "hello"),
            ChatItem(ChatKind.Assistant, "Hi!"),
            ChatItem(ChatKind.User, "Quick sort Download"),
            tidy,
            ChatItem(ChatKind.Activity, "list_dir Download", ChatStatus.Done),
            ChatItem(ChatKind.Note, "Moved 3 files"),
        )
        val note = ChatContext.unseen(items, from = 2)
        assertTrue(note, "The user tapped: \"Quick sort Download\"" in note)
        assertTrue(note, "Download is already tidy" in note)
        assertTrue(note, "(choices: Tidy inside the folders | Show folder sizes)" in note)
        assertTrue(note, "Moved 3 files" in note)
        assertFalse("the AI's own turn is not repeated", "hello" in note)
        assertFalse("drawing lines and step logs stay out", "::stat" in note || "list_dir" in note)
    }

    @Test
    fun nothingNewMeansNoNote() {
        val items = listOf(ChatItem(ChatKind.User, "hello"), ChatItem(ChatKind.Assistant, "Hi!"))
        assertEquals("", ChatContext.unseen(items, from = 2))
        assertEquals("", ChatContext.unseen(items, from = 99))
        assertEquals("", ChatContext.unseen(emptyList(), from = 0))
    }

    @Test
    fun aYesPointsAtTheLastOffer() {
        val where = ChatContext.whereWeAre(listOf(ChatItem(ChatKind.User, "Quick sort Download"), tidy), listOf("Download"), 0)
        assertTrue(where, "only folder is Download" in where)
        assertTrue(where, "offered: Tidy inside the folders | Show folder sizes." in where)
        assertTrue(where, "do it now" in where)
        assertTrue(where, "No plan is waiting." in where)
    }

    @Test
    fun aQuestionInTheLastReplyIsQuoted() {
        val items = listOf(ChatItem(ChatKind.Assistant, "I can see **Download**. Want me to sort and tidy the files there?"))
        val where = ChatContext.whereWeAre(items, listOf("Download", "DCIM"), 4)
        assertTrue(where, "asked \"Want me to sort and tidy the files there?\"" in where)
        assertTrue(where, "This chat's folders: Download, DCIM." in where)
        assertTrue(where, "A plan with 4 changes is waiting for Apply." in where)
    }

    @Test
    fun noOfferWhenTheUserSpokeLastOrNothingWasOffered() {
        val spoke = ChatContext.whereWeAre(listOf(tidy, ChatItem(ChatKind.User, "thanks")), listOf("Download"), 0)
        assertFalse(spoke, "do it now" in spoke)
        val plain = ChatContext.whereWeAre(listOf(ChatItem(ChatKind.Assistant, "Moved 3 files.")), listOf("Download"), 0)
        assertFalse(plain, "do it now" in plain)
    }

    @Test
    fun aNewChatHearsAboutRecentOnes() {
        val chat = SavedChat(
            "a", "Quick sort Download", 1,
            listOf(ChatItem(ChatKind.User, "junk"), ChatItem(ChatKind.Assistant, "::tags Nothing deleted yet\nI found 1 empty folder in Download.")),
            null, null, listOf("Download"),
        )
        val empty = SavedChat("b", "New chat", 2, emptyList(), null, null)
        val note = ChatContext.recentChats(listOf(chat, empty))
        assertTrue(note, "\"Quick sort Download\" (Download): last asked \"junk\" → I found 1 empty folder in Download." in note)
        assertFalse("a chat with no message is skipped", "New chat" in note)
        assertEquals("", ChatContext.recentChats(listOf(empty)))
    }

    @Test
    fun factsAboutOtherFoldersStayOutOfThisChat() {
        val facts = listOf(
            "Always sort photos by month",
            "In Download, junk means installers and empty folders",
            "Never touch the Work folder on NAS",
            "Copy Download to NAS every week",
            "always sort photos by month",
            "I download lots of PDFs",
        )
        val kept = ChatContext.factsFor(facts, chatPlaces = listOf("DCIM"), allPlaces = listOf("DCIM", "Download", "NAS"))
        assertEquals(listOf("Always sort photos by month", "I download lots of PDFs"), kept)
        val download = ChatContext.factsFor(facts, chatPlaces = listOf("Download"), allPlaces = listOf("DCIM", "Download", "NAS"))
        assertEquals(
            listOf(
                "Always sort photos by month",
                "In Download, junk means installers and empty folders",
                "Copy Download to NAS every week",
                "I download lots of PDFs",
            ),
            download,
        )
    }
}
