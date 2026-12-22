package dev.fileagent.desktop.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.fileagent.desktop.HostOs
import dev.fileagent.desktop.data.Place
import dev.fileagent.desktop.data.PlaceKind
import dev.fileagent.desktop.files.FilesState
import dev.fileagent.desktop.places.FolderAccess
import dev.fileagent.desktop.places.PlaceOption
import dev.fileagent.desktop.places.PlacesState
import dev.fileagent.desktop.sort.LastMove
import dev.fileagent.desktop.sort.SortFile
import dev.fileagent.desktop.sort.SortGroup
import dev.fileagent.desktop.sort.SortPreview
import dev.fileagent.desktop.sort.SortReady
import dev.fileagent.desktop.sort.SortResult
import dev.fileagent.desktop.sort.SortState
import dev.fileagent.fs.FileEntry
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Draws every screen, with the design's own sample files, into build/screens to compare with the design. */
class ScreensTest {
    private val day = 86_400_000L
    private val now = System.currentTimeMillis()
    private val mb = 1024L * 1024

    private val files = listOf(
        "Images" to listOf("IMG_2041.heic" to 2.4, "IMG_2042.heic" to 2.6, "Screenshot 18 Dec.png" to 0.86, "logo-final.svg" to 0.014),
        "Documents" to
            listOf("Boarding pass.pdf" to 0.205, "CV 2026.docx" to 0.0625, "Invoice 0192.pdf" to 0.088, "Rental agreement.pdf" to 1.1),
        "Videos" to listOf("clip_0412.mp4" to 48.0, "Screen recording.mov" to 126.0),
        "Archives" to listOf("site-backup.zip" to 310.0),
        "Installers" to listOf("PhotoEditor.dmg" to 142.0),
    )
    private val groups = files.map { (kind, list) ->
        SortGroup(
            "Downloads/Sorted/$kind",
            true,
            list.mapIndexed { i, (n, size) ->
                SortFile("Downloads/$n", "Downloads/Sorted/$kind/$n", (size * mb).toLong(), now - i * 5 * day)
            },
        )
    }
    private val places = listOf(
        Place("Downloads", "/d", PlaceKind.Downloads),
        Place("Desktop", "/k", PlaceKind.Desktop),
        Place("Documents", "/o", PlaceKind.Documents),
        Place("Pictures", "/p", PlaceKind.Pictures),
        Place("Data (D:)", "/x", PlaceKind.Drive),
    )
    private val filesState = FilesState(
        places = places,
        looseCounts = mapOf("Downloads" to 12, "Desktop" to 31, "Documents" to 8, "Pictures" to 0),
        path = "Downloads",
        entries = listOf("Invoices", "Trip photos").map { FileEntry("Downloads/$it", it, true, 0, now - 10 * day) } +
            groups.flatMap { it.files }.map { FileEntry(it.from, it.name, false, it.sizeBytes, it.modifiedMillis) }
                .sortedByDescending { it.modifiedMillis },
        itemCounts = mapOf("Downloads/Invoices" to 14, "Downloads/Trip photos" to 212),
    )
    private val sort = SortState("Downloads", SortReady(12, 5), lastMove = LastMove(31, 1))
    private val plan = sort.copy(preview = SortPreview("Downloads", groups, setOf("Downloads/CV 2026.docx")))
    private val picking = PlacesState(
        options = places.mapIndexed { i, p ->
            if (i == 0) PlaceOption(p, FolderAccess.Allowed, true, 12) else PlaceOption(p, FolderAccess.NotAsked)
        },
        asksPerFolder = true,
        choosing = true,
    )

    private fun draw(name: String, os: HostOs, dark: Boolean, sort: SortState = this.sort, places: PlacesState = PlacesState()) {
        val scene = ImageComposeScene(1280, 800, Density(1f)) {
            DeskTheme(dark) {
                AppScreen(AppUi(places, filesState, sort, {}, {}, {}), os) { Box(Modifier.fillMaxWidth().height(52.dp)) }
            }
        }
        try {
            // Words and pictures load a moment after the first frame.
            repeat(5) {
                scene.render(it * 16_000_000L)
                Thread.sleep(30)
            }
            val png = scene.render(200_000_000L).encodeToData()!!.bytes
            File("build/screens").mkdirs()
            File("build/screens/$name.png").writeBytes(png)
            assertTrue("$name is blank", png.size > 15_000)
        } finally {
            scene.close()
        }
    }

    @Test fun files() {
        draw("files-mac", HostOs.Mac, dark = false)
        draw("files-windows-dark", HostOs.Windows, dark = true)
    }

    @Test fun plan() {
        draw("plan-mac", HostOs.Mac, dark = false, sort = plan)
        draw("plan-windows-dark", HostOs.Windows, dark = true, sort = plan)
    }

    @Test fun moved() = draw("moved-mac", HostOs.Mac, false, sort.copy(result = SortResult("Downloads", 11, 5, 1, 1)))

    @Test fun pickFolders() {
        draw("folders-mac", HostOs.Mac, dark = false, places = picking)
        draw("folders-windows", HostOs.Windows, dark = false, places = picking.copy(asksPerFolder = false))
    }
}
