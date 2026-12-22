package dev.fileagent.app.account

import dev.fileagent.app.backup.BackupState
import android.app.Activity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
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
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class AccountViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val scope = TestScope(dispatcher)

    private class FakeApi : AccountApi {
        override val token: String get() = savedToken
        var savedToken = "fa_token"
        var signedIn = false
        var deleted = false
        var portal: Result<String> = Result.success("https://pay.example/portal")
        var stripePlus = false
        var loads = 0

        override fun setToken(token: String) {
            savedToken = token
        }

        var refusesKeys = false

        override suspend fun checkKey(key: String) {
            if (refusesKeys) error("That key doesn't work")
        }

        override suspend fun ensure() = Unit

        override suspend fun load(): HostedState {
            loads++
            return HostedState(
                signedUp = true,
                signedIn = signedIn,
                plan = if (stripePlus) HostedPlan.Plus else HostedPlan.Free,
                monthlyLeft = 5,
                canManage = stripePlus,
            )
        }

        override suspend fun signInWithGoogle(idToken: String, email: String) {
            signedIn = true
        }

        override suspend fun emailStart(email: String) = Unit

        override suspend fun emailVerify(email: String, code: String) {
            if (code != "123456") error("Wrong code")
            signedIn = true
        }

        override suspend fun signOut() {
            signedIn = false
        }

        override suspend fun deleteEverything() {
            deleted = true
        }

        override suspend fun report(reply: String) = true

        override suspend fun stripePortal() = portal.getOrThrow()
    }

    private class FakeBackup : ChatBackup {
        override val state = MutableStateFlow(BackupState())
        var on = false
        var restores = 0
        var manualSyncs = 0

        override suspend fun turnOn() {
            on = true
        }

        override suspend fun turnOff(deleteCloud: Boolean) {
            on = false
        }

        override suspend fun sync(manual: Boolean) {
            if (manual) manualSyncs++
        }

        override suspend fun restore(quiet: Boolean): Int? {
            restores++
            return 0
        }

        var forgets = 0

        override fun forget() {
            forgets++
        }
    }

    private class FakeStore : Store {
        override val prices = MutableStateFlow(mapOf(Product.Plus to "£4.99"))
        val bought = mutableListOf<Product>()
        var manage: String? = null

        override fun ready(product: Product, hosted: HostedState) = true

        override suspend fun buy(activity: Activity, product: Product, hosted: HostedState): String? {
            bought += product
            return "Thanks"
        }

        override fun sync(onChange: (String?) -> Unit) = Unit

        override fun manageUrl() = manage
    }

    private class FakeGoogle : GoogleAccounts {
        override suspend fun pick(activity: Activity) = "id-token" to "me@example.com"

        override suspend fun forget(activity: Activity) = Unit
    }

    private val api = FakeApi()
    private val backup = FakeBackup()
    private val store = FakeStore()
    private var chatsReloaded = 0
    private lateinit var vm: AccountViewModel
    private lateinit var activity: Activity

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        activity = Robolectric.buildActivity(Activity::class.java).get()
        vm = AccountViewModel(AccountRepository(api), backup, store, FakeGoogle(), { chatsReloaded++ }, usesEmailSignIn = true)
        scope.advanceUntilIdle()
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val state get() = vm.state.value

    private fun send(intent: AccountIntent) {
        vm.onIntent(intent)
        scope.advanceUntilIdle()
    }

    /** Runs the next Activity effect, as the screen would. */
    private fun runActivityEffect() = scope.runTest {
        (vm.effects.first() as AccountEffect.WithActivity).block(activity)
        advanceUntilIdle()
    }

    @Test
    fun startupLoadsTheAccountAndPrices() {
        assertEquals(5, state.hosted.left)
        assertEquals("£4.99", state.prices[Product.Plus])
        assertTrue(state.usesEmailSignIn)
    }

    @Test
    fun buyingWhileSignedOutAsksToSignInFirst() {
        send(AccountIntent.Buy(Product.Plus))
        assertEquals(SignInReason.Plus, state.signInFor)
        assertTrue(store.bought.isEmpty())
    }

    @Test
    fun buyingWhileSignedInUsesTheActivityAndShowsTheNote() {
        api.signedIn = true
        send(AccountIntent.Refresh())
        send(AccountIntent.Buy(Product.TopUp))
        runActivityEffect()
        assertEquals(listOf(Product.TopUp), store.bought)
        assertEquals("Thanks", state.payNote)
    }

    @Test
    fun googleSignInCarriesOnWithThePendingPurchase() {
        send(AccountIntent.Buy(Product.Plus))
        send(AccountIntent.SignInWithGoogle)
        assertTrue(state.signingIn)
        runActivityEffect()
        assertFalse(state.signingIn)
        assertNull(state.signInFor)
        assertTrue(state.hosted.signedIn)
        assertEquals(1, backup.restores)
        assertEquals(1, chatsReloaded)
        assertEquals(listOf(Product.Plus), store.bought)
    }

    @Test
    fun backUpNowAsksForAManualBackupSoTheCardSaysHowItWent() {
        send(AccountIntent.BackupNow)
        assertEquals(1, backup.manualSyncs)
    }

    @Test
    fun emailSignInSendsACodeThenChecksIt() {
        send(AccountIntent.AskSignIn())
        send(AccountIntent.EmailStart(" me@example.com "))
        assertEquals("me@example.com", state.codeSentTo)
        send(AccountIntent.EmailVerify("000000"))
        assertEquals("Wrong code", state.signInError)
        assertEquals("me@example.com", state.codeSentTo)
        send(AccountIntent.EmailVerify("123456"))
        assertNull(state.signInFor)
        assertNull(state.codeSentTo)
        assertTrue(state.hosted.signedIn)
    }

    @Test
    fun backupNeedsSignInFirst() {
        send(AccountIntent.BackupOn)
        assertEquals(SignInReason.Backup, state.signInFor)
        assertFalse(backup.on)
    }

    @Test
    fun manageSubscriptionOpensThePortalOrSaysWhy() = runTest(dispatcher) {
        api.stripePlus = true
        send(AccountIntent.Refresh())
        send(AccountIntent.ManageSubscription)
        assertEquals(AccountEffect.OpenUrl("https://pay.example/portal"), vm.effects.first())
        api.portal = Result.failure(IllegalStateException("No subscription"))
        send(AccountIntent.ManageSubscription)
        assertEquals("No subscription", state.payNote)
    }

    @Test
    fun manageWithoutStripeOpensTheStoresPageOrThePlanSheet() = runTest(dispatcher) {
        // Plus bought in Google Play: Manage opens Play's subscriptions page.
        store.manage = "https://play.example/subscriptions"
        send(AccountIntent.ManageSubscription)
        assertEquals(AccountEffect.OpenUrl("https://play.example/subscriptions"), vm.effects.first())
        // No page anywhere: the plan sheet opens instead of nothing happening.
        store.manage = null
        send(AccountIntent.ManageSubscription)
        assertTrue(state.usageSheet)
    }

    @Test
    fun aBackedUpKeyIsCheckedThenUsed() {
        assertFalse(AccountViewModel.keyLooksRight("nope"))
        val key = "fa_" + "x".repeat(40)
        assertTrue(AccountViewModel.keyLooksRight(key))
        send(AccountIntent.RestoreKey(" $key "))
        assertEquals(key, api.token)
        // The old account's backup key must not be used for the new account; its own backup comes back.
        assertEquals(1, backup.forgets)
        assertEquals(1, backup.restores)
    }

    @Test
    fun aKeyTheServerRefusesKeepsTheAccountInUse() {
        api.refusesKeys = true
        backup.on = true
        send(AccountIntent.RestoreKey("fa_" + "x".repeat(40)))
        assertEquals("fa_token", api.token)
        assertEquals("That key doesn't work", state.payNote)
        assertTrue(backup.on)
        assertEquals(0, backup.forgets)
    }

    @Test
    fun deletingMyDataForgetsTheAccount() {
        send(AccountIntent.DeleteMyData)
        assertTrue(api.deleted)
        assertFalse(state.hosted.signedUp)
        assertEquals(DeleteResult(ok = true), state.deleted)
    }

    @Test
    fun planKeysMatchTheServer() {
        assertEquals(HostedPlan.Plus, HostedPlan.from("plus"))
        assertEquals(HostedPlan.Free, HostedPlan.from("free"))
        assertEquals(HostedPlan.Free, HostedPlan.from(null))
    }
}
