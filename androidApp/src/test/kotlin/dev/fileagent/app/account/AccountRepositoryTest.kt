package dev.fileagent.app.account

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AccountRepositoryTest {
    /** The first load is slow and answers "signed out"; later loads answer "signed in". */
    private class SlowApi : AccountApi {
        val firstLoad = CompletableDeferred<Unit>()
        var loads = 0

        override val token = "fa_token"

        override fun setToken(token: String) = Unit

        override suspend fun checkKey(key: String) = Unit

        override suspend fun ensure() = Unit

        override suspend fun load(): HostedState {
            loads++
            if (loads == 1) {
                firstLoad.await()
                return HostedState(signedUp = true, signedIn = false)
            }
            return HostedState(signedUp = true, signedIn = true)
        }

        override suspend fun signInWithGoogle(idToken: String, email: String) = Unit

        override suspend fun emailStart(email: String) = Unit

        override suspend fun emailVerify(email: String, code: String) = Unit

        override suspend fun signOut() = Unit

        override suspend fun deleteEverything() = Unit

        override suspend fun report(reply: String) = true

        override suspend fun stripePortal() = ""
    }

    @Test
    fun refreshAskedDuringAnotherIsNotDropped() = runTest {
        val api = SlowApi()
        val repo = AccountRepository(api)
        launch { repo.refresh() } // e.g. the start-up load, still running
        advanceUntilIdle()
        launch { repo.refresh() } // after signing in
        advanceUntilIdle()
        api.firstLoad.complete(Unit)
        advanceUntilIdle()
        assertEquals(2, api.loads)
        assertTrue("signed-in answer must win", repo.hosted.value.signedIn)
    }
}
