package dev.fileagent.desktop.account

import dev.fileagent.app.account.AccountApi
import dev.fileagent.app.account.AccountRepository
import dev.fileagent.app.account.HostedPlan
import dev.fileagent.app.account.HostedState
import dev.fileagent.app.account.Product
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AccountViewModelTest {
    private val signedIn = HostedState(
        signedUp = true,
        signedIn = true,
        planLink = "https://pay.example/plus",
        packLink = "https://pay.example/pack",
    )

    private inner class FakeApi : AccountApi {
        var server = HostedState(signedUp = true, monthlyLeft = 3)
        var afterSignIn = signedIn
        var works = true
        val calls = mutableListOf<String>()

        private fun call(name: String) {
            calls += name
            if (!works) error("no")
        }

        override val token = "t"
        override fun setToken(token: String) = Unit
        override suspend fun checkKey(key: String) = Unit
        override suspend fun ensure() = Unit
        override suspend fun load() = server
        override suspend fun signInWithGoogle(idToken: String, email: String) = Unit
        override suspend fun emailStart(email: String) = call("start $email")
        override suspend fun emailVerify(email: String, code: String) {
            call("verify $email $code")
            server = afterSignIn
        }

        override suspend fun signOut() = call("out")
        override suspend fun deleteEverything() = Unit
        override suspend fun report(reply: String) = true
        override suspend fun stripePortal() = "https://pay.example/manage"
    }

    private val api = FakeApi()
    private val main = StandardTestDispatcher()

    @Before fun setUp() = Dispatchers.setMain(main)

    @After fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.model() = AccountViewModel(AccountRepository(api)).also { advanceUntilIdle() }

    /** Runs what is due now, without skipping the minutes of waiting for a payment. */
    private fun TestScope.send(vm: AccountViewModel, vararg intents: AccountIntent) = intents.forEach {
        vm.onIntent(it)
        runCurrent()
    }

    @Test
    fun showsTheFreeMessagesBeforeThereIsAnAccount() {
        assertEquals(10, AccountState().left)
        assertEquals(10, AccountState().full)
    }

    @Test
    fun buyingPlusSignsInFirstThenPaysAndWaits() = runTest(main) {
        val vm = model()
        send(vm, AccountIntent.Buy(Product.Plus))
        assertEquals(Product.Plus, vm.state.value.signIn?.then)

        send(vm, AccountIntent.EmailTyped("sam@example.com"), AccountIntent.Continue)
        assertEquals("sam@example.com", vm.state.value.signIn?.sentTo)
        // The sixth digit signs in by itself.
        send(vm, AccountIntent.CodeTyped("40 71 23"))
        assertEquals(listOf("start sam@example.com", "verify sam@example.com 407123"), api.calls)
        assertNull(vm.state.value.signIn)
        assertEquals("https://pay.example/plus", vm.state.value.paying?.page)
        assertEquals(AccountEffect.OpenPage("https://pay.example/plus"), vm.effects.first())

        advanceTimeBy(20_000)
        assertNotNull(vm.state.value.paying)
        api.server = signedIn.copy(plan = HostedPlan.Plus, monthlyLeft = 1000)
        advanceTimeBy(5_000)
        assertNull(vm.state.value.paying)
        assertTrue(vm.state.value.plus)
        assertEquals(AccountEffect.Paid, vm.effects.first())
    }

    @Test
    fun someoneWhoAlreadyPaysIsNotAskedToPayAgain() = runTest(main) {
        api.afterSignIn = signedIn.copy(plan = HostedPlan.Plus)
        val vm = model()
        send(vm, AccountIntent.Buy(Product.Plus), AccountIntent.EmailTyped("sam@example.com"), AccountIntent.Continue)
        send(vm, AccountIntent.CodeTyped("407123"))
        assertNull(vm.state.value.paying)
        assertTrue(vm.state.value.plus)
    }

    @Test
    fun aTopUpIsNoticedWhenTheMessagesArrive() = runTest(main) {
        api.server = signedIn
        val vm = model()
        send(vm, AccountIntent.Buy(Product.TopUp))
        assertEquals("https://pay.example/pack", vm.state.value.paying?.page)
        api.server = signedIn.copy(packLeft = 500)
        advanceTimeBy(5_000)
        assertNull(vm.state.value.paying)
        assertEquals(500, vm.state.value.left)
    }

    @Test
    fun cancelStopsWaiting() = runTest(main) {
        api.server = signedIn
        val vm = model()
        send(vm, AccountIntent.Buy(Product.Plus), AccountIntent.StopWaiting)
        assertNull(vm.state.value.paying)
        // And it can be asked for again.
        send(vm, AccountIntent.Buy(Product.Plus))
        assertNotNull(vm.state.value.paying)
    }

    @Test
    fun givesUpWaitingInTheEnd() = runTest(main) {
        api.server = signedIn
        val vm = model()
        send(vm, AccountIntent.Buy(Product.Plus))
        advanceUntilIdle()
        assertNull(vm.state.value.paying)
    }

    @Test
    fun onlyASecurePaymentPageIsOpened() = runTest(main) {
        api.server = signedIn.copy(planLink = "http://pay.example/plus")
        val vm = model()
        send(vm, AccountIntent.Buy(Product.Plus))
        assertNull(vm.state.value.paying)
        assertTrue(vm.state.value.payProblem)
    }

    @Test
    fun aWrongCodeCanBeTypedAgain() = runTest(main) {
        val vm = model()
        send(vm, AccountIntent.SignIn, AccountIntent.EmailTyped("sam@example.com"), AccountIntent.Continue)
        api.works = false
        send(vm, AccountIntent.CodeTyped("000000"))
        assertEquals(SignInProblem.WrongCode, vm.state.value.signIn?.problem)
        assertEquals("", vm.state.value.signIn?.code)
        send(vm, AccountIntent.SendNewCode)
        assertEquals(SignInProblem.CouldNotSend, vm.state.value.signIn?.problem)
        api.works = true
        send(vm, AccountIntent.CodeTyped("407123"))
        assertNull(vm.state.value.signIn)
        assertTrue(vm.state.value.hosted.signedIn)
        assertNull(vm.state.value.paying)
    }

    @Test
    fun anEmailIsCheckedBeforeItIsSent() {
        assertTrue(SignIn("sam@example.com").canSend)
        listOf("", "sam", "sam@", "sam@example", "a b@example.com").forEach { assertTrue(it, !SignIn(it).canSend) }
    }
}
