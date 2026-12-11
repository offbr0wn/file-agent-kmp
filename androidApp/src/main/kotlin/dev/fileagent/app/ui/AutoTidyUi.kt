package dev.fileagent.app.ui

import dev.fileagent.app.autotidy.AutoTidyIntent
import dev.fileagent.app.autotidy.AutoTidyState

/** Auto-tidy's state and intents, for the Settings sheet, the Files menu and the Home card. */
class AutoTidyUi(val state: AutoTidyState, val onIntent: (AutoTidyIntent) -> Unit)
