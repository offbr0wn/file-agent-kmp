package dev.fileagent.app.ui

import dev.fileagent.app.nas.NasIntent
import dev.fileagent.app.nas.NasState

/** NAS state and its intents, handed to every screen that lists or adds NAS drives. */
class NasUi(val state: NasState, val onIntent: (NasIntent) -> Unit)
