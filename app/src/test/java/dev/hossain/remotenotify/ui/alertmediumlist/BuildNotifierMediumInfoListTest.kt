package dev.hossain.remotenotify.ui.alertmediumlist

import com.google.common.truth.Truth.assertThat
import dev.hossain.remotenotify.model.AlertMediumConfig
import dev.hossain.remotenotify.model.configPreviewText
import dev.hossain.remotenotify.notifier.NotificationSender
import dev.hossain.remotenotify.notifier.NotifierType
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Test

class BuildNotifierMediumInfoListTest {
    @Test
    fun `buildNotifierMediumInfoList sorts by displayName and checks hasValidConfig once per sender`() =
        runTest {
            val telegramConfig = AlertMediumConfig.TelegramConfig(botToken = "123:ABC", chatId = "@alerts")
            val telegramSender =
                mockk<NotificationSender> {
                    every { notifierType } returns NotifierType.TELEGRAM
                    coEvery { hasValidConfig() } returns true
                    coEvery { getConfig() } returns telegramConfig
                }
            val emailSender =
                mockk<NotificationSender> {
                    every { notifierType } returns NotifierType.EMAIL
                    coEvery { hasValidConfig() } returns false
                }

            val result = buildNotifierMediumInfoList(setOf(telegramSender, emailSender))

            assertThat(result).hasSize(2)
            assertThat(result[0]).isEqualTo(
                NotificationMediumListScreen.NotifierMediumInfo(
                    notifierType = NotifierType.EMAIL,
                    name = NotifierType.EMAIL.displayName,
                    isConfigured = false,
                    configPreviewText = null,
                ),
            )
            assertThat(result[1]).isEqualTo(
                NotificationMediumListScreen.NotifierMediumInfo(
                    notifierType = NotifierType.TELEGRAM,
                    name = NotifierType.TELEGRAM.displayName,
                    isConfigured = true,
                    configPreviewText = telegramConfig.configPreviewText(),
                ),
            )

            coVerify(exactly = 1) { telegramSender.hasValidConfig() }
            coVerify(exactly = 1) { telegramSender.getConfig() }
            coVerify(exactly = 1) { emailSender.hasValidConfig() }
            coVerify(exactly = 0) { emailSender.getConfig() }
        }
}
