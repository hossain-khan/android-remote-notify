package dev.hossain.remotenotify.ui.devportal

import dev.hossain.remotenotify.model.AlertMode
import dev.hossain.remotenotify.model.RemoteAlert
import dev.hossain.remotenotify.notifier.NotificationSender
import dev.hossain.remotenotify.notifier.NotifierType
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber

/** Result of sending a simulated alert to every configured notification channel. */
internal data class DeveloperPortalBulkSendResult(
    val sent: Int,
    val failed: Int,
    val skipped: Int,
)

/** Result of sending a test alert to one notification channel. */
internal enum class DeveloperPortalChannelResult {
    SENT,
    FAILED,
    NOT_CONFIGURED,
    NOT_FOUND,
}

/**
 * Test-only delivery helper for the developer portal.
 *
 * Unlike the production worker, this deliberately does not write alert logs; it isolates each
 * channel's result so one failing channel cannot prevent the others from being tested.
 */
@Inject
class DeveloperPortalAlertSender
    constructor(
        private val notifiers: Set<@JvmSuppressWildcards NotificationSender>,
    ) {
        /** Returns the notifier types that currently have valid configuration. */
        internal suspend fun configuredChannels(): Set<NotifierType> =
            notifiers
                .filter { it.hasValidConfig() }
                .map { it.notifierType }
                .toSet()

        /** Sends [alert] to every notifier, skipping unconfigured channels and periodic email. */
        internal suspend fun sendToAll(alert: RemoteAlert): DeveloperPortalBulkSendResult {
            var sent = 0
            var failed = 0
            var skipped = 0

            notifiers.forEach { notifier ->
                if (!notifier.hasValidConfig()) {
                    skipped++
                    return@forEach
                }

                // Mirror the worker: periodic email is intentionally skipped for quota reasons.
                if (alert.alertMode == AlertMode.PERIODIC && notifier.notifierType == NotifierType.EMAIL) {
                    skipped++
                    return@forEach
                }

                when (sendSafely(notifier, alert)) {
                    true -> sent++
                    false -> failed++
                    null -> skipped++
                }
            }

            return DeveloperPortalBulkSendResult(sent = sent, failed = failed, skipped = skipped)
        }

        /** Sends [alert] to a single notifier and reports a specific outcome for developer testing. */
        internal suspend fun sendToChannel(
            notifierType: NotifierType,
            alert: RemoteAlert,
        ): DeveloperPortalChannelResult {
            val notifier =
                notifiers.firstOrNull { it.notifierType == notifierType }
                    ?: return DeveloperPortalChannelResult.NOT_FOUND
            if (!notifier.hasValidConfig()) return DeveloperPortalChannelResult.NOT_CONFIGURED

            return when (sendSafely(notifier, alert)) {
                true -> DeveloperPortalChannelResult.SENT
                false -> DeveloperPortalChannelResult.FAILED
                null -> DeveloperPortalChannelResult.FAILED
            }
        }

        private suspend fun sendSafely(
            notifier: NotificationSender,
            alert: RemoteAlert,
        ): Boolean? =
            try {
                // Senders use blocking OkHttp calls, so keep them off the main thread.
                withContext(Dispatchers.IO) {
                    notifier.sendNotification(alert)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.e(e, "Developer portal test delivery failed via ${notifier.notifierType}")
                false
            }
    }
