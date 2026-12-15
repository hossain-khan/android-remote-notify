package dev.hossain.remotenotify.worker

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.google.common.truth.Truth.assertThat
import dev.hossain.remotenotify.data.AppPreferencesDataStore
import dev.hossain.remotenotify.notifier.NotificationSender
import dev.hossain.remotenotify.notifier.NotifierType
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AlertMonitoringSchedulerTest {
    private lateinit var context: Context
    private val appPreferencesDataStore = mockk<AppPreferencesDataStore>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        val config =
            Configuration
                .Builder()
                .setMinimumLoggingLevel(android.util.Log.DEBUG)
                .setExecutor(SynchronousExecutor())
                .build()
        WorkManagerTestInitHelper.initializeTestWorkManager(context, config)
        every { appPreferencesDataStore.workerIntervalFlow } returns flowOf(30L)
    }

    @Test
    fun `ensureScheduled schedules periodic work when a valid notifier exists`() =
        runTest {
            val scheduler =
                AlertMonitoringScheduler(
                    context = context,
                    appPreferencesDataStore = appPreferencesDataStore,
                    notifiers = setOf(notifier(NotifierType.EMAIL, valid = true)),
                )

            val scheduled = scheduler.ensureScheduled()

            assertThat(scheduled).isTrue()
            val workInfos = periodicWorkInfos()
            assertThat(workInfos).hasSize(1)
            assertThat(workInfos[0].state).isEqualTo(WorkInfo.State.ENQUEUED)
        }

    @Test
    fun `ensureScheduled schedules periodic work even with the default interval`() =
        runTest {
            // Regression: the default interval used to be filtered out and never scheduled work.
            every { appPreferencesDataStore.workerIntervalFlow } returns flowOf(DEFAULT_PERIODIC_INTERVAL_MINUTES)
            val scheduler =
                AlertMonitoringScheduler(
                    context = context,
                    appPreferencesDataStore = appPreferencesDataStore,
                    notifiers = setOf(notifier(NotifierType.TELEGRAM, valid = true)),
                )

            val scheduled = scheduler.ensureScheduled()

            assertThat(scheduled).isTrue()
            val workInfos = periodicWorkInfos()
            assertThat(workInfos).hasSize(1)
            assertThat(workInfos[0].state).isEqualTo(WorkInfo.State.ENQUEUED)
        }

    @Test
    fun `ensureScheduled cancels existing work when no notifier is valid`() =
        runTest {
            sendPeriodicWorkRequest(context, 60L)
            assertThat(periodicWorkInfos().single().state).isEqualTo(WorkInfo.State.ENQUEUED)

            val scheduler =
                AlertMonitoringScheduler(
                    context = context,
                    appPreferencesDataStore = appPreferencesDataStore,
                    notifiers = setOf(notifier(NotifierType.EMAIL, valid = false)),
                )

            val scheduled = scheduler.ensureScheduled()

            assertThat(scheduled).isFalse()
            assertThat(periodicWorkInfos().none { it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.RUNNING })
                .isTrue()
        }

    @Test
    fun `ensureScheduled cancels existing work when no notifiers are registered`() =
        runTest {
            sendPeriodicWorkRequest(context, 60L)

            val scheduler =
                AlertMonitoringScheduler(
                    context = context,
                    appPreferencesDataStore = appPreferencesDataStore,
                    notifiers = emptySet(),
                )

            val scheduled = scheduler.ensureScheduled()

            assertThat(scheduled).isFalse()
            assertThat(periodicWorkInfos().none { it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.RUNNING })
                .isTrue()
        }

    @Test
    fun `ensureScheduled schedules when at least one of multiple notifiers is valid`() =
        runTest {
            val scheduler =
                AlertMonitoringScheduler(
                    context = context,
                    appPreferencesDataStore = appPreferencesDataStore,
                    notifiers =
                        setOf(
                            notifier(NotifierType.EMAIL, valid = false),
                            notifier(NotifierType.TELEGRAM, valid = true),
                        ),
                )

            val scheduled = scheduler.ensureScheduled()

            assertThat(scheduled).isTrue()
            val workInfos = periodicWorkInfos()
            assertThat(workInfos).hasSize(1)
            assertThat(workInfos[0].state).isEqualTo(WorkInfo.State.ENQUEUED)
        }

    @Test
    fun `ensureScheduled is idempotent and keeps a single unique work item`() =
        runTest {
            val scheduler =
                AlertMonitoringScheduler(
                    context = context,
                    appPreferencesDataStore = appPreferencesDataStore,
                    notifiers = setOf(notifier(NotifierType.WEBHOOK_REST_API, valid = true)),
                )

            assertThat(scheduler.ensureScheduled()).isTrue()
            assertThat(scheduler.ensureScheduled()).isTrue()

            val workInfos = periodicWorkInfos()
            assertThat(workInfos).hasSize(1)
            assertThat(workInfos[0].state).isEqualTo(WorkInfo.State.ENQUEUED)
        }

    private fun notifier(
        type: NotifierType,
        valid: Boolean,
    ): NotificationSender =
        mockk {
            every { notifierType } returns type
            coEvery { hasValidConfig() } returns valid
        }

    private fun periodicWorkInfos(): List<WorkInfo> =
        WorkManager
            .getInstance(context)
            .getWorkInfosForUniqueWork(DEVICE_VITALS_CHECKER_WORKER_ID)
            .get()
}
