package dev.fileagent

import dev.fileagent.agent.PlannedAction
import dev.fileagent.agent.isRename
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RenameTest {
    @Test fun `same folder with a new name is a rename`() {
        assertTrue(PlannedAction.Move("Pictures/Ripple/5.jpg", "Pictures/Ripple/Ripple Cyan 05.jpg", "").isRename())
        assertTrue(PlannedAction.Move("a.txt", "b.txt", "").isRename())
    }

    @Test fun `a move to another folder is not a rename`() {
        assertFalse(PlannedAction.Move("Pictures/5.jpg", "Pictures/Ripple/5.jpg", "").isRename())
        assertFalse(PlannedAction.Move("Pictures/5.jpg", "Pictures/Ripple/Cyan.jpg", "").isRename())
        assertFalse(PlannedAction.Delete("Pictures/5.jpg", "").isRename())
    }
}
