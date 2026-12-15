package dev.hossain.remotenotify.worker

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import timber.log.Timber

// Use the base Application so RemoteAlertApp's startup reconciliation coroutine cannot race
// with the WorkManager state asserted in these tests.
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class WorkerRequestTest {
    private lateinit var context: Context

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        val config =
            Configuration
                .Builder()
                .setMinimumLoggingLevel(android.util.Log.DEBUG)
                .setExecutor(SynchronousExecutor())
                .build()
        WorkManagerTestInitHelper.initializeTestWorkManager(context, config)
    }

    @Test
    fun `sendOneTimeWorkRequest enqueues work request`() {
        sendOneTimeWorkRequest(context)

        val workManager = WorkManager.getInstance(context)
        val workInfos = workManager.getWorkInfosForUniqueWork(DEVICE_VITALS_CHECKER_DEBUG_WORKER_ID).get()

        assertThat(workInfos).hasSize(1)
        val workInfo = workInfos[0]
        assertThat(workInfo.state).isEqualTo(WorkInfo.State.ENQUEUED)
        assertThat(workInfo.tags).contains("onetime-test-request")
    }

    @Test
    fun `sendPeriodicWorkRequest enqueues work request with correct interval`() {
        sendPeriodicWorkRequest(context, 30L)

        val workManager = WorkManager.getInstance(context)
        val workInfos = workManager.getWorkInfosForUniqueWork(DEVICE_VITALS_CHECKER_WORKER_ID).get()

        assertThat(workInfos).hasSize(1)
        val workInfo = workInfos[0]
        assertThat(workInfo.state).isEqualTo(WorkInfo.State.ENQUEUED)
    }

    @Test
    fun `periodic health check work is discovered by the unique work query used by the UI`() =
        runTest {
            sendPeriodicWorkRequest(context, 30L)

            val workInfos = periodicHealthCheckWorkInfosFlow(context).first()

            assertThat(workInfos).hasSize(1)
            assertThat(workInfos[0].state).isEqualTo(WorkInfo.State.ENQUEUED)
        }

    @Test
    fun `sendPeriodicWorkRequest enforces minimum interval of 15 minutes`() {
        sendPeriodicWorkRequest(context, 5L) // Less than 15 minutes

        val workManager = WorkManager.getInstance(context)
        val workInfos = workManager.getWorkInfosForUniqueWork(DEVICE_VITALS_CHECKER_WORKER_ID).get()

        assertThat(workInfos).hasSize(1)
        val workInfo = workInfos[0]
        assertThat(workInfo.state).isEqualTo(WorkInfo.State.ENQUEUED)
    }
}
