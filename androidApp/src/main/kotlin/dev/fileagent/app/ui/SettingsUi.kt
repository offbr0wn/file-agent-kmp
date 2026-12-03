package dev.fileagent.app.ui

import dev.fileagent.app.settings.SettingsIntent
import dev.fileagent.app.settings.SettingsState

/** App preferences and their intents, handed to the screens that show or change them. */
class SettingsUi(val state: SettingsState, val onIntent: (SettingsIntent) -> Unit)
