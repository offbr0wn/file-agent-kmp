package dev.fileagent.desktop.update

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.IOException

/**
 * The Mac app's releases on GitHub, tagged "mac-<build>". Not the "latest" one: that is always the Android app's.
 * [file] is the download for this Mac's chip.
 */
class GitHubReleases(private val http: HttpClient, private val file: String, private val address: String = ADDRESS) : ReleaseSource {
    override suspend fun look(build: Int): Releases {
        val answer = http.get(address) { header(HttpHeaders.Accept, "application/vnd.github+json") }
        if (answer.status != HttpStatusCode.OK) throw IOException("The releases page answered ${answer.status.value}")
        return read(answer.bodyAsText(), build, file)
    }

    @Serializable
    private data class Release(
        @SerialName("tag_name") val tag: String,
        val body: String? = null,
        val draft: Boolean = false,
        val assets: List<Asset> = emptyList(),
    )

    @Serializable
    private data class Asset(
        val name: String,
        val size: Long = 0,
        val digest: String? = null,
        @SerialName("browser_download_url") val url: String = "",
    )

    companion object {
        /** The one place that says where updates come from. */
        private const val REPO = "offbr0wn/file-agent-kmp"
        private const val ADDRESS = "https://api.github.com/repos/$REPO/releases?per_page=100"
        const val DOWNLOADS = "https://github.com/$REPO/releases/download/"

        private const val TAG = "mac-"
        private const val SHA = "sha256:"
        private const val LONGEST_NEWS = 6
        private val json = Json { ignoreUnknownKeys = true }

        /** The download that suits this Mac. */
        fun fileFor(chip: String): String = if (chip == "aarch64") "FileAgent-Mac-Apple-chip.dmg" else "FileAgent-Mac-Intel.dmg"

        fun read(page: String, build: Int, file: String): Releases {
            val mac = json.decodeFromString<List<Release>>(page).filterNot { it.draft }
                .mapNotNull { r -> r.tag.takeIf { it.startsWith(TAG) }?.removePrefix(TAG)?.toIntOrNull()?.let { it to r } }
                .sortedByDescending { it.first }
            // A release without this Mac's file, or without its fingerprint, is not one to offer.
            val newest = mac.firstNotNullOfOrNull { (number, release) ->
                release.assets.firstOrNull {
                    it.name == file && it.url.startsWith(DOWNLOADS) && it.digest?.startsWith(SHA) == true && it.size > 0
                }?.let { number to it }
            }?.takeIf { it.first > build }
            return Releases(
                newest?.let { (number, asset) ->
                    val since = mac.filter { it.first in (build + 1)..number }.map { it.second.body }
                    NewVersion(number, news(since), asset.url, asset.size, asset.digest!!.removePrefix(SHA).lowercase())
                },
                news(mac.filter { it.first == build }.map { it.second.body }),
            )
        }

        /** The lines under "What's new", without the picture each starts with, newest first. */
        fun news(notes: List<String?>): List<String> {
            val lines = notes.flatMap { note ->
                note.orEmpty().lines().dropWhile { !it.startsWith("**What's new") }.drop(1).takeWhile { it.isNotBlank() }
                    .map { it.replace(Regex("""^[^\p{L}\p{N}“"']+"""), "").trim().trimEnd('.') }
            }.filter { it.isNotEmpty() }.distinct()
            // Only worth saying when there is nothing else to say.
            return lines.filterNot { it.startsWith("Behind-the-scenes") }.ifEmpty { lines }.take(LONGEST_NEWS)
        }
    }
}
