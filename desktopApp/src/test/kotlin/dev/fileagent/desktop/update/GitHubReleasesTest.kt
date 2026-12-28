package dev.fileagent.desktop.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GitHubReleasesTest {
    private val file = GitHubReleases.fileFor("aarch64")

    private fun release(tag: String, news: String, name: String = file, digest: String? = "\"sha256:AB\"", draft: Boolean = false) =
        """{"tag_name":"$tag","draft":$draft,"body":"**What's new**\n$news\n\n**Download**\n- not news","extra":1,"assets":[""" +
            """{"name":"$name","size":107,"digest":$digest,"browser_download_url":"${GitHubReleases.DOWNLOADS}$tag/$name"}]}"""

    private fun read(build: Int, vararg releases: String) = GitHubReleases.read(releases.joinToString(",", "[", "]"), build, file)

    @Test
    fun findsTheNewestMacVersionAndAllItsNews() {
        val found = read(
            52,
            release("build-400", "- 📱 Phone news"),
            release("windows-60", "- Windows news", "FileAgent-Windows.exe"),
            release("mac-56", "- 🛠️ Behind-the-scenes fixes"),
            release("mac-57", "- ✨ Faster search.\n- 📁 “Free up space” is clearer"),
            release("mac-52", "- 🗂️ Old news"),
        )
        assertEquals(
            NewVersion(
                57,
                listOf("Faster search", "“Free up space” is clearer"),
                "${GitHubReleases.DOWNLOADS}mac-57/$file",
                107,
                "ab",
            ),
            found.newer,
        )
        assertEquals(listOf("Old news"), found.news)
    }

    @Test
    fun theNewestVersionHasNothingToGet() {
        val found = read(57, release("mac-57", "- 🛠️ Behind-the-scenes fixes"), release("mac-56", "- x"))
        assertNull(found.newer)
        assertEquals(listOf("Behind-the-scenes fixes"), found.news)
    }

    @Test
    fun aReleaseWithoutThisMacsFileIsPassedOver() {
        val found = read(
            52,
            release("mac-60", "- a", draft = true),
            release("mac-59", "- b", GitHubReleases.fileFor("x86_64")),
            release("mac-58", "- c", digest = "null"),
            release("mac-57", "- Good"),
        )
        assertEquals(57, found.newer?.build)
        assertEquals(listOf("Good"), found.newer?.news)
    }
}
