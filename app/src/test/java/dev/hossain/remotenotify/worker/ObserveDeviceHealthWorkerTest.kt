package dev.hossain.remotenotify.worker

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.ProgressUpdater
import androidx.work.WorkerParameters
import com.google.common.util.concurrent.Futures
import dev.hossain.remotenotify.analytics.Analytics
import dev.hossain.remotenotify.data.RemoteAlertRepository
import dev.hossain.remotenotify.model.AlertCheckLog
import dev.hossain.remotenotify.model.AlertDeliveryStatus
import dev.hossain.remotenotify.model.AlertMode
import dev.hossain.remotenotify.model.AlertType
import dev.hossain.remotenotify.model.RemoteAlert
import dev.hossain.remotenotify.monitor.BatteryMonitor
import dev.hossain.remotenotify.monitor.StorageMonitor
import dev.hossain.remotenotify.notifier.NotificationSender
import dev.hossain.remotenotify.notifier.NotifierType
import io.mockk.MockKAnnotations
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.impl.annotations.MockK
import io.mockk.just
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import timber.log.Timber

@RunWith(RobolectricTestRunner::class)
class ObserveDeviceHealthWorkerTest {
    @MockK
    private lateinit var workerParameters: WorkerParameters

    @MockK
    private lateinit var batteryMonitor: BatteryMonitor

    @MockK
    private lateinit var storageMonitor: StorageMonitor

    @MockK
    private lateinit var repository: RemoteAlertRepository

    @MockK
    private lateinit var notificationSender: NotificationSender

    @MockK
    private lateinit var analytics: Analytics

    private lateinit var worker: ObserveDeviceHealthWorker
    private lateinit var context: Context

    @Before
    fun setUp() {
        MockKAnnotations.init(this)
        context = ApplicationProvider.getApplicationContext()

        // Plant a no-op Timber tree to prevent FirebaseCrashlytics errors
        Timber.uprootAll()
        Timber.plant(
            object : Timber.Tree() {
                override fun log(
                    priority: Int,
                    tag: String?,
                    message: String,
                    t: Throwable?,
                ) = Unit
            },
        )

        // Configure default behavior for notification sender
        coEvery { notificationSender.hasValidConfig() } returns true
        every { notificationSender.notifierType } returns NotifierType.EMAIL
        coEvery { notificationSender.sendNotification(any()) } returns true

        // Mock analytics methods
        coEvery { analytics.logWorkerJob(any(), any()) } just Runs
        coEvery { analytics.logWorkSuccess() } just Runs
        coEvery { analytics.logWorkFailed(any(), any()) } just Runs
        coEvery { analytics.logAlertSent(any(), any()) } just Runs
        coEvery { repository.insertAlertCheckLog(any(), any(), any(), any(), any()) } just Runs

        // Add this to suppress errors from worker params
        every { workerParameters.runAttemptCount } returns 0
        every { workerParameters.taskExecutor } returns mockk()
        every { workerParameters.id } returns java.util.UUID.randomUUID()
        every { workerParameters.tags } returns setOf()
        every { workerParameters.progressUpdater } returns
            ProgressUpdater { _, _, _ ->
                Futures.immediateFuture(null)
            }

        worker =
            ObserveDeviceHealthWorker(
                context = context,
                workerParams = workerParameters,
                batteryMonitor = batteryMonitor,
                storageMonitor = storageMonitor,
                repository = repository,
                notifiers = setOf(notificationSender),
                analytics = analytics,
            )
    }

    @After
    fun tearDown() {
        // Remove all trees to clean up after test
        Timber.uprootAll()
    }

    @Test
    fun `doWork returns success when no alerts exist`() =
        runTest {
            // Given
            coEvery { repository.getAllRemoteAlert() } returns emptyList()
            every { batteryMonitor.getBatteryLevel() } returns 80
            every { storageMonitor.getAvailableStorageInGB() } returns 20L

            // When
            val result = worker.doWork()

            // Then
            assertEquals(ListenableWorker.Result.success(), result)
            coVerify(exactly = 0) { notificationSender.sendNotification(any()) }
            coVerify(exactly = 0) { repository.insertAlertCheckLog(any(), any(), any(), any(), any()) }
        }

    @Test
    fun `doWork logs battery check but doesn't notify when threshold not met`() =
        runTest {
            // Given
            val batteryAlert =
                RemoteAlert.BatteryAlert(
                    alertId = 1L,
                    batteryPercentage = 20,
                )

            coEvery { repository.getAllRemoteAlert() } returns listOf(batteryAlert)
            every { batteryMonitor.getBatteryLevel() } returns 50 // Battery level above threshold
            every { storageMonitor.getAvailableStorageInGB() } returns 20L
            coEvery { repository.getLatestSuccessfulCheckForAlertAndNotifier(1L, NotifierType.EMAIL) } returns flowOf(null)

            // When
            val result = worker.doWork()

            // Then
            assertEquals(ListenableWorker.Result.success(), result)
            coVerify(exactly = 0) { notificationSender.sendNotification(any()) }
            coVerify(exactly = 1) { repository.insertAlertCheckLog(1L, AlertType.BATTERY, 50, AlertDeliveryStatus.NOT_TRIGGERED, null) }
        }

    @Test
    fun `doWork sends battery notification when below threshold`() =
        runTest {
            // Given
            val batteryAlert =
                RemoteAlert.BatteryAlert(
                    alertId = 1L,
                    batteryPercentage = 20,
                )

            coEvery { repository.getAllRemoteAlert() } returns listOf(batteryAlert)
            every { batteryMonitor.getBatteryLevel() } returns 15 // Battery level below threshold
            every { storageMonitor.getAvailableStorageInGB() } returns 20L
            coEvery { repository.getLatestSuccessfulCheckForAlertAndNotifier(1L, NotifierType.EMAIL) } returns flowOf(null)

            // When
            val result = worker.doWork()

            // Then
            val triggeredAlert = batteryAlert.copy(currentBatteryLevel = 15)
            assertEquals(ListenableWorker.Result.success(), result)
            coVerify { notificationSender.sendNotification(triggeredAlert) }
            coVerify { repository.insertAlertCheckLog(1L, AlertType.BATTERY, 15, AlertDeliveryStatus.SENT, NotifierType.EMAIL) }
        }

    @Test
    fun `doWork sends periodic battery status when threshold is not met`() =
        runTest {
            // Given
            every { notificationSender.notifierType } returns NotifierType.TELEGRAM
            val batteryAlert =
                RemoteAlert.BatteryAlert(
                    alertId = 1L,
                    batteryPercentage = 20,
                    alertMode = AlertMode.PERIODIC,
                )

            coEvery { repository.getAllRemoteAlert() } returns listOf(batteryAlert)
            every { batteryMonitor.getBatteryLevel() } returns 80
            every { storageMonitor.getAvailableStorageInGB() } returns 20L

            // When
            val result = worker.doWork()

            // Then
            val statusAlert = batteryAlert.copy(currentBatteryLevel = 80)
            assertEquals(ListenableWorker.Result.success(), result)
            coVerify { notificationSender.sendNotification(statusAlert) }
            coVerify(exactly = 0) { repository.getLatestSuccessfulCheckForAlertAndNotifier(any(), any()) }
            coVerify { repository.insertAlertCheckLog(1L, AlertType.BATTERY, 80, AlertDeliveryStatus.SENT, NotifierType.TELEGRAM) }
        }

    @Test
    fun `doWork skips email notification when alert mode is periodic`() =
        runTest {
            // Given
            every { notificationSender.notifierType } returns NotifierType.EMAIL
            val batteryAlert =
                RemoteAlert.BatteryAlert(
                    alertId = 1L,
                    batteryPercentage = 20,
                    alertMode = AlertMode.PERIODIC,
                )

            coEvery { repository.getAllRemoteAlert() } returns listOf(batteryAlert)
            every { batteryMonitor.getBatteryLevel() } returns 80
            every { storageMonitor.getAvailableStorageInGB() } returns 20L

            // When
            val result = worker.doWork()

            // Then
            assertEquals(ListenableWorker.Result.success(), result)
            coVerify(exactly = 0) { notificationSender.sendNotification(any()) }
            coVerify { repository.insertAlertCheckLog(1L, AlertType.BATTERY, 80, AlertDeliveryStatus.SKIPPED, NotifierType.EMAIL) }
        }

    @Test
    fun `doWork skips threshold alert when recent sent log exists`() =
        runTest {
            // Given
            val batteryAlert =
                RemoteAlert.BatteryAlert(
                    alertId = 1L,
                    batteryPercentage = 20,
                )
            val recentSentLog =
                AlertCheckLog(
                    id = 1L,
                    checkedOn = System.currentTimeMillis() - (2 * 60 * 60 * 1000),
                    alertType = AlertType.BATTERY,
                    isAlertSent = true,
                    notifierType = NotifierType.EMAIL,
                    stateValue = 15,
                    configId = 1L,
                    configBatteryPercentage = 20,
                    configStorageMinSpaceGb = 0,
                    configCreatedOn = System.currentTimeMillis(),
                )

            coEvery { repository.getAllRemoteAlert() } returns listOf(batteryAlert)
            every { batteryMonitor.getBatteryLevel() } returns 15
            every { storageMonitor.getAvailableStorageInGB() } returns 20L
            coEvery { repository.getLatestSuccessfulCheckForAlertAndNotifier(1L, NotifierType.EMAIL) } returns flowOf(recentSentLog)

            // When
            val result = worker.doWork()

            // Then
            assertEquals(ListenableWorker.Result.success(), result)
            coVerify(exactly = 0) { notificationSender.sendNotification(any()) }
            coVerify(exactly = 0) { repository.insertAlertCheckLog(any(), any(), any(), any(), any()) }
        }

    @Test
    fun `doWork skips notifier with recent successful send but retries other notifier`() =
        runTest {
            // Given
            val sentNotifier = mockk<NotificationSender>()
            val retryNotifier = mockk<NotificationSender>()
            every { sentNotifier.notifierType } returns NotifierType.TELEGRAM
            every { retryNotifier.notifierType } returns NotifierType.EMAIL
            coEvery { sentNotifier.hasValidConfig() } returns true
            coEvery { retryNotifier.hasValidConfig() } returns true
            coEvery { sentNotifier.sendNotification(any()) } returns true
            coEvery { retryNotifier.sendNotification(any()) } returns true

            val batteryAlert =
                RemoteAlert.BatteryAlert(
                    alertId = 1L,
                    batteryPercentage = 20,
                )
            val recentSentLog =
                AlertCheckLog(
                    id = 2L,
                    checkedOn = System.currentTimeMillis() - (2 * 60 * 60 * 1000),
                    alertType = AlertType.BATTERY,
                    isAlertSent = true,
                    notifierType = NotifierType.TELEGRAM,
                    stateValue = 15,
                    configId = 1L,
                    configBatteryPercentage = 20,
                    configStorageMinSpaceGb = 0,
                    configCreatedOn = System.currentTimeMillis(),
                )

            val notifierWorker =
                ObserveDeviceHealthWorker(
                    context = context,
                    workerParams = workerParameters,
                    batteryMonitor = batteryMonitor,
                    storageMonitor = storageMonitor,
                    repository = repository,
                    notifiers = setOf(sentNotifier, retryNotifier),
                    analytics = analytics,
                )

            coEvery { repository.getAllRemoteAlert() } returns listOf(batteryAlert)
            every { batteryMonitor.getBatteryLevel() } returns 15
            every { storageMonitor.getAvailableStorageInGB() } returns 20L
            coEvery { repository.getLatestSuccessfulCheckForAlertAndNotifier(1L, NotifierType.TELEGRAM) } returns flowOf(recentSentLog)
            coEvery { repository.getLatestSuccessfulCheckForAlertAndNotifier(1L, NotifierType.EMAIL) } returns flowOf(null)

            // When
            val result = notifierWorker.doWork()

            // Then
            assertEquals(ListenableWorker.Result.success(), result)
            coVerify(exactly = 0) { sentNotifier.sendNotification(any()) }
            coVerify { retryNotifier.sendNotification(batteryAlert.copy(currentBatteryLevel = 15)) }
            coVerify {
                repository.insertAlertCheckLog(
                    1L,
                    AlertType.BATTERY,
                    15,
                    AlertDeliveryStatus.SENT,
                    NotifierType.EMAIL,
                )
            }
        }

    @Test
    fun `doWork continues notifying remaining senders after one sender fails`() =
        runTest {
            // Given
            val failingSender = mockk<NotificationSender>()
            val successfulSender = mockk<NotificationSender>()
            val batteryAlert =
                RemoteAlert.BatteryAlert(
                    alertId = 1L,
                    batteryPercentage = 20,
                )

            every { failingSender.notifierType } returns NotifierType.TELEGRAM
            every { successfulSender.notifierType } returns NotifierType.WEBHOOK_REST_API
            coEvery { failingSender.hasValidConfig() } returns true
            coEvery { successfulSender.hasValidConfig() } returns true
            coEvery { failingSender.sendNotification(any()) } throws IllegalStateException("boom")
            coEvery { successfulSender.sendNotification(any()) } returns true

            val multiSenderWorker =
                ObserveDeviceHealthWorker(
                    context = context,
                    workerParams = workerParameters,
                    batteryMonitor = batteryMonitor,
                    storageMonitor = storageMonitor,
                    repository = repository,
                    notifiers = setOf(failingSender, successfulSender),
                    analytics = analytics,
                )

            coEvery { repository.getAllRemoteAlert() } returns listOf(batteryAlert)
            every { batteryMonitor.getBatteryLevel() } returns 15
            every { storageMonitor.getAvailableStorageInGB() } returns 20L
            coEvery { repository.getLatestSuccessfulCheckForAlertAndNotifier(any(), any()) } returns flowOf(null)

            // When
            val result = multiSenderWorker.doWork()

            // Then
            assertEquals(ListenableWorker.Result.success(), result)
            coVerify { failingSender.sendNotification(batteryAlert.copy(currentBatteryLevel = 15)) }
            coVerify { successfulSender.sendNotification(batteryAlert.copy(currentBatteryLevel = 15)) }
            coVerify { analytics.logWorkFailed(NotifierType.TELEGRAM, any()) }
            coVerify { repository.insertAlertCheckLog(1L, AlertType.BATTERY, 15, AlertDeliveryStatus.FAILED, NotifierType.TELEGRAM) }
            coVerify { repository.insertAlertCheckLog(1L, AlertType.BATTERY, 15, AlertDeliveryStatus.SENT, NotifierType.WEBHOOK_REST_API) }
        }

    @Test
    fun `doWork logs storage check but doesn't notify when threshold not met`() =
        runTest {
            // Given
            val storageAlert =
                RemoteAlert.StorageAlert(
                    alertId = 2L,
                    storageMinSpaceGb = 5,
                )

            coEvery { repository.getAllRemoteAlert() } returns listOf(storageAlert)
            every { batteryMonitor.getBatteryLevel() } returns 80
            every { storageMonitor.getAvailableStorageInGB() } returns 10L // above threshold
            coEvery { repository.getLatestSuccessfulCheckForAlertAndNotifier(2L, NotifierType.EMAIL) } returns flowOf(null)

            // When
            val result = worker.doWork()

            // Then
            assertEquals(ListenableWorker.Result.success(), result)
            coVerify(exactly = 0) { notificationSender.sendNotification(any()) }
            coVerify(exactly = 1) { repository.insertAlertCheckLog(2L, AlertType.STORAGE, 10, AlertDeliveryStatus.NOT_TRIGGERED, null) }
        }

    @Test
    fun `doWork sends storage notification when below threshold`() =
        runTest {
            // Given
            val storageAlert =
                RemoteAlert.StorageAlert(
                    alertId = 2L,
                    storageMinSpaceGb = 10,
                )

            coEvery { repository.getAllRemoteAlert() } returns listOf(storageAlert)
            every { batteryMonitor.getBatteryLevel() } returns 80
            every { storageMonitor.getAvailableStorageInGB() } returns 8L // below threshold
            coEvery { repository.getLatestSuccessfulCheckForAlertAndNotifier(2L, NotifierType.EMAIL) } returns flowOf(null)

            // When
            val result = worker.doWork()

            // Then
            val triggeredAlert = storageAlert.copy(currentStorageGb = 8.0)
            assertEquals(ListenableWorker.Result.success(), result)
            coVerify { notificationSender.sendNotification(triggeredAlert) }
            coVerify {
                repository.insertAlertCheckLog(
                    alertId = 2L,
                    alertType = AlertType.STORAGE,
                    alertStateValue = 8,
                    deliveryStatus = AlertDeliveryStatus.SENT,
                    notifierType = NotifierType.EMAIL,
                )
            }
        }

    @Test
    fun `doWork sends periodic storage status when threshold is not met`() =
        runTest {
            // Given
            every { notificationSender.notifierType } returns NotifierType.TELEGRAM
            val storageAlert =
                RemoteAlert.StorageAlert(
                    alertId = 2L,
                    storageMinSpaceGb = 10,
                    alertMode = AlertMode.PERIODIC,
                )

            coEvery { repository.getAllRemoteAlert() } returns listOf(storageAlert)
            every { batteryMonitor.getBatteryLevel() } returns 80
            every { storageMonitor.getAvailableStorageInGB() } returns 42L

            // When
            val result = worker.doWork()

            // Then
            val statusAlert = storageAlert.copy(currentStorageGb = 42.0)
            assertEquals(ListenableWorker.Result.success(), result)
            coVerify { notificationSender.sendNotification(statusAlert) }
            coVerify(exactly = 0) { repository.getLatestSuccessfulCheckForAlertAndNotifier(any(), any()) }
            coVerify { repository.insertAlertCheckLog(2L, AlertType.STORAGE, 42, AlertDeliveryStatus.SENT, NotifierType.TELEGRAM) }
        }

    @Test
    fun `doWork doesn't notify when alert was sent within 24 hours`() =
        runTest {
            // Given
            val batteryAlert =
                RemoteAlert.BatteryAlert(
                    alertId = 1L,
                    batteryPercentage = 20,
                )

            val currentTime = System.currentTimeMillis()
            val alertLog =
                AlertCheckLog(
                    id = 3L,
                    checkedOn = currentTime - (20 * 60 * 60 * 1000), // 20 hours ago (less than 24)
                    alertType = AlertType.BATTERY,
                    isAlertSent = true,
                    notifierType = NotifierType.EMAIL,
                    stateValue = 15,
                    configId = 1L,
                    configBatteryPercentage = 20,
                    configStorageMinSpaceGb = 0,
                    configCreatedOn = currentTime - (30 * 24 * 60 * 60 * 1000), // 30 days ago
                )

            coEvery { repository.getAllRemoteAlert() } returns listOf(batteryAlert)
            every { batteryMonitor.getBatteryLevel() } returns 15 // Below threshold
            every { storageMonitor.getAvailableStorageInGB() } returns 20L
            coEvery { repository.getLatestSuccessfulCheckForAlertAndNotifier(1L, NotifierType.EMAIL) } returns flowOf(alertLog)

            // When
            val result = worker.doWork()

            // Then
            assertEquals(ListenableWorker.Result.success(), result)
            coVerify(exactly = 0) { notificationSender.sendNotification(any()) }
            coVerify(exactly = 0) { repository.insertAlertCheckLog(any(), any(), any(), any(), any()) }
        }

    @Test
    fun `doWork notifies when alert was sent more than 24 hours ago`() =
        runTest {
            // Given
            val batteryAlert =
                RemoteAlert.BatteryAlert(
                    alertId = 1L,
                    batteryPercentage = 20,
                )

            val currentTime = System.currentTimeMillis()
            val alertLog =
                AlertCheckLog(
                    id = 4L,
                    checkedOn = currentTime - (25 * 60 * 60 * 1000), // 25 hours ago (more than 24)
                    alertType = AlertType.BATTERY,
                    isAlertSent = true,
                    notifierType = NotifierType.EMAIL,
                    stateValue = 15,
                    configId = 1L,
                    configBatteryPercentage = 20,
                    configStorageMinSpaceGb = 0,
                    configCreatedOn = currentTime - (30 * 24 * 60 * 60 * 1000), // 30 days ago
                )

            coEvery { repository.getAllRemoteAlert() } returns listOf(batteryAlert)
            every { batteryMonitor.getBatteryLevel() } returns 15 // Below threshold
            every { storageMonitor.getAvailableStorageInGB() } returns 20L
            coEvery { repository.getLatestSuccessfulCheckForAlertAndNotifier(1L, NotifierType.EMAIL) } returns flowOf(alertLog)

            // When
            val result = worker.doWork()

            // Then
            val triggeredAlert = batteryAlert.copy(currentBatteryLevel = 15)
            assertEquals(ListenableWorker.Result.success(), result)
            coVerify { notificationSender.sendNotification(triggeredAlert) }
            coVerify { repository.insertAlertCheckLog(1L, AlertType.BATTERY, 15, AlertDeliveryStatus.SENT, NotifierType.EMAIL) }
        }

    @Test
    fun `doWork returns failure when exception occurs`() =
        runTest {
            // Given
            coEvery { repository.getAllRemoteAlert() } throws RuntimeException("Test exception")

            // When
            val result = worker.doWork()

            // Then
            assertEquals(ListenableWorker.Result.failure(), result)
        }

    @Test
    fun `doWork logs worker job started`() =
        runTest {
            // Given
            coEvery { repository.getAllRemoteAlert() } returns emptyList()
            every { batteryMonitor.getBatteryLevel() } returns 80
            every { storageMonitor.getAvailableStorageInGB() } returns 20L

            // When
            worker.doWork()

            // Then
            coVerify { analytics.logWorkerJob(any(), 0L) }
        }

    @Test
    fun `doWork logs work success on successful completion`() =
        runTest {
            // Given
            coEvery { repository.getAllRemoteAlert() } returns emptyList()
            every { batteryMonitor.getBatteryLevel() } returns 80
            every { storageMonitor.getAvailableStorageInGB() } returns 20L

            // When
            worker.doWork()

            // Then
            coVerify { analytics.logWorkSuccess() }
        }

    @Test
    fun `doWork logs work failed when exception occurs`() =
        runTest {
            // Given
            coEvery { repository.getAllRemoteAlert() } throws RuntimeException("Test exception")

            // When
            worker.doWork()

            // Then
            coVerify { analytics.logWorkFailed(null, any()) }
        }

    @Test
    fun `sendNotification logs alert sent when notification successful`() =
        runTest {
            // Given
            val batteryAlert =
                RemoteAlert.BatteryAlert(
                    alertId = 1L,
                    batteryPercentage = 20,
                )

            // Create a mock notifier that will return success
            val mockNotifier =
                mockk<NotificationSender> {
                    every { notifierType } returns NotifierType.EMAIL
                    coEvery { hasValidConfig() } returns true
                    coEvery { sendNotification(any()) } returns true // Ensure it returns success
                }

            worker =
                ObserveDeviceHealthWorker(
                    context = context,
                    workerParams = workerParameters,
                    batteryMonitor = batteryMonitor,
                    storageMonitor = storageMonitor,
                    repository = repository,
                    notifiers = setOf(mockNotifier),
                    analytics = analytics,
                )

            coEvery { repository.getAllRemoteAlert() } returns listOf(batteryAlert)
            every { batteryMonitor.getBatteryLevel() } returns 15 // Below threshold
            every { storageMonitor.getAvailableStorageInGB() } returns 20L
            coEvery { repository.getLatestSuccessfulCheckForAlertAndNotifier(1L, NotifierType.EMAIL) } returns flowOf(null)

            // Mock the saveAlertCheckLog method since it's referenced in the success path
            coEvery { repository.insertAlertCheckLog(any(), any(), any(), any(), any()) } returns Unit

            // When
            worker.doWork()

            // Then
            coVerify { analytics.logAlertSent(AlertType.BATTERY, NotifierType.EMAIL) }
        }

    @Test
    fun `sendNotification records failed log and logs work failed when notification throws`() =
        runTest {
            // Given
            val batteryAlert =
                RemoteAlert.BatteryAlert(
                    alertId = 1L,
                    batteryPercentage = 20,
                )

            coEvery { repository.getAllRemoteAlert() } returns listOf(batteryAlert)
            every { batteryMonitor.getBatteryLevel() } returns 15 // Below threshold
            every { storageMonitor.getAvailableStorageInGB() } returns 20L
            coEvery { repository.getLatestSuccessfulCheckForAlertAndNotifier(1L, NotifierType.EMAIL) } returns flowOf(null)

            // Make the notification fail
            val exception = RuntimeException("Notification failed")
            coEvery { notificationSender.sendNotification(any()) } throws exception

            // When
            worker.doWork()

            // Then
            coVerify { repository.insertAlertCheckLog(1L, AlertType.BATTERY, 15, AlertDeliveryStatus.FAILED, NotifierType.EMAIL) }
            coVerify { analytics.logWorkFailed(NotifierType.EMAIL, exception) }
            coVerify(exactly = 0) { analytics.logAlertSent(any(), any()) }
        }

    @Test
    fun `sendNotification records failed log and skips alert sent analytics when sender returns false`() =
        runTest {
            // Given
            val batteryAlert =
                RemoteAlert.BatteryAlert(
                    alertId = 1L,
                    batteryPercentage = 20,
                )

            coEvery { repository.getAllRemoteAlert() } returns listOf(batteryAlert)
            every { batteryMonitor.getBatteryLevel() } returns 15 // Below threshold
            every { storageMonitor.getAvailableStorageInGB() } returns 20L
            coEvery { repository.getLatestSuccessfulCheckForAlertAndNotifier(1L, NotifierType.EMAIL) } returns flowOf(null)

            // Sender reports failure without throwing (e.g. HTTP 4xx/5xx response)
            coEvery { notificationSender.sendNotification(any()) } returns false

            // When
            val result = worker.doWork()

            // Then
            assertEquals(ListenableWorker.Result.success(), result)
            coVerify { repository.insertAlertCheckLog(1L, AlertType.BATTERY, 15, AlertDeliveryStatus.FAILED, NotifierType.EMAIL) }
            coVerify { analytics.logWorkFailed(NotifierType.EMAIL, null) }
            coVerify(exactly = 0) { analytics.logAlertSent(any(), any()) }
        }

    @Test
    fun `doWork logs correct alert count in analytics`() =
        runTest {
            // Given
            val batteryAlert =
                RemoteAlert.BatteryAlert(
                    alertId = 1L,
                    batteryPercentage = 20,
                )
            val storageAlert =
                RemoteAlert.StorageAlert(
                    alertId = 2L,
                    storageMinSpaceGb = 10,
                )

            coEvery { repository.getAllRemoteAlert() } returns listOf(batteryAlert, storageAlert)
            every { batteryMonitor.getBatteryLevel() } returns 80
            every { storageMonitor.getAvailableStorageInGB() } returns 20L
            coEvery { repository.getLatestSuccessfulCheckForAlertAndNotifier(any(), any()) } returns flowOf(null)

            // When
            worker.doWork()

            // Then
            coVerify { analytics.logWorkerJob(any(), 2L) }
        }
}
