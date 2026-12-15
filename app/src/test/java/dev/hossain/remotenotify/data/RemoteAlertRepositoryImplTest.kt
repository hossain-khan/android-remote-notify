package dev.hossain.remotenotify.data

import com.google.common.truth.Truth.assertThat
import dev.hossain.remotenotify.db.AlertCheckLogDao
import dev.hossain.remotenotify.db.AlertCheckLogEntity
import dev.hossain.remotenotify.db.AlertConfigDao
import dev.hossain.remotenotify.db.AlertConfigEntity
import dev.hossain.remotenotify.model.AlertDeliveryStatus
import dev.hossain.remotenotify.model.AlertType
import dev.hossain.remotenotify.model.RemoteAlert
import dev.hossain.remotenotify.notifier.NotifierType
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test

class RemoteAlertRepositoryImplTest {
    // System under test
    private lateinit var repository: RemoteAlertRepositoryImpl

    // Mock dependencies
    private val mockAlertConfigDao = mockk<AlertConfigDao>(relaxed = true)
    private val mockAlertCheckLogDao = mockk<AlertCheckLogDao>(relaxed = true)

    @Before
    fun setup() {
        repository =
            RemoteAlertRepositoryImpl(
                alertConfigDao = mockAlertConfigDao,
                alertCheckLogDao = mockAlertCheckLogDao,
            )
    }

    @Test
    fun `saveRemoteAlert should call dao insert with correct entity`() =
        runTest {
            // Given
            val testAlert =
                RemoteAlert.BatteryAlert(
                    alertId = 1L,
                    batteryPercentage = 15,
                )

            // When
            repository.saveRemoteAlert(testAlert)

            // Then
            coVerify {
                mockAlertConfigDao.insert(any<AlertConfigEntity>())
            }
        }

    @Test
    fun `updateRemoteAlert should call dao update with correct entity`() =
        runTest {
            // Given
            val testAlert =
                RemoteAlert.BatteryAlert(
                    alertId = 1L,
                    batteryPercentage = 25,
                )
            val capturedSlot = slot<AlertConfigEntity>()
            coEvery { mockAlertConfigDao.update(capture(capturedSlot)) } returns 1

            // When
            val result = repository.updateRemoteAlert(testAlert)

            // Then
            coVerify {
                mockAlertConfigDao.update(any<AlertConfigEntity>())
            }
            assertThat(capturedSlot.captured.id).isEqualTo(1L)
            assertThat(capturedSlot.captured.batteryPercentage).isEqualTo(25)
            assertThat(capturedSlot.captured.type).isEqualTo(AlertType.BATTERY)
            assertThat(result).isEqualTo(1)
        }

    @Test
    fun `updateRemoteAlert should return zero when alert not found`() =
        runTest {
            // Given
            val testAlert =
                RemoteAlert.BatteryAlert(
                    alertId = 999L,
                    batteryPercentage = 25,
                )
            coEvery { mockAlertConfigDao.update(any()) } returns 0

            // When
            val result = repository.updateRemoteAlert(testAlert)

            // Then
            assertThat(result).isEqualTo(0)
        }

    @Test
    fun `insertAlertCheckLog should persist delivery status and derive triggered flag`() =
        runTest {
            // Given
            val capturedSlot = slot<AlertCheckLogEntity>()
            coEvery { mockAlertCheckLogDao.insert(capture(capturedSlot)) } just Runs

            // When
            repository.insertAlertCheckLog(
                alertId = 1L,
                alertType = AlertType.BATTERY,
                alertStateValue = 15,
                deliveryStatus = AlertDeliveryStatus.FAILED,
                notifierType = NotifierType.EMAIL,
            )

            // Then
            assertThat(capturedSlot.captured.alertTriggered).isFalse()
            assertThat(capturedSlot.captured.deliveryStatus).isEqualTo(AlertDeliveryStatus.FAILED)
            assertThat(capturedSlot.captured.notifierType).isEqualTo(NotifierType.EMAIL)
        }

    @Test
    fun `insertAlertCheckLog should mark triggered flag true only for sent status`() =
        runTest {
            // Given
            val capturedSlot = slot<AlertCheckLogEntity>()
            coEvery { mockAlertCheckLogDao.insert(capture(capturedSlot)) } just Runs

            // When
            repository.insertAlertCheckLog(
                alertId = 1L,
                alertType = AlertType.BATTERY,
                alertStateValue = 15,
                deliveryStatus = AlertDeliveryStatus.SENT,
                notifierType = NotifierType.EMAIL,
            )

            // Then
            assertThat(capturedSlot.captured.alertTriggered).isTrue()
            assertThat(capturedSlot.captured.deliveryStatus).isEqualTo(AlertDeliveryStatus.SENT)
        }

    @Test
    fun `clearAlertCheckLogs deletes all logs through dao`() =
        runTest {
            coEvery { mockAlertCheckLogDao.deleteAllCheckLogs() } just Runs

            repository.clearAlertCheckLogs()

            coVerify(exactly = 1) { mockAlertCheckLogDao.deleteAllCheckLogs() }
        }

    @Test
    fun `log count queries delegate to dao`() =
        runTest {
            every { mockAlertCheckLogDao.getCheckLogCount() } returns flowOf(12)
            every { mockAlertCheckLogDao.getTriggeredCheckLogCount() } returns flowOf(7)
            every { mockAlertCheckLogDao.getFailedCheckLogCount() } returns flowOf(2)

            assertThat(repository.getCheckLogCount().first()).isEqualTo(12)
            assertThat(repository.getTriggeredCheckLogCount().first()).isEqualTo(7)
            assertThat(repository.getFailedCheckLogCount().first()).isEqualTo(2)
        }

    @Test
    fun `getLatestSuccessfulCheckForAlertAndNotifier should map entity from dao`() =
        runTest {
            // Given
            val entity =
                AlertCheckLogEntity(
                    id = 10L,
                    alertConfigId = 1L,
                    checkedAt = 1_000L,
                    alertStateValue = 15,
                    alertTriggered = true,
                    alertType = AlertType.BATTERY,
                    notifierType = NotifierType.EMAIL,
                    deliveryStatus = AlertDeliveryStatus.SENT,
                )
            every {
                mockAlertCheckLogDao.getLatestSuccessfulCheckForAlertAndNotifier(1L, NotifierType.EMAIL)
            } returns flowOf(entity)

            // When
            val result = repository.getLatestSuccessfulCheckForAlertAndNotifier(1L, NotifierType.EMAIL).first()

            // Then
            assertThat(result).isNotNull()
            assertThat(result?.checkedOn).isEqualTo(1_000L)
            assertThat(result?.isAlertSent).isTrue()
            assertThat(result?.deliveryStatus).isEqualTo(AlertDeliveryStatus.SENT)
            assertThat(result?.notifierType).isEqualTo(NotifierType.EMAIL)
            assertThat(result?.stateValue).isEqualTo(15)
        }

    @Test
    fun `getLatestSuccessfulCheckForAlertAndNotifier should return null when none found`() =
        runTest {
            // Given
            every {
                mockAlertCheckLogDao.getLatestSuccessfulCheckForAlertAndNotifier(999L, NotifierType.EMAIL)
            } returns flowOf(null)

            // When
            val result = repository.getLatestSuccessfulCheckForAlertAndNotifier(999L, NotifierType.EMAIL).first()

            // Then
            assertThat(result).isNull()
        }

    @Test
    fun `getRemoteAlertById should return battery alert when found`() =
        runTest {
            // Given
            val testEntity =
                AlertConfigEntity(
                    id = 1L,
                    type = AlertType.BATTERY,
                    batteryPercentage = 20,
                    storageMinSpaceGb = 0,
                )
            coEvery { mockAlertConfigDao.getById(1L) } returns testEntity

            // When
            val result = repository.getRemoteAlertById(1L)

            // Then
            assertThat(result).isNotNull()
            assertThat(result).isInstanceOf(RemoteAlert.BatteryAlert::class.java)
            val batteryAlert = result as RemoteAlert.BatteryAlert
            assertThat(batteryAlert.alertId).isEqualTo(1L)
            assertThat(batteryAlert.batteryPercentage).isEqualTo(20)
        }

    @Test
    fun `getRemoteAlertById should return storage alert when found`() =
        runTest {
            // Given
            val testEntity =
                AlertConfigEntity(
                    id = 2L,
                    type = AlertType.STORAGE,
                    batteryPercentage = 0,
                    storageMinSpaceGb = 10,
                )
            coEvery { mockAlertConfigDao.getById(2L) } returns testEntity

            // When
            val result = repository.getRemoteAlertById(2L)

            // Then
            assertThat(result).isNotNull()
            assertThat(result).isInstanceOf(RemoteAlert.StorageAlert::class.java)
            val storageAlert = result as RemoteAlert.StorageAlert
            assertThat(storageAlert.alertId).isEqualTo(2L)
            assertThat(storageAlert.storageMinSpaceGb).isEqualTo(10)
        }

    @Test
    fun `getRemoteAlertById should return null when not found`() =
        runTest {
            // Given
            coEvery { mockAlertConfigDao.getById(999L) } returns null

            // When
            val result = repository.getRemoteAlertById(999L)

            // Then
            assertThat(result).isNull()
        }

    @Test
    fun `getAllRemoteAlert should return mapped alerts from dao`() =
        runTest {
            // Given
            val testEntityList =
                listOf(
                    AlertConfigEntity(
                        id = 1L,
                        type = AlertType.BATTERY,
                        batteryPercentage = 20,
                        storageMinSpaceGb = 0,
                    ),
                    AlertConfigEntity(
                        id = 2L,
                        type = AlertType.STORAGE,
                        batteryPercentage = 0,
                        storageMinSpaceGb = 5,
                    ),
                )

            coEvery { mockAlertConfigDao.getAll() } returns testEntityList

            // When
            val result = repository.getAllRemoteAlert()

            // Then
            assertThat(result).hasSize(2)

            val batteryAlert = result[0] as RemoteAlert.BatteryAlert
            assertThat(batteryAlert.alertId).isEqualTo(1L)
            assertThat(batteryAlert.batteryPercentage).isEqualTo(20)

            val storageAlert = result[1] as RemoteAlert.StorageAlert
            assertThat(storageAlert.alertId).isEqualTo(2L)
            assertThat(storageAlert.storageMinSpaceGb).isEqualTo(5)
        }

    @Test
    fun `seedSampleAlertCheckLogs inserts diverse records using existing alerts`() =
        runTest {
            // Given
            val existingAlerts =
                listOf(
                    AlertConfigEntity(
                        id = 10L,
                        type = AlertType.BATTERY,
                        batteryPercentage = 20,
                        storageMinSpaceGb = 0,
                    ),
                    AlertConfigEntity(
                        id = 20L,
                        type = AlertType.STORAGE,
                        batteryPercentage = 0,
                        storageMinSpaceGb = 10,
                    ),
                )
            val insertedLogs = mutableListOf<AlertCheckLogEntity>()
            coEvery { mockAlertConfigDao.getAll() } returns existingAlerts
            coEvery { mockAlertCheckLogDao.insert(capture(insertedLogs)) } returns Unit

            // When
            val count = repository.seedSampleAlertCheckLogs()

            // Then
            assertThat(count).isEqualTo(12)
            assertThat(insertedLogs).hasSize(12)
            assertThat(insertedLogs.map { it.deliveryStatus }.toSet())
                .containsExactlyElementsIn(AlertDeliveryStatus.entries)
            assertThat(insertedLogs.map { it.alertType }.toSet())
                .containsExactly(AlertType.BATTERY, AlertType.STORAGE)
            assertThat(insertedLogs.map { it.checkedAt }.toSet()).hasSize(12)
        }

    @Test
    fun `seedSampleAlertCheckLogs creates default alerts when none exist`() =
        runTest {
            // Given
            val fallbackAlerts =
                listOf(
                    AlertConfigEntity(
                        id = 1L,
                        type = AlertType.BATTERY,
                        batteryPercentage = 20,
                        storageMinSpaceGb = 0,
                    ),
                    AlertConfigEntity(
                        id = 2L,
                        type = AlertType.STORAGE,
                        batteryPercentage = 0,
                        storageMinSpaceGb = 10,
                    ),
                )
            val insertedConfigs = mutableListOf<AlertConfigEntity>()
            val insertedLogs = mutableListOf<AlertCheckLogEntity>()
            coEvery { mockAlertConfigDao.getAll() } returnsMany
                listOf(emptyList(), listOf(fallbackAlerts[0]), listOf(fallbackAlerts[0]), fallbackAlerts)
            coEvery { mockAlertConfigDao.insert(capture(insertedConfigs)) } returns Unit
            coEvery { mockAlertCheckLogDao.insert(capture(insertedLogs)) } returns Unit

            // When
            val count = repository.seedSampleAlertCheckLogs()

            // Then
            assertThat(count).isEqualTo(12)
            assertThat(insertedConfigs).hasSize(2)
            assertThat(insertedLogs).hasSize(12)
        }
}
