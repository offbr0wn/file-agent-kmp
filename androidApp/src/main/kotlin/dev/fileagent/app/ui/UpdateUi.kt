package dev.fileagent.app.ui

import dev.fileagent.app.update.UpdateIntent
import dev.fileagent.app.update.UpdateState

/** In-app update state and its intents, for Settings > App and the notice over the chat. */
class UpdateUi(val state: UpdateState, val onIntent: (UpdateIntent) -> Unit)
