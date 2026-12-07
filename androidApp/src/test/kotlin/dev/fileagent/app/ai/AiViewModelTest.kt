package dev.fileagent.app.ai

import dev.fileagent.app.LocalModelState
import dev.fileagent.app.ModelInfo
import dev.fileagent.app.ModelStatus
import dev.fileagent.app.Provider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AiViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val scope = TestScope(dispatcher)

    private class FakeSettings : AiSettings {
        override var provider = Provider.Claude
        val keys = mutableMapOf<Provider, String>()
        val picked = mutableMapOf<Provider, String>()
        var live: List<ModelInfo>? = null
        val lists = mutableMapOf<Provider, List<ModelInfo>>()
        var refreshedWith: String? = null
        var lastKeyed = Provider.DeepSeek
        var canLock = true

        override fun keyFor(p: Provider) = if (p == Provider.Hosted) "hosted" else keys[p].orEmpty()

        override fun setKey(p: Provider, key: String): Boolean {
            if (!canLock) return false
            keys[p] = key.trim()
            lastKeyed = p
            return true
        }

        override val ownKeyProvider get() = lastKeyed
        override var customBaseUrl = ""

        override fun modelFor(p: Provider) = picked[p] ?: p.defaults.firstOrNull()?.id.orEmpty()

        override fun setModel(p: Provider, model: String) {
            picked[p] = model
        }

        override fun models(p: Provider) = lists[p] ?: p.defaults

        override suspend fun refreshModels(p: Provider, key: String): List<ModelInfo>? {
            refreshedWith = key
            live?.let { lists[p] = it }
            return live
        }
    }

    private class FakeLocal : LocalAi {
        override val ramGb = 4
        override var hasRoom = true
        var status = LocalModelState()
        var started = false
        var removed = false
        var removeCalls = 0
        var removeGate: kotlinx.coroutines.CompletableDeferred<Unit>? = null
        var checks = 0

        override fun state(): LocalModelState {
            checks++
            return status
        }

        override fun start() {
            started = true
            status = LocalModelState(ModelStatus.Ready)
        }

        override suspend fun remove() {
            removeCalls++
            removeGate?.await()
            removed = true
            status = LocalModelState()
        }
    }

    private val settings = FakeSettings()
    private val local = FakeLocal()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)

    @After fun tearDown() = Dispatchers.resetMain()

    private fun vm(): Pair<AiViewModel, AiRepository> {
        val repo = AiRepository(settings)
        val vm = AiViewModel(repo, local, dispatcher)
        scope.advanceUntilIdle()
        return vm to repo
    }

    private fun AiViewModel.send(intent: AiIntent) {
        onIntent(intent)
        scope.advanceUntilIdle()
    }

    @Test fun `starts with the saved AI, keys and phone memory`() {
        settings.keys[Provider.Claude] = "sk-ant-1234567890abcd"
        val (vm, repo) = vm()
        val s = vm.state.value
        assertEquals(Provider.Claude, s.active.provider)
        assertTrue(s.active.hasKey)
        assertTrue(s.hasKey(Provider.Claude))
        assertTrue(s.hasKey(Provider.Hosted))
        assertEquals("abcd", s.keyEnding(Provider.Claude))
        assertEquals(4, s.ramGb)
        assertEquals(repo.active.value, s.active)
        // A saved key means the live model list is asked for on start.
        assertEquals("sk-ant-1234567890abcd", settings.refreshedWith)
    }

    @Test fun `a key the phone can't lock isn't saved and the AI doesn't switch`() {
        val (vm, repo) = vm()
        settings.canLock = false
        vm.send(AiIntent.SaveKey(Provider.DeepSeek, "key-1234567890"))
        assertEquals(Provider.Claude, settings.provider)
        assertEquals(Provider.Claude, repo.active.value.provider)
        assertFalse(vm.state.value.hasKey(Provider.DeepSeek))
    }

    @Test fun `saving a key switches the AI and loads its models`() {
        val (vm, repo) = vm()
        settings.live = listOf(ModelInfo("deepseek-new", "DeepSeek New", false))
        vm.send(AiIntent.SaveKey(Provider.DeepSeek, " key-1234567890 "))
        assertEquals(Provider.DeepSeek, settings.provider)
        assertEquals(Provider.DeepSeek, repo.active.value.provider)
        assertTrue(repo.active.value.hasKey)
        // The built-in pick isn't offered any more, so the newest model is picked.
        assertEquals("deepseek-new", repo.active.value.model)
        assertEquals("DeepSeek New", repo.active.value.modelName)
        assertEquals(listOf("deepseek-new"), vm.state.value.modelsFor(Provider.DeepSeek).map { it.id })
        assertEquals(Provider.DeepSeek, vm.state.value.ownKeyProvider)
    }

    @Test fun `a Gemini key starts on Flash, not the newest Pro`() {
        val (vm, repo) = vm()
        settings.live = listOf(
            ModelInfo("gemini-3.1-pro-preview", "Gemini 3.1 Pro", true),
            ModelInfo("gemini-3.5-flash-lite", "Gemini 3.5 Flash Lite", true),
            ModelInfo("gemini-3.8-flash", "Gemini 3.8 Flash", true),
        )
        vm.send(AiIntent.SaveKey(Provider.Gemini, "AIza-key-1234567890"))
        // Google's free plan has no quota for Pro, so the pick moves to the full Flash model.
        assertEquals("gemini-3.8-flash", repo.active.value.model)
    }

    @Test fun `a model the user typed is kept when the list changes`() {
        settings.keys[Provider.OpenRouter] = "or-1234567890"
        settings.picked[Provider.OpenRouter] = "my/own-model"
        val (vm, _) = vm()
        settings.live = listOf(ModelInfo("other/model", "Other", true))
        vm.send(AiIntent.RefreshModels(Provider.OpenRouter))
        assertEquals("my/own-model", vm.state.value.modelFor(Provider.OpenRouter))
        assertFalse(vm.state.value.modelsFailed)
    }

    @Test fun `a failed model fetch is shown and keeps the old list`() {
        val (vm, _) = vm()
        settings.live = null
        vm.send(AiIntent.RefreshModels(Provider.Gemini, "typed-key-123"))
        assertEquals("typed-key-123", settings.refreshedWith)
        assertTrue(vm.state.value.modelsFailed)
        assertFalse(vm.state.value.modelsLoading)
        assertEquals(Provider.Gemini.defaults, vm.state.value.modelsFor(Provider.Gemini))
    }

    @Test fun `no key means no model fetch`() {
        val (vm, _) = vm()
        vm.send(AiIntent.RefreshModels(Provider.Gemini))
        assertNull(settings.refreshedWith)
        assertFalse(vm.state.value.modelsLoading)
    }

    @Test fun `keeping a key saves it without switching AI`() {
        val (vm, _) = vm()
        vm.send(AiIntent.KeepKey(Provider.OpenAI, "sk-openai-12345678"))
        assertEquals(Provider.Claude, settings.provider)
        assertTrue(vm.state.value.hasKey(Provider.OpenAI))
        vm.send(AiIntent.KeepKey(Provider.Gemini, " "))
        assertFalse(Provider.Gemini in settings.keys)
    }

    @Test fun `picking a model updates the chat's active AI`() {
        val (vm, repo) = vm()
        vm.send(AiIntent.SetModel(Provider.Claude, "claude-haiku-5-5"))
        assertEquals("claude-haiku-5-5", repo.active.value.model)
        assertEquals("Claude Haiku 5.5", vm.state.value.active.modelName)
        vm.send(AiIntent.SetModel(Provider.Claude, ""))
        assertEquals("claude-haiku-5-5", repo.active.value.model)
    }

    @Test fun `the Other server address is saved`() {
        val (vm, _) = vm()
        vm.send(AiIntent.SetCustomBaseUrl("https://api.together.xyz/v1"))
        assertEquals("https://api.together.xyz/v1", settings.customBaseUrl)
        assertEquals("https://api.together.xyz/v1", vm.state.value.customBaseUrl)
    }

    @Test fun `no room for the on-phone model says so`() {
        local.hasRoom = false
        val (vm, _) = vm()
        vm.send(AiIntent.DownloadLocalModel)
        assertFalse(local.started)
        assertEquals("Not enough free space. It needs about 3 GB.", vm.state.value.localProblem)
    }

    @Test fun `the on-phone model turns the AI on when ready, and off when deleted`() {
        settings.provider = Provider.Local
        val (vm, repo) = vm()
        assertFalse(repo.active.value.hasKey)
        vm.send(AiIntent.DownloadLocalModel)
        assertTrue(local.started)
        assertNull(vm.state.value.localProblem)
        assertEquals(ModelStatus.Ready, vm.state.value.localModel.status)
        assertTrue(repo.active.value.hasKey)
        vm.send(AiIntent.RemoveLocalModel)
        assertTrue(local.removed)
        assertEquals(ModelStatus.None, vm.state.value.localModel.status)
        assertFalse(repo.active.value.hasKey)
    }

    @Test fun `deleting the on-phone model shows it's busy until it's gone`() {
        settings.provider = Provider.Local
        local.status = LocalModelState(ModelStatus.Ready)
        val (vm, repo) = vm()
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        local.removeGate = gate
        vm.send(AiIntent.RemoveLocalModel)
        assertTrue(vm.state.value.removingLocal)
        assertEquals(ModelStatus.Ready, vm.state.value.localModel.status)
        vm.send(AiIntent.RemoveLocalModel) // a second tap while it deletes does nothing
        assertEquals(1, local.removeCalls)
        gate.complete(Unit)
        scope.advanceUntilIdle()
        assertFalse(vm.state.value.removingLocal)
        assertEquals(ModelStatus.None, vm.state.value.localModel.status)
        assertFalse(repo.active.value.hasKey)
    }

    @Test fun `the download check waits while the app is in the background`() {
        local.status = LocalModelState(ModelStatus.Downloading)
        val foreground = kotlinx.coroutines.flow.MutableStateFlow(false)
        val vm = AiViewModel(AiRepository(settings), local, dispatcher, foreground)
        scope.advanceTimeBy(10_000)
        assertEquals(0, local.checks)
        foreground.value = true
        scope.advanceTimeBy(2_500)
        assertTrue(local.checks >= 2)
        assertEquals(ModelStatus.Downloading, vm.state.value.localModel.status)
        // Leaving the app again pauses it.
        foreground.value = false
        scope.advanceTimeBy(1_000)
        val seen = local.checks
        scope.advanceTimeBy(10_000)
        assertEquals(seen, local.checks)
        local.status = LocalModelState(ModelStatus.Ready)
        foreground.value = true
        scope.advanceUntilIdle()
        assertEquals(ModelStatus.Ready, vm.state.value.localModel.status)
    }
}
