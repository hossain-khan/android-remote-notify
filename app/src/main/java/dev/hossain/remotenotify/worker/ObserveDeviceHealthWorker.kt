package dev.hossain.remotenotify.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import timber.log.Timber

/**
 * Worker to observe device health for supported [AlertType] and send notification if thresholds are met.
 */
class ObserveDeviceHealthWorker(
    context: Context,
    workerParams: WorkerParameters,
    private val batteryMonitor: BatteryMonitor,
    private val storageMonitor: StorageMonitor,
    private val repository: RemoteAlertRepository,
    private val notifiers: Set<@JvmSuppressWildcards NotificationSender>,
    private val analytics: Analytics,
) : CoroutineWorker(context, workerParams) {
    companion object {
        private const val WORKER_LOG_TAG = "RA-Worker"

        /**
         * Key to store last run timestamp in work data that is shown in the work info.
         * @see dev.hossain.remotenotify.model.WorkerStatus
         */
        internal const val WORK_DATA_KEY_LAST_RUN_TIMESTAMP_MS = "last_run_timestamp_ms"
    }

    override suspend fun doWork(): Result {
        Timber.tag(WORKER_LOG_TAG).i("Schedule worker has started the job.")
        try {
            // Load all alerts from the repository
            val userConfiguredAlerts = repository.getAllRemoteAlert()
            Timber.tag(WORKER_LOG_TAG).d("Loaded alerts: $userConfiguredAlerts")

            // Log worker job started with alerts count
            analytics.logWorkerJob(
                interval = 0, // You might want to pass the actual interval if available
                alertsCount = userConfiguredAlerts.size.toLong(),
            )

            // Check battery and storage levels
            val deviceCurrentBatteryLevel = batteryMonitor.getBatteryLevel()
            Timber.tag(WORKER_LOG_TAG).d("Battery level: $deviceCurrentBatteryLevel")

            val deviceCurrentAvailableStorage = storageMonitor.getAvailableStorageInGB()
            Timber.tag(WORKER_LOG_TAG).d("Available storage: $deviceCurrentAvailableStorage")

            // Send notifications if thresholds are met
            userConfiguredAlerts.forEach { userConfiguredAlert: RemoteAlert ->
                when (userConfiguredAlert) {
                    is RemoteAlert.BatteryAlert -> {
                        val triggered =
                            userConfiguredAlert.alertMode == AlertMode.PERIODIC ||
                                deviceCurrentBatteryLevel <= userConfiguredAlert.batteryPercentage
                        checkAndProcessAlert(
                            userConfiguredAlert = userConfiguredAlert,
                            triggered = triggered,
                            alertType = AlertType.BATTERY,
                            stateValue = deviceCurrentBatteryLevel,
                        )
                    }

                    is RemoteAlert.StorageAlert -> {
                        val triggered =
                            userConfiguredAlert.alertMode == AlertMode.PERIODIC ||
                                deviceCurrentAvailableStorage <= userConfiguredAlert.storageMinSpaceGb
                        checkAndProcessAlert(
                            userConfiguredAlert = userConfiguredAlert,
                            triggered = triggered,
                            alertType = AlertType.STORAGE,
                            stateValue = deviceCurrentAvailableStorage.toInt(),
                        )
                    }
                }
            }

            // Add tag to track this work
            setProgress(workDataOf(WORK_DATA_KEY_LAST_RUN_TIMESTAMP_MS to System.currentTimeMillis()))

            // Log successful completion
            analytics.logWorkSuccess()

            return Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.tag(WORKER_LOG_TAG).e(e, "Failed to observe device health")

            // Log failure
            analytics.logWorkFailed(notifierType = null, exception = e)

            return Result.failure()
        }
    }

    private suspend fun wasThresholdAlertSentRecently(
        alertId: Long,
        notifierType: NotifierType,
    ): Boolean {
        // Only consider successful deliveries for this notifier so a failed delivery or another
        // channel's success does not suppress this notifier's retry.
        val lastSuccessfulAlertLog: AlertCheckLog? =
            repository.getLatestSuccessfulCheckForAlertAndNotifier(alertId, notifierType).first()

        // Skip if last successful alert was sent within 24 hours
        if (lastSuccessfulAlertLog?.isAlertSent == true) {
            val hoursSinceLastAlert = (System.currentTimeMillis() - lastSuccessfulAlertLog.checkedOn) / (1000 * 60 * 60)
            if (hoursSinceLastAlert < 24) {
                // NOTE: This is to avoid spamming threshold notifications.
                // Periodic alerts intentionally send once per configured worker interval.
                Timber
                    .tag(WORKER_LOG_TAG)
                    .d("Skipping $notifierType alert: Last notification was sent $hoursSinceLastAlert hours ago")
                return true
            }
        }

        return false
    }

    private suspend fun checkAndProcessAlert(
        userConfiguredAlert: RemoteAlert,
        triggered: Boolean,
        alertType: AlertType,
        stateValue: Int,
    ) {
        if (triggered) {
            Timber.tag(WORKER_LOG_TAG).d("Notification threshold met. Sending: $userConfiguredAlert for $alertType")
            sendNotification(userConfiguredAlert, alertType, stateValue)
        } else {
            Timber.tag(WORKER_LOG_TAG).d("Notification threshold not met. Not sending: $userConfiguredAlert for $alertType")
            saveAlertCheckLog(
                userConfiguredAlert.alertId,
                alertType,
                stateValue,
                AlertDeliveryStatus.NOT_TRIGGERED,
                null,
            )
        }
    }

    private suspend fun sendNotification(
        remoteAlert: RemoteAlert,
        alertType: AlertType,
        stateValue: Int,
    ) {
        Timber.i("Notification triggered - sending: $remoteAlert")
        if (notifiers.isEmpty()) {
            // This should ideally not happen unless Metro DI setup has failed
            Timber.tag(WORKER_LOG_TAG).e("No remote notifier has been registered")
        }

        notifiers
            .filter { it.hasValidConfig() }
            .forEach { notifier ->
                if (remoteAlert.alertMode == AlertMode.THRESHOLD &&
                    wasThresholdAlertSentRecently(remoteAlert.alertId, notifier.notifierType)
                ) {
                    return@forEach
                }

                if (remoteAlert.alertMode == AlertMode.PERIODIC && notifier.notifierType == NotifierType.EMAIL) {
                    Timber.tag(WORKER_LOG_TAG).i("Skipping EMAIL notification for PERIODIC alert due to daily quota limit")
                    saveAlertCheckLog(
                        remoteAlert.alertId,
                        alertType,
                        stateValue,
                        AlertDeliveryStatus.SKIPPED,
                        notifier.notifierType,
                    )
                    return@forEach
                }

                try {
                    Timber.tag(WORKER_LOG_TAG).i("Sending notification with ${notifier.notifierType}")

                    // Update the alert with the current state value for the user notification
                    // IMPORTANT: Preserve the threshold from the original alert configuration
                    // and set the current value from the actual device state measurement
                    val triggeredRemoteAlert =
                        when (remoteAlert) {
                            is RemoteAlert.BatteryAlert -> {
                                RemoteAlert.BatteryAlert(
                                    alertId = remoteAlert.alertId,
                                    batteryPercentage = remoteAlert.batteryPercentage, // Threshold from DB
                                    currentBatteryLevel = stateValue, // Current measured battery level
                                    alertMode = remoteAlert.alertMode,
                                )
                            }

                            is RemoteAlert.StorageAlert -> {
                                RemoteAlert.StorageAlert(
                                    alertId = remoteAlert.alertId,
                                    storageMinSpaceGb = remoteAlert.storageMinSpaceGb, // Threshold from DB
                                    currentStorageGb = stateValue.toDouble(), // Current measured storage
                                    alertMode = remoteAlert.alertMode,
                                )
                            }
                        }

                    Timber.tag(WORKER_LOG_TAG).d("Sending alert - Configured: $remoteAlert, Triggered: $triggeredRemoteAlert")

                    val deliveryResult: kotlin.Result<Boolean> =
                        try {
                            kotlin.Result.success(notifier.sendNotification(triggeredRemoteAlert))
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            kotlin.Result.failure(e)
                        }

                    if (deliveryResult.getOrNull() == true) {
                        saveAlertCheckLog(
                            remoteAlert.alertId,
                            alertType,
                            stateValue,
                            AlertDeliveryStatus.SENT,
                            notifier.notifierType,
                        )
                        Timber.tag(WORKER_LOG_TAG).d("Notification delivered with ${notifier.notifierType}")

                        // Log when alert is successfully sent
                        analytics.logAlertSent(alertType, notifier.notifierType)
                    } else {
                        val deliveryError = deliveryResult.exceptionOrNull()
                        Timber.tag(WORKER_LOG_TAG).w(deliveryError, "Failed to send notification with ${notifier.notifierType}")

                        // Record the failed attempt without marking the alert as sent
                        saveAlertCheckLog(
                            remoteAlert.alertId,
                            alertType,
                            stateValue,
                            AlertDeliveryStatus.FAILED,
                            notifier.notifierType,
                        )
                        analytics.logWorkFailed(notifier.notifierType, deliveryError)
                    }

                    // Add some delay to avoid spamming the notification
                    delay(10_000)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Timber.tag(WORKER_LOG_TAG).e(e, "Failed to send notification with ${notifier.notifierType}")
                    analytics.logWorkFailed(notifier.notifierType, e)
                }
            }
    }

    private suspend fun saveAlertCheckLog(
        alertId: Long,
        alertType: AlertType,
        stateValue: Int,
        deliveryStatus: AlertDeliveryStatus,
        notifierType: NotifierType?,
    ) {
        Timber.tag(WORKER_LOG_TAG).i("Saving alert check log for $alertId with status $deliveryStatus")
        repository.insertAlertCheckLog(
            alertId = alertId,
            alertType = alertType,
            alertStateValue = stateValue,
            deliveryStatus = deliveryStatus,
            notifierType = notifierType,
        )
    }
}
