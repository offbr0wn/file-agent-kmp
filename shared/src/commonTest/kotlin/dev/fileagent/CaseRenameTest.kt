package dev.fileagent

import dev.fileagent.agent.FileAgent
import dev.fileagent.agent.PlannedAction
import dev.fileagent.fs.FileSystemGateway
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** Phone storage and NAS drives ignore case: "Download/Photo.jpg" finds "Download/photo.jpg". */
private class CaseBlindFs(val fake: FakeFs) : FileSystemGateway by fake {
    override fun exists(path: String) = (fake.fileSet + fake.dirSet).any { it.equals(path, ignoreCase = true) }
}

class CaseRenameTest {
    @Test fun `a rename that only changes case is planned`() = runTest {
        val fs = CaseBlindFs(FakeFs(listOf("Download/photo.jpg")))
        val llm = ScriptedLlm(
            listOf(
                listOf("propose_move" to mapOf("from" to "Download/photo.jpg", "to" to "Download/Photo.jpg")),
                listOf("finish" to mapOf("summary" to "Capitalised")),
            ),
        )
        val plan = FileAgent(llm, fs).plan("capitalise my photo's name")
        assertEquals(listOf<PlannedAction>(PlannedAction.Move("Download/photo.jpg", "Download/Photo.jpg", "")), plan.actions)
    }

    @Test fun `a different file with the same name still blocks the move`() = runTest {
        val fs = CaseBlindFs(FakeFs(listOf("Download/photo.jpg", "Pictures/Photo.jpg")))
        val llm = ScriptedLlm(
            listOf(
                listOf("propose_move" to mapOf("from" to "Download/photo.jpg", "to" to "Pictures/photo.jpg")),
                listOf("finish" to mapOf("summary" to "Moved")),
            ),
        )
        val plan = FileAgent(llm, fs).plan("move my photo to Pictures")
        assertEquals(emptyList(), plan.actions)
    }
}
