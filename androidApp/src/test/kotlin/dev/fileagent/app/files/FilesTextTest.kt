package dev.fileagent.app.files

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Files' lines read the same as when the ViewModel wrote them itself. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class FilesTextTest {
    private val t = ResourceFilesText(RuntimeEnvironment.getApplication().resources)

    @Test
    fun busyLines() {
        assertEquals("Moving 2 of 5", t.busy(FilesBusy(FilesTask.Bin, 2, 5)))
        assertEquals("Renaming", t.busy(FilesBusy(FilesTask.Rename)))
        assertEquals("Zipping…", t.busy(FilesBusy(FilesTask.Zip)))
        assertEquals("Copying · 40%", t.busy(FilesBusy(FilesTask.Copy, percent = 40)))
        assertEquals("Moving 3 files…", t.working(FilesTask.Move, 3))
        assertEquals("Making folder…", t.working(FilesTask.NewFolder, 1))
    }

    @Test
    fun notesAndErrors() {
        assertEquals("3 in bin", t.note(FilesNote.Done(FilesTask.Bin, 3, 3)))
        assertEquals("1,780 in bin", t.note(FilesNote.Done(FilesTask.Bin, 1780, 1780)))
        assertEquals("Folder made", t.note(FilesNote.Done(FilesTask.NewFolder, 1, 1)))
        assertEquals("Already here", t.note(FilesNote.Copied(0, 2)))
        assertEquals("Copied 2 here, originals kept, 1 already here", t.note(FilesNote.Copied(2, 1)))
        assertEquals("1 failed: Locked", t.error(FilesError.Failed(FilesTask.Rename, 1, "Locked")))
        assertEquals("Couldn't zip: Full", t.error(FilesError.Failed(FilesTask.Zip, 1, "Full")))
        assertEquals("Can't open this folder", t.error(FilesError.CantOpen(null)))
        assertEquals("Don't use / \\ : * ? \" < > |", t.problem(NameProblem.BadCharacters))
        assertEquals("Undid it", t.undone(0))
        assertEquals("Moved", t.finished(FilesNote.Done(FilesTask.Move, 1, 1), null))
    }
}
