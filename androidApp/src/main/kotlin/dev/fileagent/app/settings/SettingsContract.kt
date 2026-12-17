package dev.fileagent.app.settings

import dev.fileagent.app.AppFont
import dev.fileagent.app.AppStyle
import dev.fileagent.app.ReplyStyle
import dev.fileagent.app.ThemeMode

/** App preferences, the bin and the crash note. */
data class SettingsState(
    /** "system", "light" or "dark". */
    val theme: ThemeMode = ThemeMode.System,
    /** The font for all text. */
    val font: AppFont = AppFont.Original,
    /** Classic or Glass (beta). */
    val style: AppStyle = AppStyle.Classic,
    /** Glass: less see-through. */
    val glassEasyRead: Boolean = false,

    /** Reading size multiplier. */
    val textScale: Float = 1f,
    /** "short" or "detailed" replies. */
    val replyStyle: ReplyStyle = ReplyStyle.Short,
    /** First-run guide finished. */
    val onboarded: Boolean = true,
    /** What is in the bins of the saved places (files, bytes). Null until counted. */
    val bin: Pair<Int, Long>? = null,
    /** Why the app closed last time, if it crashed. */
    val crash: String? = null,
)

sealed interface SettingsIntent {
    data class SetTheme(val theme: ThemeMode) : SettingsIntent

    data class SetFont(val font: AppFont) : SettingsIntent

    data class SetStyle(val style: AppStyle) : SettingsIntent

    data class SetGlassEasyRead(val on: Boolean) : SettingsIntent

    data class SetTextScale(val scale: Float) : SettingsIntent

    data class SetReplyStyle(val style: ReplyStyle) : SettingsIntent

    data object FinishOnboarding : SettingsIntent

    data object CountBin : SettingsIntent

    /** Permanently removes everything in the bins. Undo for those deletes stops working. */
    data object EmptyBin : SettingsIntent

    data object ClearCrash : SettingsIntent
}

/** Settings has no one-off effects yet. */
sealed interface SettingsEffect
