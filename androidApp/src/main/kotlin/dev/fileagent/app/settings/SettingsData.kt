package dev.fileagent.app.settings

import android.content.Context
import dev.fileagent.app.AppGraph
import dev.fileagent.app.AppFont
import dev.fileagent.app.AutoSortWorker
import dev.fileagent.app.ReplyStyle
import dev.fileagent.app.ThemeMode
import java.io.File

/** The person's app preferences, saved on the phone. */
interface PreferenceStore {
    /** "system", "light" or "dark". */
    var theme: ThemeMode

    /** The font used for all text. */
    var font: AppFont

    /** Reading size: 1.0 normal, 1.15 large, 1.3 larger. */
    var textScale: Float

    /** "short" or "detailed": how the AI talks. */
    var replyStyle: ReplyStyle

    /** False until the first-run guide is finished. */
    var onboarded: Boolean

    /** Sorts new downloads in the background. Changing it schedules or cancels the job. */
    var autoSort: Boolean

}

class GraphPreferences(private val graph: AppGraph, private val context: Context) : PreferenceStore {
    override var theme by graph::theme
    override var font by graph::font
    override var textScale by graph::textScale
    override var replyStyle by graph::replyStyle
    override var onboarded by graph::onboarded
    override var autoSort: Boolean
        get() = graph.autoSortEnabled
        set(on) {
            graph.autoSortEnabled = on
            AutoSortWorker.schedule(context, on)
        }
}

/** Why the app closed last time, if it crashed. */
interface CrashLog {
    fun read(): String?

    fun clear()
}

class FileCrashLog(private val file: File) : CrashLog {
    override fun read() = runCatching { file.takeIf { it.exists() }?.readText() }.getOrNull()

    override fun clear() {
        runCatching { file.delete() }
    }
}
