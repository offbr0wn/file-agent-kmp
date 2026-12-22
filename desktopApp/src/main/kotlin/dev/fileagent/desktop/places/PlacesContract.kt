package dev.fileagent.desktop.places

import dev.fileagent.desktop.data.Place

/** Whether the app has been let into a folder. */
enum class FolderAccess { NotAsked, Checking, Allowed, Denied }

/** One row on the "Which folders can File Agent tidy?" screen. */
data class PlaceOption(
    val place: Place,
    val access: FolderAccess,
    val picked: Boolean = false,
    /** Files that sit loose in it. Null until the app has been let in. */
    val looseFiles: Int? = null,
    val inOneDrive: Boolean = false,
)

data class PlacesState(
    val options: List<PlaceOption> = emptyList(),
    /** True on a Mac, where each folder needs a yes from the person first. */
    val asksPerFolder: Boolean = false,
    /** The folder screen is showing: on the first run, or opened again from Settings. */
    val choosing: Boolean = false,
    /** Folders were picked before, so this isn't the first run. */
    val hasSaved: Boolean = false,
    val problem: PlacesProblem? = null,
) {
    val canStart: Boolean get() = options.any { it.picked }
}

enum class PlacesProblem {
    /** The picked folder belongs to the computer (Windows, System...). */
    SystemFolder,

    /** That folder is already in the list. */
    AlreadyThere,
}

sealed interface PlacesIntent {
    /** Tick or untick a folder. On a Mac the first tick makes macOS ask. */
    data class Toggle(val path: String) : PlacesIntent
    data object AddFolder : PlacesIntent
    data class FolderPicked(val path: String) : PlacesIntent
    data object Start : PlacesIntent

    /** Settings: change which folders the app sees. */
    data object ChooseAgain : PlacesIntent
}

sealed interface PlacesEffect {
    /** Open the computer's own folder picker. */
    data object PickFolder : PlacesEffect
}
