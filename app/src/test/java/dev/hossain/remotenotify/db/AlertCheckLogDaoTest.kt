package dev.hossain.remotenotify.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import dev.hossain.remotenotify.model.AlertDeliveryStatus
import dev.hossain.remotenotify.model.AlertType
import dev.hossain.remotenotify.notifier.NotifierType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AlertCheckLogDaoTest {
    private lateinit var database: AppDatabase
    private lateinit var dao: AlertCheckLogDao

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database =
            Room
                .inMemoryDatabaseBuilder(context, AppDatabase::class.java)
                .allowMainThreadQueries()
                .build()
        dao = database.alertCheckLogDao()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `getLatestSuccessfulCheckForAlertAndNotifier ignores later failed attempts`() =
        runTest {
            insertAlertConfig(id = 1L)
            insertLog(
                alertConfigId = 1L,
                checkedAt = 1_000L,
                status = AlertDeliveryStatus.SENT,
                notifierType = NotifierType.EMAIL,
            )
            // Later failed delivery attempt for the same notifier
            insertLog(
                alertConfigId = 1L,
                checkedAt = 2_000L,
                status = AlertDeliveryStatus.FAILED,
                notifierType = NotifierType.EMAIL,
            )
            insertLog(
                alertConfigId = 1L,
                checkedAt = 3_000L,
                status = AlertDeliveryStatus.NOT_TRIGGERED,
                notifierType = null,
            )

            val result = dao.getLatestSuccessfulCheckForAlertAndNotifier(1L, NotifierType.EMAIL).first()

            assertThat(result).isNotNull()
            assertThat(result?.checkedAt).isEqualTo(1_000L)
            assertThat(result?.alertTriggered).isTrue()
            assertThat(result?.deliveryStatus).isEqualTo(AlertDeliveryStatus.SENT)
            assertThat(result?.notifierType).isEqualTo(NotifierType.EMAIL)
        }

    @Test
    fun `getLatestSuccessfulCheckForAlertAndNotifier returns most recent successful send`() =
        runTest {
            insertAlertConfig(id = 1L)
            insertLog(
                alertConfigId = 1L,
                checkedAt = 1_000L,
                status = AlertDeliveryStatus.SENT,
                notifierType = NotifierType.EMAIL,
            )
            insertLog(
                alertConfigId = 1L,
                checkedAt = 2_000L,
                status = AlertDeliveryStatus.SENT,
                notifierType = NotifierType.EMAIL,
            )
            insertLog(
                alertConfigId = 1L,
                checkedAt = 3_000L,
                status = AlertDeliveryStatus.FAILED,
                notifierType = NotifierType.EMAIL,
            )

            val result = dao.getLatestSuccessfulCheckForAlertAndNotifier(1L, NotifierType.EMAIL).first()

            assertThat(result?.checkedAt).isEqualTo(2_000L)
            assertThat(result?.deliveryStatus).isEqualTo(AlertDeliveryStatus.SENT)
        }

    @Test
    fun `getLatestSuccessfulCheckForAlertAndNotifier returns null when no successful send exists`() =
        runTest {
            insertAlertConfig(id = 1L)
            insertLog(
                alertConfigId = 1L,
                checkedAt = 1_000L,
                status = AlertDeliveryStatus.FAILED,
                notifierType = NotifierType.EMAIL,
            )
            insertLog(
                alertConfigId = 1L,
                checkedAt = 2_000L,
                status = AlertDeliveryStatus.NOT_TRIGGERED,
                notifierType = null,
            )

            val result = dao.getLatestSuccessfulCheckForAlertAndNotifier(1L, NotifierType.EMAIL).first()

            assertThat(result).isNull()
        }

    @Test
    fun `getLatestSuccessfulCheckForAlertAndNotifier ignores unconfirmed legacy rows`() =
        runTest {
            insertAlertConfig(id = 1L)
            insertLog(
                alertConfigId = 1L,
                checkedAt = 1_000L,
                status = AlertDeliveryStatus.UNCONFIRMED,
                notifierType = NotifierType.EMAIL,
            )

            val result = dao.getLatestSuccessfulCheckForAlertAndNotifier(1L, NotifierType.EMAIL).first()

            assertThat(result).isNull()
        }

    @Test
    fun `getLatestSuccessfulCheckForAlertAndNotifier scopes result by notifier`() =
        runTest {
            insertAlertConfig(id = 1L)
            insertLog(
                alertConfigId = 1L,
                checkedAt = 1_000L,
                status = AlertDeliveryStatus.SENT,
                notifierType = NotifierType.EMAIL,
            )
            insertLog(
                alertConfigId = 1L,
                checkedAt = 2_000L,
                status = AlertDeliveryStatus.SENT,
                notifierType = NotifierType.TELEGRAM,
            )

            val emailResult = dao.getLatestSuccessfulCheckForAlertAndNotifier(1L, NotifierType.EMAIL).first()
            val telegramResult = dao.getLatestSuccessfulCheckForAlertAndNotifier(1L, NotifierType.TELEGRAM).first()

            assertThat(emailResult?.notifierType).isEqualTo(NotifierType.EMAIL)
            assertThat(emailResult?.checkedAt).isEqualTo(1_000L)
            assertThat(telegramResult?.notifierType).isEqualTo(NotifierType.TELEGRAM)
            assertThat(telegramResult?.checkedAt).isEqualTo(2_000L)
        }

    @Test
    fun `getLatestSuccessfulCheckForAlertAndNotifier scopes result by alert`() =
        runTest {
            insertAlertConfig(id = 1L)
            insertAlertConfig(id = 2L)
            insertLog(
                alertConfigId = 1L,
                checkedAt = 1_000L,
                status = AlertDeliveryStatus.SENT,
                notifierType = NotifierType.EMAIL,
            )
            insertLog(
                alertConfigId = 2L,
                checkedAt = 2_000L,
                status = AlertDeliveryStatus.SENT,
                notifierType = NotifierType.EMAIL,
            )

            val result = dao.getLatestSuccessfulCheckForAlertAndNotifier(1L, NotifierType.EMAIL).first()

            assertThat(result?.alertConfigId).isEqualTo(1L)
            assertThat(result?.checkedAt).isEqualTo(1_000L)
        }

    private suspend fun insertAlertConfig(id: Long) {
        database.notificationDao().insert(
            AlertConfigEntity(
                id = id,
                type = AlertType.BATTERY,
                batteryPercentage = 20,
                storageMinSpaceGb = 0,
            ),
        )
    }

    private suspend fun insertLog(
        alertConfigId: Long,
        checkedAt: Long,
        status: AlertDeliveryStatus,
        notifierType: NotifierType?,
    ) {
        dao.insert(
            AlertCheckLogEntity(
                alertConfigId = alertConfigId,
                checkedAt = checkedAt,
                alertStateValue = 15,
                alertTriggered = status == AlertDeliveryStatus.SENT,
                alertType = AlertType.BATTERY,
                notifierType = notifierType,
                deliveryStatus = status,
            ),
        )
    }
}
