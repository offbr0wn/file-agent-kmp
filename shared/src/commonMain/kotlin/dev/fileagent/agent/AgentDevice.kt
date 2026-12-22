package dev.fileagent.agent

import dev.fileagent.llm.ToolSpec
import dev.fileagent.rules.RuleSorter
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

/**
 * What the app runs on. The AI's instructions are written for the phone; on a computer [fit] changes
 * the few words about phones, so it never tells someone at a Mac about their phone.
 */
enum class AgentDevice(private val sentence: String) {
    Phone(""),
    Mac("a Mac"),
    Windows("a Windows PC"),
    ;

    /** The folders files are sorted into by type, and the file types in each. */
    val categories: Map<String, Set<String>>
        get() = if (this == Phone) RuleSorter.DEFAULT_CATEGORIES else RuleSorter.DESKTOP_CATEGORIES

    val installers: Set<String> get() = categories[if (this == Phone) "APKs" else "Installers"].orEmpty()

    fun fit(text: String): String = if (this == Phone) {
        text
    } else {
        words.fold(text) { t, (from, to) -> t.replace(from, to) }
            .replace(PHONE_DOWNLOADS, "Downloads")
    }

    fun fit(tool: ToolSpec): ToolSpec = if (this == Phone) {
        tool
    } else {
        val schema = Json.parseToJsonElement(fit(tool.inputSchema.toString())).jsonObject
        tool.copy(description = fit(tool.description), inputSchema = schema)
    }

    private val words: List<Pair<String, String>>
        get() = listOf(
            "running on an Android phone" to "running on $sentence",
            "the files on the user's Android phone" to "the files on $sentence",
            "It switches the app to the\nFiles tab at that folder." to "It opens\nthat folder in the file list beside the chat.",
            "Replies are read on a small phone screen." to "Replies are read in a narrow chat beside the file list.",
            "Back up to the phone | Remind me tonight" to "Sort them by month | Leave them",
            "where each one is on the phone" to "where each one is on the computer",
            "like Screenshots inside DCIM: then the outer folder (DCIM)" to
                "like Invoices inside Documents: then the outer folder (Documents)",
            "DCIM/Screenshots" to "Documents/Invoices",
            "\"Downloads\" means the \"Download\" place. " to "",
            "can tap" to "can click",
            "the app's Files tab" to "the file list beside the chat",
            "until the user taps Apply" to "until the user says yes",
            "once the user applies it" to "once the user says yes",
            "To free the space for good, tell the user to tap \"Delete for good\";\nthe bin also clears itself after 7 days." to
                "To free the space for good, tell the user to\ndelete the \"FileAgent Bin\" folder themselves.",
            "Never touch Android/, hidden" to "Never touch hidden",
            "Never touch Android/ or hidden" to "Never touch hidden",
            "(phone to NAS)" to "(Downloads to another drive)",
            "copy my photos to the NAS" to "copy my photos to my other drive",
            "(.apk)" to if (this == Mac) "(.dmg, .pkg)" else "(.exe, .msi)",
            "APKs" to "Installers",
        )

    private companion object {
        /** The phone calls this folder "Download". */
        val PHONE_DOWNLOADS = Regex("\\bDownload\\b")
    }
}
