package dev.fileagent.desktop.update

/** A version on the releases page that is newer than this app. */
data class NewVersion(
    val build: Int,
    /** What a person would notice, from every version since this one. */
    val news: List<String>,
    val url: String,
    val bytes: Long,
    /** The file's fingerprint, to know that what came in is what was put out. */
    val sha256: String,
) {
    val name: String get() = versionName(build)
}

fun versionName(build: Int): String = "1.0.$build"

/** Why an update didn't happen. The version that is here keeps working in every case. */
enum class UpdateProblem {
    /** The connection was lost, or what came in was damaged. */
    BrokeOff,
    NoRoom,

    /** Opened from the download itself, where nothing can be replaced. */
    NotInApplications,

    /** This Mac account may not change the Applications folder. */
    NotAllowed,

    /** The new version arrived but couldn't take this one's place. */
    NotSwapped,
}

sealed interface UpdateStep {
    /** Nothing going on. A version found earlier waits in [UpdateState.found]. */
    data object Idle : UpdateStep
    data object Checking : UpdateStep
    data object CouldNotCheck : UpdateStep
    data class Downloading(val done: Long, val total: Long) : UpdateStep {
        val part: Float get() = if (total > 0) done.toFloat() / total else 0f
        val percent: Int get() = (part * 100).toInt()
    }

    /** Takes this version's place once the app closes. */
    data object Ready : UpdateStep
    data class Failed(val problem: UpdateProblem) : UpdateStep
}

/** The small card above Settings in the side list. */
enum class UpdateCard { New, Downloading, Ready, Failed, Done }

data class UpdateState(
    /** False where the app can't update itself: on Windows, and while developing. Then nothing of this shows. */
    val supported: Boolean = false,
    val build: Int = 0,
    val step: UpdateStep = UpdateStep.Idle,
    val found: NewVersion? = null,
    /** What this version brought. */
    val news: List<String> = emptyList(),
    /** When the releases page last answered. */
    val checkedAt: Long? = null,
    val byItself: Boolean = true,
    /** The card was closed. A newer version, or a new step, brings it back. */
    val hidden: Boolean = false,
    /** This is the first start after an update. */
    val justUpdated: Boolean = false,
    /** Restart as soon as no files are being moved. */
    val restarting: Boolean = false,
    /** Settings shows its App page. */
    val pageOpen: Boolean = false,
) {
    val version: String get() = versionName(build)

    val card: UpdateCard? get() = when {
        !supported || hidden -> null
        step is UpdateStep.Downloading -> UpdateCard.Downloading
        step is UpdateStep.Ready -> UpdateCard.Ready
        step is UpdateStep.Failed -> UpdateCard.Failed
        justUpdated -> UpdateCard.Done
        found != null -> UpdateCard.New
        else -> null
    }
}

sealed interface UpdateIntent {
    data object Check : UpdateIntent

    /** Downloads the version that was found. Also "Try again". */
    data object Download : UpdateIntent
    data object Stop : UpdateIntent
    data object Restart : UpdateIntent

    /** "Later", "When I quit" and the cross. */
    data object HideCard : UpdateIntent
    data class LookByItself(val on: Boolean) : UpdateIntent
    data object OpenPage : UpdateIntent
    data object ClosePage : UpdateIntent
}
