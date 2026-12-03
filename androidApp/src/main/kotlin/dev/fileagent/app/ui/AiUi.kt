package dev.fileagent.app.ui

import dev.fileagent.app.ai.AiIntent
import dev.fileagent.app.ai.AiState

/** The AI settings and their intents, handed to every screen that picks or shows the AI. */
class AiUi(val state: AiState, val onIntent: (AiIntent) -> Unit)
