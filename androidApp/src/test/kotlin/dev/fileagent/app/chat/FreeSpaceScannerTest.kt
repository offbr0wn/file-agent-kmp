package dev.fileagent.app.chat

import dev.fileagent.agent.PlannedAction
import dev.fileagent.fs.FileEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FreeSpaceScannerTest {
    private val day = 24L * 60 * 60 * 1000
    private val now = 1000 * day

    /** An in-memory folder tree: path -> bytes (files) or null (folders). */
    private class Tree(val files: Map<String, ByteArray>, val modified: Map<String, Long> = emptyMap(), val sizes: Map<String, Long> = emptyMap()) {
        val opened = mutableListOf<String>()

        fun list(dir: String): List<FileEntry> {
            val prefix = "$dir/"
            val children = files.keys.filter { it.startsWith(prefix) }.map { prefix + it.removePrefix(prefix).substringBefore('/') }.distinct()
            return children.map { p ->
                val isFile = p in files
                FileEntry(p, p.substringAfterLast('/'), !isFile, if (isFile) sizes[p] ?: files.getValue(p).size.toLong() else 0, modified[p] ?: 0)
            }
        }

        fun open(path: String) = files.getValue(path).inputStream().also { opened += path }
    }

    private fun scanner(t: Tree) = FreeSpaceScanner(t::list, t::open, now)

    @Test fun `copies are files with the same bytes, wherever they are, keeping the oldest`() {
        val photo = ByteArray(5000) { (it % 7).toByte() }
        val t = Tree(
            mapOf(
                "D/photo.jpg" to photo,
                "D/photo (1).jpg" to photo.copyOf(),
                "D/Sub/holiday.jpg" to photo.copyOf(),
                // Same size and name pattern, different inside: not a copy.
                "D/other.jpg" to ByteArray(5000) { 1 },
                "D/other (1).jpg" to ByteArray(5000) { 2 },
            ),
            modified = mapOf("D/photo.jpg" to 5 * day, "D/photo (1).jpg" to 9 * day, "D/Sub/holiday.jpg" to 7 * day),
        )
        val found = scanner(t).scan("D", setOf(SpaceKind.Copies))
        assertEquals(1, found.copies.size)
        assertEquals("D/photo.jpg", found.copies.single().keep.path)
        assertEquals(setOf("D/photo (1).jpg", "D/Sub/holiday.jpg"), found.copies.single().extras.map { it.path }.toSet())
        assertEquals(5, found.scanned)
    }

    @Test fun `files with a size no other file has are never read`() {
        val t = Tree(mapOf("D/a.txt" to ByteArray(10), "D/b.txt" to ByteArray(20)))
        val found = scanner(t).scan("D")
        assertTrue(found.isEmpty)
        assertTrue(t.opened.isEmpty())
    }

    @Test fun `big old files, installers, and the bin and hidden files left alone`() {
        val big = FreeSpaceScanner.BIG
        val t = Tree(
            mapOf(
                "D/movie.mkv" to ByteArray(1),
                "D/new.mkv" to ByteArray(1),
                "D/small.mkv" to ByteArray(1),
                "D/app.apk" to ByteArray(3),
                "D/FileAgent Bin/1/old.apk" to ByteArray(4),
                "D/.hidden.apk" to ByteArray(5),
            ),
            modified = mapOf("D/movie.mkv" to 0, "D/new.mkv" to now - 10 * day, "D/small.mkv" to 0),
            sizes = mapOf("D/movie.mkv" to big, "D/new.mkv" to big + 1),
        )
        val found = scanner(t).scan("D")
        assertEquals(listOf("D/movie.mkv"), found.bigOld.map { it.path })
        assertEquals(listOf("D/app.apk"), found.installers.map { it.path })
    }

    @Test fun `the copy that stays is never offered as a big old file too`() {
        val big = FreeSpaceScanner.BIG
        val film = ByteArray(1) { 7 }
        val t = Tree(
            mapOf("D/film.mkv" to film, "D/film (1).mkv" to film.copyOf()),
            modified = mapOf("D/film.mkv" to 0, "D/film (1).mkv" to day),
            sizes = mapOf("D/film.mkv" to big, "D/film (1).mkv" to big),
        )
        val plan = scanner(t).scan("D").toPlan()
        assertEquals(listOf("D/film (1).mkv"), plan.actions.map { (it as PlannedAction.Delete).path })
    }

    @Test fun `copies of an installer are all installers, with none said to stay`() {
        val app = ByteArray(3) { 1 }
        val t = Tree(mapOf("D/app.apk" to app, "D/app (1).apk" to app.copyOf()))
        val both = scanner(t).scan("D")
        assertTrue(both.copies.isEmpty())
        assertEquals(setOf("D/app.apk", "D/app (1).apk"), both.installers.map { it.path }.toSet())
        // Looking for copies only, an installer is a file like any other.
        assertEquals("D/app.apk", scanner(t).scan("D", setOf(SpaceKind.Copies)).copies.single().keep.path)
    }

    @Test fun `a plan carries each file's group, size and the copy that stays`() {
        val keep = FileEntry("D/a.jpg", "a.jpg", false, 10, 1)
        val extra = FileEntry("D/a (1).jpg", "a (1).jpg", false, 10, 2)
        val big = FileEntry("D/b|c.iso", "b|c.iso", false, 500, 42)
        val plan = FreeSpaceFind("D", 3, listOf(CopySet(keep, listOf(extra))), listOf(big)).toPlan()
        assertTrue(SpaceItem.isSpacePlan(plan))
        assertEquals(SpaceItem("D/a (1).jpg", SpaceKind.Copies, 10, "D/a.jpg", null), SpaceItem.of(plan.actions[0]))
        assertEquals(SpaceItem("D/b|c.iso", SpaceKind.BigOld, 500, null, 42), SpaceItem.of(plan.actions[1]))
        assertEquals("2 files to the bin from D", plan.summary)
    }

    @Test fun `sizes read like people write them`() {
        assertEquals("2.4 GB", spaceSize((2.4 * (1L shl 30)).toLong()))
        assertEquals("820 MB", spaceSize(820L shl 20))
        assertEquals("4 KB", spaceSize(4096))
    }
}
