package dev.hossain.remotenotify.model

import dev.hossain.remotenotify.db.AlertCheckLogEntity
import dev.hossain.remotenotify.db.AlertLogWithConfig
import dev.hossain.remotenotify.notifier.NotifierType

data class AlertCheckLog(
    val id: Long,
    val checkedOn: Long,
    val alertType: AlertType,
    val isAlertSent: Boolean,
    val notifierType: NotifierType?,
    val stateValue: Int,
    val configId: Long,
    val configBatteryPercentage: Int,
    val configStorageMinSpaceGb: Int,
    val configCreatedOn: Long,
    val deliveryStatus: AlertDeliveryStatus =
        if (isAlertSent) AlertDeliveryStatus.SENT else AlertDeliveryStatus.NOT_TRIGGERED,
)

fun AlertCheckLogEntity.toAlertCheckLog(): AlertCheckLog =
    AlertCheckLog(
        id = id,
        checkedOn = checkedAt,
        alertType = alertType,
        isAlertSent = alertTriggered,
        notifierType = notifierType,
        stateValue = alertStateValue,
        configId = 0,
        configBatteryPercentage = 0,
        configStorageMinSpaceGb = 0,
        configCreatedOn = 0,
        deliveryStatus = deliveryStatus,
    )

fun AlertLogWithConfig.toAlertCheckLog(): AlertCheckLog =
    AlertCheckLog(
        id = log.id,
        checkedOn = log.checkedAt,
        alertType = log.alertType,
        isAlertSent = log.alertTriggered,
        notifierType = log.notifierType,
        stateValue = log.alertStateValue,
        configId = config.id,
        configBatteryPercentage = config.batteryPercentage,
        configStorageMinSpaceGb = config.storageMinSpaceGb,
        configCreatedOn = config.createdOn,
        deliveryStatus = log.deliveryStatus,
    )
