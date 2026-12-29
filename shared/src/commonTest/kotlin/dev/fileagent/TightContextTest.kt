package dev.fileagent

import dev.fileagent.agent.FileAgent
import dev.fileagent.agent.JunkFile
import dev.fileagent.agent.JunkFinder
import dev.fileagent.agent.JunkKind
import dev.fileagent.agent.PlannedAction
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The AI acts on short messages instead of asking back: one clean-up tool, a leaner history, clear rules. */
class TightContextTest {
    private val copies = object : JunkFinder {
        override suspend fun find(folder: String, kinds: Set<JunkKind>) = listOfNotNull(
            JunkFile("Download/photo (1).jpg", JunkKind.Copy, 2_000_000, keep = "Download/photo.jpg").takeIf { JunkKind.Copy in kinds },
            JunkFile("Download/app.apk", JunkKind.Installer, 30_000_000).takeIf { JunkKind.Installer in kinds },
        )
    }

    private fun junkFs() = FakeFs(
        listOf(
            "Download/photo.jpg",
            "Download/photo (1).jpg",
            "Download/app.apk",
            "Download/film.mp4.crdownload",
            "Download/Docs/cv.pdf",
            "Download/empty.txt",
            "Download/.hidden.tmp",
        ),
        dirs = listOf("Download/Old"),
        sizes = mapOf("Download/empty.txt" to 0L),
    )

    @Test
    fun cleanJunkPlansEveryKindInOneCall() = runTest {
        val fs = junkFs()
        val llm = ScriptedLlm(
            listOf(
                listOf("propose_clean_junk" to mapOf("folder" to "Download")),
                listOf("finish" to mapOf("summary" to "Cleaned")),
            ),
        )
        val plan = FileAgent(llm, fs, junk = copies).plan("junk")
        assertEquals(
            setOf("Download/photo (1).jpg", "Download/app.apk", "Download/film.mp4.crdownload", "Download/empty.txt", "Download/Old"),
            plan.actions.map { (it as PlannedAction.Delete).path }.toSet(),
        )
        assertTrue(fs.exists("Download/app.apk"), "nothing is removed before Apply")
    }

    @Test
    fun cleanJunkKeepsOneCopyWhenThePlanAlreadyBinsTheOther() = runTest {
        // The user first asked to delete photo.jpg, then to clean up junk: photo (1).jpg is the
        // only copy left, so it must not go to the bin as an "extra copy" too.
        val fs = junkFs()
        val llm = ScriptedLlm(
            listOf(
                listOf("propose_delete" to mapOf("path" to "Download/photo.jpg")),
                listOf("propose_clean_junk" to mapOf("folder" to "Download", "kinds" to "copies")),
                listOf("finish" to mapOf("summary" to "Cleaned")),
            ),
        )
        val plan = FileAgent(llm, fs, junk = copies).plan("delete photo.jpg and clean up")
        val deleted = plan.actions.map { (it as PlannedAction.Delete).path }
        assertEquals(listOf("Download/photo.jpg"), deleted)
    }

    @Test
    fun cleanJunkKeepsOneCopyWhenThePlanBinsTheFolderOfTheOther() = runTest {
        // "Delete the Old folder and clean up": the copy that would stay is inside Old, so it goes too.
        val fs = FakeFs(listOf("Download/Old/photo.jpg", "Download/photo.jpg", "Download/photo (1).jpg", "Download/Old/photo (2).jpg"))
        val same = object : JunkFinder {
            override suspend fun find(folder: String, kinds: Set<JunkKind>) =
                listOf("Download/Old/photo (2).jpg", "Download/photo.jpg", "Download/photo (1).jpg")
                    .map { JunkFile(it, JunkKind.Copy, 2_000_000, keep = "Download/Old/photo.jpg") }
        }
        val llm = ScriptedLlm(
            listOf(
                listOf("propose_delete" to mapOf("path" to "Download/Old")),
                listOf("propose_clean_junk" to mapOf("folder" to "Download", "kinds" to "copies")),
                listOf("finish" to mapOf("summary" to "Cleaned")),
            ),
        )
        val plan = FileAgent(llm, fs, junk = same).plan("delete Old and clean up")
        assertEquals(listOf("Download/Old", "Download/photo (1).jpg"), plan.actions.map { (it as PlannedAction.Delete).path })
    }

    @Test
    fun cleanJunkOnASlowPlaceSaysCopiesWereNotChecked() = runTest {
        // The app never reads a NAS for copies, so its finder comes back empty there.
        val none = object : JunkFinder {
            override suspend fun find(folder: String, kinds: Set<JunkKind>) = emptyList<JunkFile>()
        }
        suspend fun answer(args: Map<String, String>): String {
            val llm = ScriptedLlm(listOf(listOf("propose_clean_junk" to args), listOf("finish" to mapOf("summary" to "Done"))))
            val agent = FileAgent(llm, FakeFs(listOf("NAS/cv.pdf")), junk = none, slowPlace = { it == "NAS" })
            return agent.newSession("clean up").also { agent.run(it) }.messages.toString()
        }
        val all = answer(mapOf("folder" to "NAS"))
        assertTrue("Extra copies could not be checked" in all, all)
        assertFalse("0 extra copies" in all, all)
        assertTrue("0 app installers" in all, all)
        val onlyCopies = answer(mapOf("folder" to "NAS", "kinds" to "copies"))
        assertTrue("Extra copies could not be checked" in onlyCopies, onlyCopies)
        assertFalse("Nothing to clean up" in onlyCopies, onlyCopies)
    }

    @Test
    fun cleanJunkSaysSoWhenTheFolderIsClean() = runTest {
        val fs = FakeFs(listOf("Download/cv.pdf"))
        val llm = ScriptedLlm(
            listOf(
                listOf("propose_clean_junk" to mapOf("folder" to "Download")),
                listOf("finish" to mapOf("summary" to "Clean")),
            ),
        )
        val agent = FileAgent(llm, fs)
        val session = agent.newSession("clean up")
        val plan = agent.run(session)
        assertTrue(plan.actions.isEmpty())
        assertTrue("Nothing to clean up" in session.messages.toString(), session.messages.toString())
    }

    @Test
    fun cleanJunkWithoutTheAppsCheckStillFindsInstallersAndLeftovers() = runTest {
        val llm = ScriptedLlm(
            listOf(
                listOf("propose_clean_junk" to mapOf("folder" to "Download")),
                listOf("finish" to mapOf("summary" to "Cleaned")),
            ),
        )
        val paths = FileAgent(llm, junkFs()).plan("junk").actions.map { (it as PlannedAction.Delete).path }
        assertTrue("Download/app.apk" in paths && "Download/film.mp4.crdownload" in paths, paths.toString())
        assertFalse("Download/photo (1).jpg" in paths, "copies need the app's check")
        assertFalse(paths.any { ".hidden" in it }, "hidden files are left alone")
    }

    @Test
    fun oldListingsAreShortenedOnTheNextMessage() = runTest {
        val files = (1..200).map { "Download/holiday-photo-number-$it.jpg" }
        val llm = ScriptedLlm(
            listOf(
                listOf("list_dir" to mapOf("path" to "Download")),
                listOf("finish" to mapOf("summary" to "Lots of photos")),
                listOf("list_dir" to mapOf("path" to "Download")),
                listOf("finish" to mapOf("summary" to "Still lots")),
            ),
        )
        val agent = FileAgent(llm, FakeFs(files))
        val session = agent.newSession("what's in Download?")
        agent.run(session)
        val before = session.messages.toString().length
        assertTrue("holiday-photo-number-150" in session.messages.toString())

        agent.followUp(session, "and now?")
        val text = session.messages.toString()
        assertTrue("shortened: this is an old result" in text)
        // The first listing shrank; the fresh one from this message is whole.
        assertEquals(1, Regex("holiday-photo-number-150\\.jpg").findAll(text).count())
        assertTrue(text.length < before * 2 - 2_000, "history grew by less than a second full listing")

        // Running it again changes nothing more.
        val once = session.messages.toList()
        FileAgent.compactHistory(session.messages)
        FileAgent.compactHistory(session.messages)
        assertEquals(
            once.dropLast(2).toString().length,
            session.messages.dropLast(2).toString().length,
        )
    }

    @Test
    fun shortResultsAndPlansAreKept() = runTest {
        val llm = ScriptedLlm(
            listOf(
                listOf("propose_mkdir" to mapOf("path" to "Download/Docs")),
                listOf("propose_move" to mapOf("from" to "Download/cv.pdf", "to" to "Download/Docs/cv.pdf")),
                listOf("finish" to mapOf("summary" to "Moved CV")),
                listOf("finish" to mapOf("summary" to "Same plan")),
            ),
        )
        val agent = FileAgent(llm, FakeFs(listOf("Download/cv.pdf")))
        val session = agent.newSession("tidy")
        agent.run(session)
        val before = session.messages.toList()
        val plan = agent.followUp(session, "what will this do?")
        // The newest message joins the last one, so compare everything before it.
        assertEquals(before.dropLast(1), session.messages.take(before.size - 1), "short history is left exactly as it was")
        assertEquals(2, plan.actions.size)
    }

    @Test
    fun theRulesSayActDontAsk() {
        val p = FileAgent.SYSTEM_PROMPT
        assertTrue("Act, don't ask" in p)
        assertTrue("propose_clean_junk" in p)
        assertTrue("Never ask which folder" in p)
        assertFalse("even if earlier messages" in p, "the stale reminders are gone")
        assertTrue("propose_clean_junk" in FileAgent.LOCAL_SYSTEM_PROMPT)
        assertTrue(FileAgent.LOCAL_TOOLS.any { it.name == "propose_clean_junk" })
    }
}
