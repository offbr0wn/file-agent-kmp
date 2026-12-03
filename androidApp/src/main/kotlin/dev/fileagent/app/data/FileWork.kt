package dev.fileagent.app.data

import android.content.Context
import dev.fileagent.app.AgentService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Runs file work (move, copy, bin, undo) so leaving the screen can't cut it off. */
fun interface FileWorkRunner {
    /**
     * Starts [block], which returns the line for the "done" notification.
     * [onFailure] runs if the work throws, to clear any progress shown.
     */
    fun run(label: String, onFailure: () -> Unit, block: suspend () -> String)
}

/** Holds the app open with [AgentService] while the work runs, in the app's own [scope]. */
class ForegroundFileWork(private val context: Context, private val scope: CoroutineScope) : FileWorkRunner {
    override fun run(label: String, onFailure: () -> Unit, block: suspend () -> String) {
        AgentService.startFileWork(context, label)
        scope.launch {
            var result = "Done"
            try {
                result = block()
            } catch (e: Exception) {
                result = "Stopped: ${e.message?.take(80) ?: "error"}"
                onFailure()
            } finally {
                AgentService.endFileWork(result)
            }
        }
    }
}
