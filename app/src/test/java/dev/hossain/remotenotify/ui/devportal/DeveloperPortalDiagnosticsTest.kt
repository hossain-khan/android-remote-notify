package dev.hossain.remotenotify.ui.devportal

import com.google.common.truth.Truth.assertThat
import dev.hossain.remotenotify.notifier.NotifierType
import org.junit.Test

class DeveloperPortalDiagnosticsTest {
    @Test
    fun `diagnostics text includes portal state and configured channels`() {
        val state =
            DeveloperPortalScreen.State(
                currentBatteryLevel = 42,
                currentStorageGb = 12,
                totalStorageGb = 128,
                buildVersion = "v1.26.0 (abc1234)",
                deviceInfo = "Google Pixel 7 · Android 17",
                isSimulating = false,
                simulationResult = null,
                testingChannel = null,
                isTestingAllChannels = false,
                channelTestResults = emptyMap(),
                configuredChannels = setOf(NotifierType.TELEGRAM, NotifierType.EMAIL),
                configuredAlertsCount = 3,
                totalChecks = 40,
                triggeredAlerts = 7,
                failedDeliveries = 2,
                showClearLogsDialog = false,
                isIgnoringBatteryOptimizations = true,
                showBatteryOptSheet = false,
                oneTimeWorkState = "✅ Succeeded",
                periodicWorkState = "⏳ Scheduled",
                lastRunTimeMs = 1_700_000_000_000L,
                nextRunTimeMs = 1_700_003_600_000L,
                emailQuotaRemaining = 1,
                eventSink = {},
            )

        val text = state.toDiagnosticsText()

        assertThat(text).contains("Remote Notify — Developer Diagnostics")
        assertThat(text).contains("Build: v1.26.0 (abc1234)")
        assertThat(text).contains("Device: Google Pixel 7 · Android 17")
        assertThat(text).contains("Battery: 42%")
        assertThat(text).contains("Storage: 12 GB free / 128 GB total")
        assertThat(text).contains("Configured channels: Email, Telegram")
        assertThat(text).contains("Configured alerts: 3")
        assertThat(text).contains("Check logs: 40 total, 7 triggered, 2 failed")
        assertThat(text).contains("One-time work: ✅ Succeeded")
        assertThat(text).contains("Periodic work: ⏳ Scheduled")
        assertThat(text).contains("Last check log:")
        assertThat(text).contains("Next run:")
        assertThat(text).contains("Email quota remaining: 1")
    }

    @Test
    fun `diagnostics text handles no configured channels and no work`() {
        val state =
            DeveloperPortalScreen.State(
                currentBatteryLevel = -1,
                currentStorageGb = 0,
                totalStorageGb = 10,
                buildVersion = "v1.26.0 (abc1234)",
                deviceInfo = "Unknown · Android 17",
                isSimulating = false,
                simulationResult = null,
                testingChannel = null,
                isTestingAllChannels = false,
                channelTestResults = emptyMap(),
                configuredChannels = emptySet(),
                configuredAlertsCount = 0,
                totalChecks = 0,
                triggeredAlerts = 0,
                failedDeliveries = 0,
                showClearLogsDialog = false,
                isIgnoringBatteryOptimizations = false,
                showBatteryOptSheet = false,
                oneTimeWorkState = null,
                periodicWorkState = null,
                lastRunTimeMs = null,
                nextRunTimeMs = null,
                emailQuotaRemaining = null,
                eventSink = {},
            )

        val text = state.toDiagnosticsText()

        assertThat(text).contains("Configured channels: none")
        assertThat(text).contains("One-time work: Not scheduled")
        assertThat(text).contains("Periodic work: Not scheduled")
        assertThat(text).doesNotContain("Last check log:")
        assertThat(text).doesNotContain("Email quota remaining:")
    }
}
