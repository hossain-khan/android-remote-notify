package dev.hossain.remotenotify.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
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
    fun `getLatestSuccessfulCheckForAlert ignores later failed attempts`() =
        runTest {
            insertAlertConfig(id = 1L)
            dao.insert(
                AlertCheckLogEntity(
                    alertConfigId = 1L,
                    checkedAt = 1_000L,
                    alertStateValue = 15,
                    alertTriggered = true,
                    alertType = AlertType.BATTERY,
                    notifierType = NotifierType.EMAIL,
                ),
            )
            // Later failed delivery attempt (e.g., HTTP failure) and a non-triggered check
            dao.insert(
                AlertCheckLogEntity(
                    alertConfigId = 1L,
                    checkedAt = 2_000L,
                    alertStateValue = 15,
                    alertTriggered = false,
                    alertType = AlertType.BATTERY,
                    notifierType = NotifierType.TELEGRAM,
                ),
            )
            dao.insert(
                AlertCheckLogEntity(
                    alertConfigId = 1L,
                    checkedAt = 3_000L,
                    alertStateValue = 80,
                    alertTriggered = false,
                    alertType = AlertType.BATTERY,
                    notifierType = null,
                ),
            )

            val result = dao.getLatestSuccessfulCheckForAlert(1L).first()

            assertThat(result).isNotNull()
            assertThat(result?.checkedAt).isEqualTo(1_000L)
            assertThat(result?.alertTriggered).isTrue()
            assertThat(result?.notifierType).isEqualTo(NotifierType.EMAIL)
        }

    @Test
    fun `getLatestSuccessfulCheckForAlert returns most recent successful check`() =
        runTest {
            insertAlertConfig(id = 1L)
            dao.insert(
                AlertCheckLogEntity(
                    alertConfigId = 1L,
                    checkedAt = 1_000L,
                    alertStateValue = 15,
                    alertTriggered = true,
                    alertType = AlertType.BATTERY,
                    notifierType = NotifierType.EMAIL,
                ),
            )
            dao.insert(
                AlertCheckLogEntity(
                    alertConfigId = 1L,
                    checkedAt = 2_000L,
                    alertStateValue = 18,
                    alertTriggered = true,
                    alertType = AlertType.BATTERY,
                    notifierType = NotifierType.TELEGRAM,
                ),
            )
            dao.insert(
                AlertCheckLogEntity(
                    alertConfigId = 1L,
                    checkedAt = 3_000L,
                    alertStateValue = 18,
                    alertTriggered = false,
                    alertType = AlertType.BATTERY,
                    notifierType = NotifierType.TELEGRAM,
                ),
            )

            val result = dao.getLatestSuccessfulCheckForAlert(1L).first()

            assertThat(result?.checkedAt).isEqualTo(2_000L)
            assertThat(result?.notifierType).isEqualTo(NotifierType.TELEGRAM)
        }

    @Test
    fun `getLatestSuccessfulCheckForAlert returns null when only failed attempts exist`() =
        runTest {
            insertAlertConfig(id = 1L)
            dao.insert(
                AlertCheckLogEntity(
                    alertConfigId = 1L,
                    checkedAt = 1_000L,
                    alertStateValue = 15,
                    alertTriggered = false,
                    alertType = AlertType.BATTERY,
                    notifierType = NotifierType.EMAIL,
                ),
            )
            dao.insert(
                AlertCheckLogEntity(
                    alertConfigId = 1L,
                    checkedAt = 2_000L,
                    alertStateValue = 80,
                    alertTriggered = false,
                    alertType = AlertType.BATTERY,
                    notifierType = null,
                ),
            )

            val result = dao.getLatestSuccessfulCheckForAlert(1L).first()

            assertThat(result).isNull()
        }

    @Test
    fun `getLatestSuccessfulCheckForAlert scopes result to requested alert`() =
        runTest {
            insertAlertConfig(id = 1L)
            insertAlertConfig(id = 2L)
            dao.insert(
                AlertCheckLogEntity(
                    alertConfigId = 1L,
                    checkedAt = 1_000L,
                    alertStateValue = 15,
                    alertTriggered = true,
                    alertType = AlertType.BATTERY,
                    notifierType = NotifierType.EMAIL,
                ),
            )
            dao.insert(
                AlertCheckLogEntity(
                    alertConfigId = 2L,
                    checkedAt = 2_000L,
                    alertStateValue = 5,
                    alertTriggered = true,
                    alertType = AlertType.STORAGE,
                    notifierType = NotifierType.WEBHOOK_REST_API,
                ),
            )

            val result = dao.getLatestSuccessfulCheckForAlert(1L).first()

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
}
