package dev.fileagent.app.nas

import dev.fileagent.app.FoundNas

/** NAS drives: what the scan found, which saved ones are offline, and a sign-in in progress. */
data class NasState(
    /** NAS drives found on the Wi-Fi. */
    val found: List<FoundNas> = emptyList(),
    val scanning: Boolean = false,
    /** Saved NAS addresses that can't be reached right now (off, or not on this network). */
    val offline: Set<String> = emptySet(),
    /** Shares a NAS offers, after signing in. Null until signed in. */
    val shares: List<String>? = null,
    /** The NAS's own name from the last sign-in. */
    val serverName: String? = null,
    val signingIn: Boolean = false,
    /** Why the last sign-in failed, in a few words. */
    val error: String? = null,
)

sealed interface NasIntent {
    /** Looks for NAS drives on the Wi-Fi while a screen that lists them is open. */
    data object StartScan : NasIntent

    data object StopScan : NasIntent

    /** Checks which saved NAS drives answer, and learns their names. */
    data object CheckOnline : NasIntent

    /** Signs in to a NAS and lists its shares, so the user can tick instead of type. */
    data class SignIn(val host: String, val user: String, val password: String) : NasIntent

    /** Forgets the last sign-in (shares, name and error). */
    data object ClearSignIn : NasIntent
}

/** NAS has no one-off effects yet. */
sealed interface NasEffect
