package dev.fileagent

import dev.fileagent.agent.PlannedAction
import dev.fileagent.agent.destinationFolder
import dev.fileagent.agent.groupByDestination
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DestinationFolderTest {
    @Test fun moveGivesTheWholeFolder() {
        assertEquals("Download/Sorted/Images", PlannedAction.Move("Download/a.jpg", "Download/Sorted/Images/a.jpg", "").destinationFolder())
        assertEquals("NAS/Photos/2026", PlannedAction.Copy("DCIM/Camera/b.jpg", "/NAS/Photos/2026/b.jpg", "").destinationFolder())
    }

    @Test fun renamesAndOtherStepsHaveNone() {
        assertNull(PlannedAction.Move("Download/a.jpg", "Download/b.jpg", "").destinationFolder())
        assertNull(PlannedAction.Delete("Download/a.jpg", "").destinationFolder())
        assertNull(PlannedAction.Mkdir("Download/Sorted", "").destinationFolder())
        assertNull(PlannedAction.Move("a.jpg", "Images", "").destinationFolder())
    }

    @Test fun rowsGroupByFolderInFirstSeenOrder() {
        val actions = listOf(
            PlannedAction.Move("Download/1.jpg", "Download/Sorted/Images/1.jpg", ""),
            PlannedAction.Move("Download/2.pdf", "Download/Sorted/Documents/2.pdf", ""),
            PlannedAction.Delete("Download/old.apk", ""),
            PlannedAction.Move("Download/3.png", "Download/Sorted/Images/3.png", ""),
        )
        val order = groupByDestination(actions.withIndex().toList()).map { it.index }
        assertEquals(listOf(2, 0, 3, 1), order)
    }
}
