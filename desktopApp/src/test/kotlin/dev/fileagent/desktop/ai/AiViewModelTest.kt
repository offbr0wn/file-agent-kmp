package dev.fileagent.desktop.ai

import dev.fileagent.app.Provider
import dev.fileagent.app.ai.AiRepository
import dev.fileagent.app.ai.AiSettings
import dev.fileagent.app.ai.ModelInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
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
    private class FakeSettings : AiSettings {
        val keys = mutableMapOf<Provider, String>()
        val picked = mutableMapOf<Provider, String>()
        var answers: List<ModelInfo>? = listOf(ModelInfo("claude-new", "Claude New", true))
        var canLock = true
        val asked = mutableListOf<String>()

        override var provider = Provider.Hosted
        override fun keyFor(p: Provider) = if (p == Provider.Hosted) "hosted" else keys[p].orEmpty()
        override fun setKey(p: Provider, key: String) = canLock.also { if (it) keys[p] = key }
        override val ownKeyProvider get() = keys.keys.lastOrNull() ?: Provider.Claude
        override var customBaseUrl = ""
        override fun modelFor(p: Provider) = picked[p] ?: p.model
        override fun setModel(p: Provider, model: String) {
            picked[p] = model
        }

        override fun models(p: Provider) = p.defaults
        override suspend fun refreshModels(p: Provider, key: String): List<ModelInfo>? {
            asked += "${p.name} $key $customBaseUrl".trim()
            return answers
        }
    }

    private val settings = FakeSettings()
    private val repository by lazy { AiRepository(settings) }
    private val main = StandardTestDispatcher()

    @Before fun setUp() = Dispatchers.setMain(main)

    @After fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.model() = AiViewModel(repository, main).also { advanceUntilIdle() }

    private fun TestScope.send(vm: AiViewModel, vararg intents: AiIntent) = intents.forEach {
        vm.onIntent(it)
        advanceUntilIdle()
    }

    @Test
    fun ownKeyWithNoKeySavedOpensSettingsAndKeepsTheAiThatWorks() = runTest(main) {
        val vm = model()
        send(vm, AiIntent.UseOwnKey)
        assertTrue(vm.state.value.settingsOpen)
        assertTrue(vm.state.value.keyOpen)
        assertEquals(Provider.Hosted, repository.active.value.provider)
    }

    @Test
    fun aKeyIsTriedThenSavedAndUsed() = runTest(main) {
        val vm = model()
        send(vm, AiIntent.SaveKey(" sk-ant-12345678 "))
        assertEquals(listOf("Claude sk-ant-12345678"), settings.asked)
        assertEquals("sk-ant-12345678", settings.keys[Provider.Claude])
        assertEquals("claude-new", settings.picked[Provider.Claude])
        assertEquals(Provider.Claude, vm.state.value.provider)
        assertTrue(vm.state.value.keySaved)
        assertNull(vm.state.value.problem)
    }

    @Test
    fun aKeyTheAiTurnsDownIsNotSaved() = runTest(main) {
        settings.answers = null
        val vm = model()
        send(vm, AiIntent.SaveKey("sk-ant-12345678"))
        assertEquals(KeyProblem.NotAccepted, vm.state.value.problem)
        assertTrue(settings.keys.isEmpty())
        assertEquals(Provider.Hosted, vm.state.value.provider)
        assertFalse(vm.state.value.saving)
    }

    @Test
    fun aKeyThatCannotBeLockedIsNotUsed() = runTest(main) {
        settings.canLock = false
        val vm = model()
        send(vm, AiIntent.SaveKey("sk-ant-12345678"))
        assertEquals(KeyProblem.CouldNotLock, vm.state.value.problem)
        assertEquals(Provider.Hosted, vm.state.value.provider)
    }

    @Test
    fun wordsThatAreNoKeyNeverLeaveTheComputer() = runTest(main) {
        val vm = model()
        send(vm, AiIntent.SaveKey("not a key at all"), AiIntent.SaveKey("short"))
        assertEquals(KeyProblem.NotAKey, vm.state.value.problem)
        assertTrue(settings.asked.isEmpty())
    }

    @Test
    fun anotherAiNeedsASecureAddress() = runTest(main) {
        val vm = model()
        send(vm, AiIntent.PickCompany(Provider.Custom), AiIntent.SaveKey("12345678", "http://example.com/v1"))
        assertEquals(KeyProblem.NotAnAddress, vm.state.value.problem)
        assertTrue(settings.asked.isEmpty())

        send(vm, AiIntent.SaveKey("12345678", "https://example.com/v1/"))
        assertEquals(listOf("Custom 12345678 https://example.com/v1"), settings.asked)
        assertEquals(Provider.Custom, vm.state.value.provider)

        assertTrue(AiViewModel.addressOk("http://localhost:1234/v1"))
        assertFalse(AiViewModel.addressOk("http://localhost.evil.com/v1"))
        assertFalse(AiViewModel.addressOk("https://"))
    }

    @Test
    fun aFailedAddressIsPutBack() = runTest(main) {
        settings.customBaseUrl = "https://works.example"
        settings.answers = null
        val vm = model()
        send(vm, AiIntent.PickCompany(Provider.Custom), AiIntent.SaveKey("12345678", "https://broken.example"))
        assertEquals("https://works.example", settings.customBaseUrl)
    }

    @Test
    fun movesBetweenSavedCompaniesAndBackToFileAgent() = runTest(main) {
        settings.keys[Provider.OpenAI] = "o"
        settings.keys[Provider.Claude] = "c"
        val vm = model()
        send(vm, AiIntent.UseOwnKey)
        assertEquals(Provider.Claude, vm.state.value.provider)
        assertFalse(vm.state.value.settingsOpen)
        send(vm, AiIntent.PickCompany(Provider.OpenAI))
        assertEquals(Provider.OpenAI, vm.state.value.provider)
        // Gemini has no key yet, so OpenAI keeps answering until one is saved.
        send(vm, AiIntent.PickCompany(Provider.Gemini))
        assertEquals(Provider.OpenAI, vm.state.value.provider)
        send(vm, AiIntent.UseFileAgent)
        assertEquals(Provider.Hosted, vm.state.value.provider)
        assertFalse(vm.state.value.keyOpen)
    }

    @Test
    fun getKeyOpensTheCompanysPage() = runTest(main) {
        val vm = model()
        send(vm, AiIntent.GetKey)
        assertEquals(AiEffect.OpenPage("https://console.anthropic.com"), vm.effects.first())
    }
}
