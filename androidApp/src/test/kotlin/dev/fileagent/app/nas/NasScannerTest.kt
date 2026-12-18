package dev.fileagent.app.nas

import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.asCoroutineDispatcher
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class NasScannerTest {
    private val pool = Executors.newSingleThreadExecutor()
    private val errors = Collections.synchronizedList(mutableListOf<Throwable>())

    @After
    fun tearDown() {
        pool.shutdownNow()
    }

    /**
     * Leaving the Files home (for example with "Tidy this folder") stops the scan. If that happened
     * while the phone's own address was still being looked up, the subnet probe crashed the app with
     * a NullPointerException.
     */
    @Test
    fun stoppingWhileTheAddressIsLookedUpDoesNotCrash() {
        val lookingUp = CountDownLatch(1)
        val stopped = CountDownLatch(1)
        val scanner = NasScanner(
            RuntimeEnvironment.getApplication(),
            pool.asCoroutineDispatcher() + CoroutineExceptionHandler { _, e -> errors += e },
        ) {
            lookingUp.countDown()
            stopped.await(5, TimeUnit.SECONDS)
            "192.0.2.10"
        }

        scanner.start()
        assertTrue(lookingUp.await(5, TimeUnit.SECONDS))
        scanner.stop()
        stopped.countDown()
        // The probe runs on the single pool thread, so this waits until it has finished.
        pool.submit {}.get(5, TimeUnit.SECONDS)

        assertEquals(emptyList<Throwable>(), errors.toList())
        assertEquals(emptyList<FoundNas>(), scanner.found.value)
    }
}
