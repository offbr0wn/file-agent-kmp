package dev.fileagent.desktop.chat

import dev.fileagent.agent.BIN_FOLDER
import dev.fileagent.agent.ExecutionResult
import dev.fileagent.agent.PlannedAction
import dev.fileagent.agent.isRename
import dev.fileagent.desktop.ai.LocalAiException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.UnknownHostException

/**
 * The short lines the app itself adds to a chat. They are saved with the chat and told to the AI, like
 * the messages around them, so they are written here once and not looked up each time they are drawn.
 */
object ChatNotes {
    const val NOT_NOW = "Nothing moved"

    /** "Moved 12 files, 2 in the bin. 1 stayed where it was." */
    fun applied(result: ExecutionResult): String {
        val done = result.batch.done
        val moves = done.filterIsInstance<PlannedAction.Move>()
        val binned = moves.count { "/$BIN_FOLDER/" in it.to }
        val renamed = moves.count { it.isRename() }
        val moved = moves.size - binned - renamed
        val copied = done.count { it is PlannedAction.Copy }
        val said = listOfNotNull(
            line("Moved", moved),
            line("Renamed", renamed),
            line("Copied", copied),
            line("Put", binned)?.plus(" in the bin"),
            done.filterIsInstance<PlannedAction.Zip>().takeIf { it.isNotEmpty() }?.joinToString { "Made ${it.to.substringAfterLast('/')}" },
            done.filterIsInstance<PlannedAction.Unzip>().takeIf { it.isNotEmpty() }
                ?.joinToString { "Unpacked ${it.path.substringAfterLast('/')}" },
        )
        val made = done.count { it is PlannedAction.Mkdir }
        val main = when {
            said.isNotEmpty() -> said.first() + said.drop(1).joinToString("") { ", " + it.replaceFirstChar(Char::lowercase) }
            result.failures.isNotEmpty() -> return "Nothing changed. ${why(result)}"
            result.skipped > 0 -> "Those files are already there"
            else -> "Made $made ${if (made == 1) "folder" else "folders"}"
        }
        val left = result.failures.size
        return if (left == 0) main else "$main. $left stayed where ${if (left == 1) "it was" else "they were"}. ${why(result)}"
    }

    fun putBack(back: Int, stuck: Int): String = when {
        stuck == 0 -> "Everything is back where it was"
        back == 0 -> "Nothing could go back. Close the files if they’re open, then try again."
        else -> "$back back where they were, $stuck could not go back. Close them if they’re open, then try again."
    }

    /** Why the AI could not answer. What the AI itself said is kept. */
    fun error(cause: Throwable): String = when (cause) {
        is UnknownHostException, is ConnectException, is NoRouteToHostException ->
            "File Agent couldn’t reach the AI. Check your internet and try again."
        is LocalAiException -> if (cause.started) {
            "The AI on this computer got mixed up. Send your message again, or start a new chat."
        } else {
            "The AI on this computer couldn’t start. It needs about 6 GB of free memory. Close some apps and try again, or pick another AI."
        }
        else -> cause.message ?: cause.toString()
    }

    /** A step of the AI, said for a window that has no Files tab and with file names for paths. */
    fun step(line: String): String = when {
        line.startsWith("Watched ") ->
            "Looked inside " +
                line.removePrefix("Watched ").split(", ").joinToString { it.substringAfterLast('/') }
        line.startsWith("Opened ") -> line.removeSuffix(" in Files")
        else -> line
    }

    fun freeModel(name: String): String = "Switched to $name. Your Gemini key’s free plan doesn’t include the model it was on."

    private fun line(verb: String, files: Int): String? = when (files) {
        0 -> null
        1 -> "$verb 1 file"
        else -> "$verb $files files"
    }

    private fun why(result: ExecutionResult): String {
        val reason = result.failures.first().second
        return if ("space" in reason) reason else "It may be open in another app."
    }
}
