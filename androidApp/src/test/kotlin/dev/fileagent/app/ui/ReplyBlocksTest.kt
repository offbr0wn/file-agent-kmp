package dev.fileagent.app.ui

import dev.fileagent.app.chat.ReplyBlock
import dev.fileagent.app.chat.ReplyBlocks
import dev.fileagent.app.chat.ReplyPart
import dev.fileagent.app.chat.FolderRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReplyBlocksTest {
    @Test
    fun plainTextIsOnePart() {
        assertEquals(listOf(ReplyPart.Text("Hi there.\n- one\n- two")), ReplyBlocks.parse("Hi there.\n- one\n- two"))
    }

    @Test
    fun blocksInARowShareOneCard() {
        val parts = ReplyBlocks.parse(
            "Ready.\n::stat 42 files | Sorted by type\n\n::bar PDFs 18 | Images 12 | Other 0\n::tags Nothing deleted | Undo any time\nAfter.",
        )
        assertEquals(3, parts.size)
        assertEquals(ReplyPart.Text("Ready."), parts[0])
        val card = parts[1] as ReplyPart.Card
        assertEquals(ReplyBlock.Stat("42 files", "Sorted by type"), card.blocks[0])
        // Zero counts are left out of the bar.
        assertEquals(ReplyBlock.Bar(listOf("PDFs" to 18, "Images" to 12)), card.blocks[1])
        assertEquals(ReplyBlock.Tags(listOf("Nothing deleted", "Undo any time")), card.blocks[2])
        assertEquals(ReplyPart.Text("After."), parts[2])
    }

    @Test
    fun filesAndChoicesStandAlone() {
        val parts = ReplyBlocks.parse("::file Download/a.pdf | 2 Dec · 240 KB\n::choices Yes | No | Maybe | Later | Never")
        assertEquals(ReplyPart.File(ReplyBlock.File("Download/a.pdf", "2 Dec · 240 KB")), parts[0])
        assertEquals(ReplyPart.Choices(listOf("Yes", "No", "Maybe", "Later")), parts[1])
    }

    @Test
    fun sizesAndDone() {
        val sizes = ReplyBlocks.block("::sizes Wedding.mp4 2.1 GB | Old game.apk 300MB") as ReplyBlock.Sizes
        assertEquals("2.1 GB", sizes.items[0].size)
        assertEquals("300 MB", sizes.items[1].size)
        assertTrue(sizes.items[0].bytes > sizes.items[1].bytes)
        assertEquals(
            ReplyBlock.Done(38, 42, "38 moved", "4 skipped"),
            ReplyBlocks.block("::done 38 of 42 moved | 4 skipped"),
        )
    }

    @Test
    fun brokenBlocksBecomeText() {
        assertNull(ReplyBlocks.block("::sizes no numbers here"))
        assertNull(ReplyBlocks.block("::nope a | b"))
        assertEquals(listOf(ReplyPart.Text("a, b")), ReplyBlocks.parse("::nope a | b"))
    }

    @Test
    fun plainWordsForCopying() {
        assertEquals(
            "Found **2**.\n4.2 GB, in 4 big files\nYes, No".replace("**", ""),
            ReplyBlocks.plain("Found **2**.\n::stat 4.2 GB | in 4 big files\n::choices Yes | No"),
        )
    }

    @Test
    fun foldersCard() {
        val b = ReplyBlocks.block(
            "::folders 6.3 GB · in Download · 858 files | Download/Seal 3.6 GB · 412 files | " +
                "+Loose files 260 MB · 57 files | !Couldn't open 2 folders",
        ) as ReplyBlock.Folders
        assertEquals("6.3 GB", b.total)
        assertEquals("in Download · 858 files", b.small)
        assertEquals(FolderRow("Seal", "Download/Seal", "3.6 GB", 3.6e9, "412 files"), b.rows[0])
        assertNull(b.rows[1].path)
        assertEquals("Loose files", b.rows[1].name)
        assertEquals("Couldn't open 2 folders", b.problem)
        assertEquals("6.3 GB in Download · 858 files, Seal 3.6 GB, Loose files 260 MB", ReplyBlocks.plain("::folders 6.3 GB · in Download · 858 files | Download/Seal 3.6 GB · 412 files | +Loose files 260 MB · 57 files"))
    }
}
