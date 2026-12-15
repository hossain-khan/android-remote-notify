package dev.hossain.remotenotify.ui.devportal

import dev.hossain.remotenotify.utils.formatDateTime

/**
 * Human-readable diagnostics snapshot for the developer portal's "Copy Diagnostics" action.
 */
internal fun DeveloperPortalScreen.State.toDiagnosticsText(): String =
    buildString {
        appendLine("Remote Notify — Developer Diagnostics")
        appendLine("Build: $buildVersion")
        appendLine("Device: $deviceInfo")
        appendLine("Battery: $currentBatteryLevel%")
        appendLine("Storage: $currentStorageGb GB free / $totalStorageGb GB total")
        appendLine(
            "Configured channels: " +
                configuredChannels
                    .map { it.displayName }
                    .sorted()
                    .joinToString()
                    .ifEmpty { "none" },
        )
        appendLine("Configured alerts: $configuredAlertsCount")
        appendLine("Check logs: $totalChecks total, $triggeredAlerts triggered, $failedDeliveries failed")
        appendLine("One-time work: ${oneTimeWorkState ?: "Not scheduled"}")
        appendLine("Periodic work: ${periodicWorkState ?: "Not scheduled"}")
        lastRunTimeMs?.let { appendLine("Last check log: ${formatDateTime(it)}") }
        nextRunTimeMs?.let { appendLine("Next run: ${formatDateTime(it)}") }
        emailQuotaRemaining?.let { appendLine("Email quota remaining: $it") }
    }.trimEnd()
