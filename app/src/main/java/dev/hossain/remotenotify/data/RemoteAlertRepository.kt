package dev.hossain.remotenotify.data

import dev.hossain.remotenotify.db.AlertCheckLogDao
import dev.hossain.remotenotify.db.AlertCheckLogEntity
import dev.hossain.remotenotify.db.AlertConfigDao
import dev.hossain.remotenotify.db.AlertConfigEntity
import dev.hossain.remotenotify.model.AlertCheckLog
import dev.hossain.remotenotify.model.AlertDeliveryStatus
import dev.hossain.remotenotify.model.AlertType
import dev.hossain.remotenotify.model.RemoteAlert
import dev.hossain.remotenotify.model.toAlertCheckLog
import dev.hossain.remotenotify.model.toAlertConfigEntity
import dev.hossain.remotenotify.model.toRemoteAlert
import dev.hossain.remotenotify.notifier.NotifierType
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import timber.log.Timber
import java.util.concurrent.TimeUnit

interface RemoteAlertRepository {
    suspend fun saveRemoteAlert(remoteAlert: RemoteAlert)

    /**
     * Updates an existing remote alert configuration in the repository.
     *
     * @param remoteAlert The alert to update. Must have a valid alertId corresponding to an existing alert.
     * @return The number of rows updated (0 if the alert was not found).
     */
    suspend fun updateRemoteAlert(remoteAlert: RemoteAlert): Int

    /**
     * Retrieves a remote alert by its unique identifier.
     *
     * @param alertId The unique ID of the alert to retrieve.
     * @return The [RemoteAlert] if found, or `null` if no alert with the given ID exists.
     */
    suspend fun getRemoteAlertById(alertId: Long): RemoteAlert?

    suspend fun getAllRemoteAlert(): List<RemoteAlert>

    fun getAllRemoteAlertFlow(): Flow<List<RemoteAlert>>

    suspend fun deleteRemoteAlert(remoteAlert: RemoteAlert)

    suspend fun insertAlertCheckLog(
        alertId: Long,
        alertType: AlertType,
        alertStateValue: Int,
        deliveryStatus: AlertDeliveryStatus,
        notifierType: NotifierType?,
    )

    /** Deletes every alert check log. Intended for developer/diagnostic tooling. */
    suspend fun clearAlertCheckLogs()

    /**
     * Seeds diverse sample alert check logs across all delivery statuses and alert/notifier types.
     * Intended for developer/diagnostic tooling. Returns the number of inserted records.
     */
    suspend fun seedSampleAlertCheckLogs(): Int

    fun getCheckLogCount(): Flow<Int>

    fun getTriggeredCheckLogCount(): Flow<Int>

    fun getFailedCheckLogCount(): Flow<Int>

    fun getLatestCheckForAlert(alertId: Long): Flow<AlertCheckLog?>

    /**
     * Returns the most recent check log for [alertId] and [notifierType] where the alert was
     * successfully sent.
     */
    fun getLatestSuccessfulCheckForAlertAndNotifier(
        alertId: Long,
        notifierType: NotifierType,
    ): Flow<AlertCheckLog?>

    fun getLatestCheckLog(): Flow<AlertCheckLog?>

    fun getAllAlertCheckLogs(): Flow<List<AlertCheckLog>>
}

@ContributesBinding(AppScope::class)
@Inject
class RemoteAlertRepositoryImpl
    constructor(
        private val alertConfigDao: AlertConfigDao,
        private val alertCheckLogDao: AlertCheckLogDao,
    ) : RemoteAlertRepository {
        override suspend fun saveRemoteAlert(remoteAlert: RemoteAlert) {
            Timber.d("Saving remote alert with type: ${remoteAlert::class.simpleName}")
            val entity = remoteAlert.toAlertConfigEntity()
            alertConfigDao.insert(entity)
            Timber.i("Remote alert saved successfully with ID: ${entity.id}")
        }

        override suspend fun updateRemoteAlert(remoteAlert: RemoteAlert): Int {
            Timber.d("Updating remote alert with ID: ${remoteAlert.alertId}")
            val entity = remoteAlert.toAlertConfigEntity()
            val rowsUpdated = alertConfigDao.update(entity)
            Timber.i("Remote alert updated: $rowsUpdated rows affected")
            return rowsUpdated
        }

        override suspend fun getRemoteAlertById(alertId: Long): RemoteAlert? = alertConfigDao.getById(alertId)?.toRemoteAlert()

        override suspend fun getAllRemoteAlert(): List<RemoteAlert> = alertConfigDao.getAll().map { it.toRemoteAlert() }

        override fun getAllRemoteAlertFlow(): Flow<List<RemoteAlert>> =
            alertConfigDao.getAllFlow().map { notificationEntities: List<AlertConfigEntity> ->
                notificationEntities.map {
                    it.toRemoteAlert()
                }
            }

        override suspend fun deleteRemoteAlert(remoteAlert: RemoteAlert) {
            Timber.d("Deleting remote alert with ID: ${remoteAlert.alertId}")
            val entity = remoteAlert.toAlertConfigEntity()
            alertConfigDao.delete(entity)
            Timber.i("Remote alert deleted successfully")
        }

        override suspend fun insertAlertCheckLog(
            alertId: Long,
            alertType: AlertType,
            alertStateValue: Int,
            deliveryStatus: AlertDeliveryStatus,
            notifierType: NotifierType?,
        ) {
            Timber.d("Inserting alert check log for alertId=$alertId, type=$alertType, status=$deliveryStatus")
            alertCheckLogDao.insert(
                AlertCheckLogEntity(
                    alertConfigId = alertId,
                    alertType = alertType,
                    alertStateValue = alertStateValue,
                    alertTriggered = deliveryStatus == AlertDeliveryStatus.SENT,
                    notifierType = notifierType,
                    deliveryStatus = deliveryStatus,
                ),
            )
        }

        override suspend fun clearAlertCheckLogs() {
            Timber.i("Clearing all alert check logs")
            alertCheckLogDao.deleteAllCheckLogs()
        }

        override suspend fun seedSampleAlertCheckLogs(): Int {
            Timber.i("Seeding sample alert check logs for testing")
            val batteryAlert =
                getAllRemoteAlert().filterIsInstance<RemoteAlert.BatteryAlert>().firstOrNull()
                    ?: run {
                        saveRemoteAlert(RemoteAlert.BatteryAlert(batteryPercentage = 20))
                        getAllRemoteAlert().filterIsInstance<RemoteAlert.BatteryAlert>().first()
                    }
            val storageAlert =
                getAllRemoteAlert().filterIsInstance<RemoteAlert.StorageAlert>().firstOrNull()
                    ?: run {
                        saveRemoteAlert(RemoteAlert.StorageAlert(storageMinSpaceGb = 10))
                        getAllRemoteAlert().filterIsInstance<RemoteAlert.StorageAlert>().first()
                    }

            val now = System.currentTimeMillis()
            val sampleLogs =
                listOf(
                    AlertCheckLogEntity(
                        alertConfigId = batteryAlert.alertId,
                        checkedAt = now - TimeUnit.MINUTES.toMillis(15),
                        alertStateValue = 82,
                        alertTriggered = false,
                        alertType = AlertType.BATTERY,
                        notifierType = null,
                        deliveryStatus = AlertDeliveryStatus.NOT_TRIGGERED,
                    ),
                    AlertCheckLogEntity(
                        alertConfigId = storageAlert.alertId,
                        checkedAt = now - TimeUnit.MINUTES.toMillis(45),
                        alertStateValue = 64,
                        alertTriggered = false,
                        alertType = AlertType.STORAGE,
                        notifierType = null,
                        deliveryStatus = AlertDeliveryStatus.NOT_TRIGGERED,
                    ),
                    AlertCheckLogEntity(
                        alertConfigId = batteryAlert.alertId,
                        checkedAt = now - TimeUnit.HOURS.toMillis(2),
                        alertStateValue = 14,
                        alertTriggered = true,
                        alertType = AlertType.BATTERY,
                        notifierType = NotifierType.EMAIL,
                        deliveryStatus = AlertDeliveryStatus.SENT,
                    ),
                    AlertCheckLogEntity(
                        alertConfigId = storageAlert.alertId,
                        checkedAt = now - TimeUnit.HOURS.toMillis(5),
                        alertStateValue = 6,
                        alertTriggered = true,
                        alertType = AlertType.STORAGE,
                        notifierType = NotifierType.WEBHOOK_SLACK_WORKFLOW,
                        deliveryStatus = AlertDeliveryStatus.SENT,
                    ),
                    AlertCheckLogEntity(
                        alertConfigId = batteryAlert.alertId,
                        checkedAt = now - TimeUnit.HOURS.toMillis(9),
                        alertStateValue = 18,
                        alertTriggered = false,
                        alertType = AlertType.BATTERY,
                        notifierType = NotifierType.TWILIO,
                        deliveryStatus = AlertDeliveryStatus.FAILED,
                    ),
                    AlertCheckLogEntity(
                        alertConfigId = storageAlert.alertId,
                        checkedAt = now - TimeUnit.HOURS.toMillis(14),
                        alertStateValue = 8,
                        alertTriggered = false,
                        alertType = AlertType.STORAGE,
                        notifierType = NotifierType.WEBHOOK_REST_API,
                        deliveryStatus = AlertDeliveryStatus.FAILED,
                    ),
                    AlertCheckLogEntity(
                        alertConfigId = batteryAlert.alertId,
                        checkedAt = now - TimeUnit.DAYS.toMillis(1),
                        alertStateValue = 16,
                        alertTriggered = false,
                        alertType = AlertType.BATTERY,
                        notifierType = NotifierType.EMAIL,
                        deliveryStatus = AlertDeliveryStatus.SKIPPED,
                    ),
                    AlertCheckLogEntity(
                        alertConfigId = batteryAlert.alertId,
                        checkedAt = now - TimeUnit.DAYS.toMillis(2),
                        alertStateValue = 12,
                        alertTriggered = true,
                        alertType = AlertType.BATTERY,
                        notifierType = NotifierType.TELEGRAM,
                        deliveryStatus = AlertDeliveryStatus.SENT,
                    ),
                    AlertCheckLogEntity(
                        alertConfigId = storageAlert.alertId,
                        checkedAt = now - TimeUnit.DAYS.toMillis(3),
                        alertStateValue = 4,
                        alertTriggered = true,
                        alertType = AlertType.STORAGE,
                        notifierType = NotifierType.WEBHOOK_DISCORD,
                        deliveryStatus = AlertDeliveryStatus.SENT,
                    ),
                    AlertCheckLogEntity(
                        alertConfigId = batteryAlert.alertId,
                        checkedAt = now - TimeUnit.DAYS.toMillis(5),
                        alertStateValue = 11,
                        alertTriggered = false,
                        alertType = AlertType.BATTERY,
                        notifierType = NotifierType.WEBHOOK_SLACK_WORKFLOW,
                        deliveryStatus = AlertDeliveryStatus.UNCONFIRMED,
                    ),
                    AlertCheckLogEntity(
                        alertConfigId = storageAlert.alertId,
                        checkedAt = now - TimeUnit.DAYS.toMillis(7),
                        alertStateValue = 7,
                        alertTriggered = false,
                        alertType = AlertType.STORAGE,
                        notifierType = NotifierType.TELEGRAM,
                        deliveryStatus = AlertDeliveryStatus.UNCONFIRMED,
                    ),
                    AlertCheckLogEntity(
                        alertConfigId = batteryAlert.alertId,
                        checkedAt = now - TimeUnit.DAYS.toMillis(10),
                        alertStateValue = 55,
                        alertTriggered = false,
                        alertType = AlertType.BATTERY,
                        notifierType = null,
                        deliveryStatus = AlertDeliveryStatus.NOT_TRIGGERED,
                    ),
                )

            sampleLogs.forEach { log -> alertCheckLogDao.insert(log) }
            return sampleLogs.size
        }

        override fun getCheckLogCount(): Flow<Int> = alertCheckLogDao.getCheckLogCount()

        override fun getTriggeredCheckLogCount(): Flow<Int> = alertCheckLogDao.getTriggeredCheckLogCount()

        override fun getFailedCheckLogCount(): Flow<Int> = alertCheckLogDao.getFailedCheckLogCount()

        override fun getLatestCheckForAlert(alertId: Long): Flow<AlertCheckLog?> =
            alertCheckLogDao
                .getLatestCheckForAlert(alertId)
                .map { it?.toAlertCheckLog() }

        override fun getLatestSuccessfulCheckForAlertAndNotifier(
            alertId: Long,
            notifierType: NotifierType,
        ): Flow<AlertCheckLog?> =
            alertCheckLogDao
                .getLatestSuccessfulCheckForAlertAndNotifier(alertId, notifierType)
                .map { it?.toAlertCheckLog() }

        override fun getLatestCheckLog(): Flow<AlertCheckLog?> =
            alertCheckLogDao
                .getLatestCheckLog()
                .map { it?.toAlertCheckLog() }

        override fun getAllAlertCheckLogs(): Flow<List<AlertCheckLog>> =
            alertCheckLogDao
                .getAllLogsWithConfig()
                .map { logEntityList ->
                    logEntityList
                        .map { alertCheckLogEntity -> alertCheckLogEntity.toAlertCheckLog() }
                }
    }
