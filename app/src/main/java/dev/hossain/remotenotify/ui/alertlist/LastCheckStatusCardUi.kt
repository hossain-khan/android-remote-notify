package dev.hossain.remotenotify.ui.alertlist

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.tooling.preview.PreviewDynamicColors
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import dev.hossain.remotenotify.R
import dev.hossain.remotenotify.model.AlertCheckLog
import dev.hossain.remotenotify.model.AlertDeliveryStatus
import dev.hossain.remotenotify.model.AlertType
import dev.hossain.remotenotify.model.WorkerStatus
import dev.hossain.remotenotify.model.toIconResId
import dev.hossain.remotenotify.notifier.NotifierType
import dev.hossain.remotenotify.theme.ComposeAppTheme
import dev.hossain.remotenotify.utils.formatTimeElapsed
import dev.hossain.remotenotify.utils.toTitleCase

@Composable
internal fun LastCheckStatusCardUi(
    lastCheckLog: AlertCheckLog?,
    workerStatus: WorkerStatus?,
    modifier: Modifier = Modifier,
    onViewAllLogs: () -> Unit = {},
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
        ) {
            Text(
                text = "Last Check Status",
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(modifier = Modifier.height(8.dp))

            if (lastCheckLog == null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.pending_actions_24dp),
                        contentDescription = "Pending check",
                        modifier = Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "No checks have been performed yet",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        painter = painterResource(lastCheckLog.alertType.toIconResId()),
                        contentDescription =
                            when (lastCheckLog.alertType) {
                                AlertType.BATTERY -> "Battery alert"
                                AlertType.STORAGE -> "Storage alert"
                            },
                        modifier = Modifier.size(20.dp),
                        tint =
                            if (lastCheckLog.deliveryStatus == AlertDeliveryStatus.SENT ||
                                lastCheckLog.deliveryStatus == AlertDeliveryStatus.FAILED
                            ) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        /*Text(
                            text = when (lastCheckLog.alertType) {
                                AlertType.BATTERY -> "Battery: ${lastCheckLog.alertStateValue}%"
                                AlertType.STORAGE -> "Storage: ${lastCheckLog.alertStateValue}GB"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                        )*/
                        Text(
                            text = "Alert checked ${formatTimeElapsed(lastCheckLog.checkedOn)}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        when (lastCheckLog.deliveryStatus) {
                            AlertDeliveryStatus.SENT -> {
                                Text(
                                    text = "Alert sent",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }

                            AlertDeliveryStatus.FAILED -> {
                                Text(
                                    text = "Alert delivery failed",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }

                            AlertDeliveryStatus.UNCONFIRMED -> {
                                Text(
                                    text = "Alert triggered (delivery unconfirmed)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }

                            AlertDeliveryStatus.SKIPPED, AlertDeliveryStatus.NOT_TRIGGERED -> {
                                // No status text is shown for skipped or non-triggered checks.
                            }
                        }
                    }
                }
            }

            // Show worker status
            workerStatus?.let { status ->
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.schedule_24dp),
                        contentDescription = "Worker schedule",
                        modifier = Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text =
                            status.nextRunTimeMs?.let { nextRunMs ->
                                "Next check ${formatTimeElapsed(nextRunMs)}"
                            } ?: "Monitoring ${status.state.toTitleCase().lowercase()}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                FilledTonalButton(
                    onClick = onViewAllLogs,
                    colors =
                        ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        ),
                ) {
                    Text("View All Logs")
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
@PreviewLightDark
@PreviewDynamicColors
private fun PreviewLastCheckStatusCard() {
    ComposeAppTheme {
        Surface {
            Column {
                LastCheckStatusCardUi(
                    lastCheckLog =
                        AlertCheckLog(
                            id = 1L,
                            checkedOn = System.currentTimeMillis() - 300_000, // 5 minutes ago
                            alertType = AlertType.BATTERY,
                            isAlertSent = true,
                            notifierType = NotifierType.TELEGRAM,
                            stateValue = 12,
                            configId = 1L,
                            configBatteryPercentage = 20,
                            configStorageMinSpaceGb = 0,
                            configCreatedOn = System.currentTimeMillis() - 86400000, // 1 day ago
                        ),
                    workerStatus =
                        WorkerStatus(
                            state = "RUNNING",
                            nextRunTimeMs = System.currentTimeMillis() + 3990_000,
                            lastRunTimeMs = System.currentTimeMillis(),
                        ),
                )

                Spacer(modifier = Modifier.height(16.dp))

                LastCheckStatusCardUi(
                    lastCheckLog =
                        AlertCheckLog(
                            id = 2L,
                            checkedOn = System.currentTimeMillis() - 300_000, // 5 minutes ago
                            alertType = AlertType.STORAGE,
                            isAlertSent = true,
                            notifierType = NotifierType.WEBHOOK_REST_API,
                            stateValue = 12,
                            configId = 1L,
                            configBatteryPercentage = 0,
                            configStorageMinSpaceGb = 16,
                            configCreatedOn = System.currentTimeMillis() - 86400000, // 1 day ago
                        ),
                    workerStatus =
                        WorkerStatus(
                            state = "RUNNING",
                            nextRunTimeMs = System.currentTimeMillis() + 3600_000,
                            lastRunTimeMs = System.currentTimeMillis() - 60_00_000,
                        ),
                )

                Spacer(modifier = Modifier.height(16.dp))

                LastCheckStatusCardUi(
                    lastCheckLog = null,
                    workerStatus = null,
                )
            }
        }
    }
}
