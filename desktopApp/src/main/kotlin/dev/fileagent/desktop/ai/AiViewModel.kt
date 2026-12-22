package dev.fileagent.desktop.ai

import androidx.lifecycle.viewModelScope
import dev.fileagent.app.Provider
import dev.fileagent.app.ai.AiRepository
import dev.fileagent.app.ai.startingModel
import dev.fileagent.app.mvi.MviViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Who answers in the chat, and the person's own keys. */
class AiViewModel(private val ai: AiRepository, private val local: LocalModel, private val io: CoroutineDispatcher) :
    MviViewModel<AiState, AiIntent, AiEffect>(AiState(localFits = local.fits, local = local.state.value)) {
    private val settings = ai.settings

    init {
        // Its file was taken away since last time: something must still answer.
        if (settings.provider == Provider.Local && !local.state.value.ready) use(Provider.Hosted)
        viewModelScope.launch {
            local.state.collect { now ->
                val arrived = now.ready && current.local.downloading
                setState { copy(local = now) }
                if (arrived) useComputer()
            }
        }
        viewModelScope.launch {
            ai.active.collect { active -> setState { copy(provider = active.provider, keyOpen = keyOpen || active.provider.ownKey) } }
        }
        pick(settings.ownKeyProvider)
    }

    override fun onIntent(intent: AiIntent) {
        when (intent) {
            AiIntent.OpenSettings -> setState { copy(settingsOpen = true) }
            AiIntent.CloseSettings -> setState { copy(settingsOpen = false, problem = null) }
            AiIntent.UseFileAgent -> {
                setState { copy(keyOpen = false, problem = null) }
                use(Provider.Hosted)
            }
            AiIntent.UseOwnKey -> useOwnKey()
            is AiIntent.PickCompany -> pick(intent.provider)
            is AiIntent.SaveKey -> save(intent.key.trim(), intent.address.trim().trimEnd('/'))
            AiIntent.UseComputer -> if (local.state.value.ready) {
                useComputer()
            } else {
                local.start()
                setState { copy(settingsOpen = true) }
            }
            AiIntent.StopDownload -> viewModelScope.launch { local.stop() }
            AiIntent.GetKey -> current.keyProvider.keySite.takeIf { it.isNotEmpty() }?.let { sendEffect(AiEffect.OpenPage("https://$it")) }
        }
    }

    private fun useOwnKey() {
        val company = current.keyProvider
        setState { copy(keyOpen = true, settingsOpen = settingsOpen || !keySaved) }
        if (current.keySaved) use(company)
    }

    private fun useComputer() {
        setState { copy(keyOpen = false, problem = null) }
        use(Provider.Local)
    }

    private fun use(company: Provider) {
        settings.provider = company
        ai.sync()
    }

    private fun pick(company: Provider) {
        if (current.saving) return
        setState { copy(keyProvider = company, keySaved = false, address = settings.customBaseUrl, problem = null) }
        viewModelScope.launch {
            val saved = withContext(io) { settings.keyFor(company).isNotBlank() }
            if (current.keyProvider != company) return@launch
            setState { copy(keySaved = saved) }
            // Someone already using their own key moves to the company they pick.
            if (saved && current.provider.ownKey && current.provider != company) use(company)
        }
    }

    private fun save(key: String, address: String) {
        val company = current.keyProvider
        val problem = when {
            current.saving -> return
            company == Provider.Custom && !addressOk(address) -> KeyProblem.NotAnAddress
            key.length < SHORTEST_KEY || key.any { it.isWhitespace() } -> KeyProblem.NotAKey
            else -> null
        }
        if (problem != null) return setState { copy(problem = problem) }
        setState { copy(saving = true, problem = null) }
        viewModelScope.launch {
            val failed = withContext(io) { check(company, key, address) }
            setState { copy(saving = false, problem = failed, keySaved = keySaved || failed == null) }
            if (failed == null) use(company)
        }
    }

    /** Asks the company for its AIs with this key: if it answers, the key works. */
    private suspend fun check(company: Provider, key: String, address: String): KeyProblem? {
        val before = settings.customBaseUrl
        if (company == Provider.Custom) settings.customBaseUrl = address
        val models = settings.refreshModels(company, key)
        if (models == null) {
            if (company == Provider.Custom) settings.customBaseUrl = before
            return KeyProblem.NotAccepted
        }
        if (!settings.setKey(company, key)) return KeyProblem.CouldNotLock
        if (models.none { it.id == settings.modelFor(company) }) startingModel(company, models)?.let { settings.setModel(company, it.id) }
        return null
    }

    companion object {
        private const val SHORTEST_KEY = 8

        /** A key must not travel in the open, except to an AI on this same computer. */
        fun addressOk(address: String): Boolean = address.startsWith("https://") &&
            address.length > "https://".length ||
            Regex("""http://(localhost|127\.0\.0\.1)(:\d+)?(/.*)?""").matches(address)
    }
}
