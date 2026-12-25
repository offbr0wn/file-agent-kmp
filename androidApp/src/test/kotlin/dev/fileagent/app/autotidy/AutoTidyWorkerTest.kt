package dev.fileagent.app.autotidy

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import dev.fileagent.app.AppGraph
import dev.fileagent.app.AutoTidyWorker
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowEnvironment
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class AutoTidyWorkerTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val graph get() = AppGraph.get(app)

    /** Everything on the test's own thread, so a run is over when [runNow] returns. */
    @Before fun setUp() {
        ShadowEnvironment.addExternalDir("storage") // Android looks at it to tell whether the app may see files
        val config = Configuration.Builder().setExecutor(SynchronousExecutor()).setTaskExecutor(SynchronousExecutor())
            .setWorkerCoroutineContext(Dispatchers.Unconfined).build()
        WorkManagerTestInitHelper.initializeTestWorkManager(app, config)
    }

    private fun job(): WorkInfo = WorkManager.getInstance(app).getWorkInfosForUniqueWork("auto_tidy").get().last()

    /** Runs the waiting job now, whatever the time is. */
    private fun runNow() {
        val driver = WorkManagerTestInitHelper.getTestDriver(app)!!
        val id = job().id
        driver.setInitialDelayMet(id)
        driver.setAllConstraintsMet(id)
    }

    @Test fun `a run at another hour still leaves the next one for ten in the evening`() {
        graph.autoTidy.setOn("Nowhere", on = true)
        val first = job().id
        runNow()
        assertEquals(WorkInfo.State.ENQUEUED, job().state)
        val next = Calendar.getInstance().apply { timeInMillis = job().nextScheduleTimeMillis }
        assertEquals(first, job().id)
        assertEquals(22, next.get(Calendar.HOUR_OF_DAY))
        assertEquals(0, next.get(Calendar.MINUTE))
        assertTrue(job().nextScheduleTimeMillis > System.currentTimeMillis())
    }

    @Test fun `turning the last folder off cancels it`() {
        graph.autoTidy.setOn("Nowhere", on = true)
        graph.autoTidy.setOn("Nowhere", on = false)
        assertEquals(WorkInfo.State.CANCELLED, job().state)
    }
}
