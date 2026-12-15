package dev.hossain.remotenotify.ui.devportal

import com.google.common.truth.Truth.assertThat
import dev.hossain.remotenotify.model.AlertMode
import dev.hossain.remotenotify.model.RemoteAlert
import dev.hossain.remotenotify.notifier.NotificationSender
import dev.hossain.remotenotify.notifier.NotifierType
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Test

class DeveloperPortalAlertSenderTest {
    private val thresholdAlert = RemoteAlert.BatteryAlert(alertId = -1L, batteryPercentage = 20, currentBatteryLevel = 15)

    @Test
    fun `sendToAll isolates channel failures and skips unconfigured channels`() =
        runTest {
            val success = notifier(NotifierType.EMAIL, valid = true, result = true)
            val failure = notifier(NotifierType.TELEGRAM, valid = true, result = false)
            val throwing = notifier(NotifierType.WEBHOOK_SLACK_WORKFLOW, valid = true, error = RuntimeException("boom"))
            val unconfigured = notifier(NotifierType.WEBHOOK_DISCORD, valid = false)
            val sender = DeveloperPortalAlertSender(setOf(success, failure, throwing, unconfigured))

            val result = sender.sendToAll(thresholdAlert)

            assertThat(result).isEqualTo(
                DeveloperPortalBulkSendResult(sent = 1, failed = 2, skipped = 1),
            )
            coVerify(exactly = 1) { success.sendNotification(thresholdAlert) }
            coVerify(exactly = 1) { failure.sendNotification(thresholdAlert) }
            coVerify(exactly = 1) { throwing.sendNotification(thresholdAlert) }
            coVerify(exactly = 0) { unconfigured.sendNotification(any()) }
        }

    @Test
    fun `sendToAll skips email for periodic status reports`() =
        runTest {
            val email = notifier(NotifierType.EMAIL, valid = true, result = true)
            val telegram = notifier(NotifierType.TELEGRAM, valid = true, result = true)
            val sender = DeveloperPortalAlertSender(setOf(email, telegram))
            val periodicAlert = thresholdAlert.copy(alertMode = AlertMode.PERIODIC)

            val result = sender.sendToAll(periodicAlert)

            assertThat(result).isEqualTo(
                DeveloperPortalBulkSendResult(sent = 1, failed = 0, skipped = 1),
            )
            coVerify(exactly = 0) { email.sendNotification(any()) }
            coVerify(exactly = 1) { telegram.sendNotification(periodicAlert) }
        }

    @Test
    fun `sendToChannel reports sent failed not configured and not found`() =
        runTest {
            val successful = notifier(NotifierType.EMAIL, valid = true, result = true)
            val failing = notifier(NotifierType.TELEGRAM, valid = true, result = false)
            val unconfigured = notifier(NotifierType.TWILIO, valid = false)
            val sender = DeveloperPortalAlertSender(setOf(successful, failing, unconfigured))

            assertThat(sender.sendToChannel(NotifierType.EMAIL, thresholdAlert))
                .isEqualTo(DeveloperPortalChannelResult.SENT)
            assertThat(sender.sendToChannel(NotifierType.TELEGRAM, thresholdAlert))
                .isEqualTo(DeveloperPortalChannelResult.FAILED)
            assertThat(sender.sendToChannel(NotifierType.TWILIO, thresholdAlert))
                .isEqualTo(DeveloperPortalChannelResult.NOT_CONFIGURED)
            assertThat(sender.sendToChannel(NotifierType.WEBHOOK_DISCORD, thresholdAlert))
                .isEqualTo(DeveloperPortalChannelResult.NOT_FOUND)
        }

    @Test
    fun `sendToChannel reports failure when notifier throws`() =
        runTest {
            val throwing = notifier(NotifierType.WEBHOOK_SLACK_WORKFLOW, valid = true, error = RuntimeException("boom"))
            val sender = DeveloperPortalAlertSender(setOf(throwing))

            assertThat(sender.sendToChannel(NotifierType.WEBHOOK_SLACK_WORKFLOW, thresholdAlert))
                .isEqualTo(DeveloperPortalChannelResult.FAILED)
        }

    @Test
    fun `configuredChannels returns only valid notifiers`() =
        runTest {
            val sender =
                DeveloperPortalAlertSender(
                    setOf(
                        notifier(NotifierType.EMAIL, valid = true),
                        notifier(NotifierType.TELEGRAM, valid = false),
                        notifier(NotifierType.WEBHOOK_REST_API, valid = true),
                    ),
                )

            assertThat(sender.configuredChannels())
                .containsExactly(NotifierType.EMAIL, NotifierType.WEBHOOK_REST_API)
        }

    private fun notifier(
        type: NotifierType,
        valid: Boolean,
        result: Boolean = true,
        error: Throwable? = null,
    ): NotificationSender =
        mockk {
            every { notifierType } returns type
            coEvery { hasValidConfig() } returns valid
            if (error != null) {
                coEvery { sendNotification(any()) } throws error
            } else {
                coEvery { sendNotification(any()) } returns result
            }
        }
}
