package dev.hossain.remotenotify.model

/**
 * Outcome of an alert check or delivery attempt recorded in a check log.
 */
enum class AlertDeliveryStatus {
    /** Alert threshold was met and the notification was delivered successfully. */
    SENT,

    /** Alert threshold was met, but the notification failed to deliver. */
    FAILED,

    /** Alert threshold was met, but delivery was intentionally skipped (e.g., email quota for periodic alerts). */
    SKIPPED,

    /** Alert threshold was not met, so no notification was sent. */
    NOT_TRIGGERED,
    ;

    /** Returns true when the alert condition was met (sent, failed, or skipped), false when threshold was not met. */
    val isAlertTriggered: Boolean
        get() = this != NOT_TRIGGERED
}
