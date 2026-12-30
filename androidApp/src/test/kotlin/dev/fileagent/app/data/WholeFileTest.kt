package dev.fileagent.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class WholeFileTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun `replaces what was saved and leaves nothing beside it`() {
        val file = File(tmp.root, "undo.json").apply { writeText("a much longer old text") }
        file.writeWhole("new")
        assertEquals("new", file.readText())
        assertEquals(listOf("undo.json"), tmp.root.list()!!.toList())
    }

    @Test fun `a save that fails keeps what was saved before`() {
        val file = File(tmp.root, "undo.json").apply { writeText("old") }
        // Something in the way of the new text stands in for a full phone.
        File(tmp.root, "undo.json.new/x").mkdirs()
        assertTrue(runCatching { file.writeWhole("new") }.isFailure)
        assertEquals("old", file.readText())
    }
}
