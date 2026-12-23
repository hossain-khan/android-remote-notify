package dev.hossain.remotenotify.ui.devportal

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Build
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.PreviewDynamicColors
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.slack.circuit.codegen.annotations.CircuitInject
import com.slack.circuit.runtime.CircuitUiEvent
import com.slack.circuit.runtime.CircuitUiState
import com.slack.circuit.runtime.Navigator
import com.slack.circuit.runtime.presenter.Presenter
import com.slack.circuit.runtime.screen.ParcelableScreen
import com.slack.circuitx.effects.LaunchedImpressionEffect
import dev.hossain.remotenotify.BuildConfig
import dev.hossain.remotenotify.analytics.Analytics
import dev.hossain.remotenotify.data.AppPreferencesDataStore
import dev.hossain.remotenotify.data.EmailQuotaManager
import dev.hossain.remotenotify.data.RemoteAlertRepository
import dev.hossain.remotenotify.model.AlertMode
import dev.hossain.remotenotify.model.RemoteAlert
import dev.hossain.remotenotify.monitor.BatteryMonitor
import dev.hossain.remotenotify.monitor.StorageMonitor
import dev.hossain.remotenotify.notifier.NotifierType
import dev.hossain.remotenotify.theme.ComposeAppTheme
import dev.hossain.remotenotify.ui.addalert.BatteryOptimizationBottomSheet
import dev.hossain.remotenotify.ui.alertchecklog.AlertCheckLogViewerScreen
import dev.hossain.remotenotify.utils.BatteryOptimizationHelper
import dev.hossain.remotenotify.utils.findActivity
import dev.hossain.remotenotify.utils.formatTimeElapsed
import dev.hossain.remotenotify.worker.DEVICE_VITALS_CHECKER_DEBUG_WORKER_ID
import dev.hossain.remotenotify.worker.DEVICE_VITALS_CHECKER_WORKER_ID
import dev.hossain.remotenotify.worker.sendOneTimeWorkRequest
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.parcelize.Parcelize
import timber.log.Timber

/**
 * Developer Portal screen for debug builds only.
 * Provides tools to test and simulate app features without waiting for actual device conditions.
 */
@Parcelize
data object DeveloperPortalScreen : ParcelableScreen {
    data class State(
        val currentBatteryLevel: Int,
        val currentStorageGb: Long,
        val totalStorageGb: Long,
        val buildVersion: String,
        val deviceInfo: String,
        val isSimulating: Boolean,
        val simulationResult: String?,
        val testingChannel: NotifierType?,
        val isTestingAllChannels: Boolean,
        val channelTestResults: Map<NotifierType, Boolean?>,
        val configuredChannels: Set<NotifierType>,
        val configuredAlertsCount: Int,
        val totalChecks: Int,
        val triggeredAlerts: Int,
        val failedDeliveries: Int,
        val showClearLogsDialog: Boolean,
        val isIgnoringBatteryOptimizations: Boolean,
        val showBatteryOptSheet: Boolean,
        val oneTimeWorkState: String?,
        val periodicWorkState: String?,
        val lastRunTimeMs: Long?,
        val nextRunTimeMs: Long?,
        val emailQuotaRemaining: Int?,
        val eventSink: (Event) -> Unit,
    ) : CircuitUiState

    sealed interface Event : CircuitUiEvent {
        data object GoBack : Event

        data class SimulateBatteryAlert(
            val simulatedLevel: Int,
        ) : Event

        data class SimulateStorageAlert(
            val simulatedStorageGb: Int,
        ) : Event

        data class SimulatePeriodicBatteryReport(
            val simulatedLevel: Int,
        ) : Event

        data class SimulatePeriodicStorageReport(
            val simulatedStorageGb: Int,
        ) : Event

        data class TestNotificationChannel(
            val channelType: NotifierType,
        ) : Event

        data object TestAllChannels : Event

        data object ResetEmailQuota : Event

        data object ClearSimulationResult : Event

        data object NavigateToAlertLogs : Event

        data object ShowClearLogsDialog : Event

        data object DismissClearLogsDialog : Event

        data object ConfirmClearLogs : Event

        data object SeedSampleLogs : Event

        data object ShowBatteryOptSheet : Event

        data object DismissBatteryOptSheet : Event

        data object ResetBatteryOptPreference : Event

        data object OpenBatterySettings : Event

        data object TriggerOneTimeWork : Event
    }
}

@AssistedInject
class DeveloperPortalPresenter
    constructor(
        @Assisted private val navigator: Navigator,
        private val analytics: Analytics,
        private val batteryMonitor: BatteryMonitor,
        private val storageMonitor: StorageMonitor,
        private val repository: RemoteAlertRepository,
        private val alertSender: DeveloperPortalAlertSender,
        private val appPreferencesDataStore: AppPreferencesDataStore,
        private val emailQuotaManager: EmailQuotaManager,
    ) : Presenter<DeveloperPortalScreen.State> {
        @Composable
        override fun present(): DeveloperPortalScreen.State {
            val context = LocalContext.current
            val scope = rememberCoroutineScope()
            var isSimulating by remember { mutableStateOf(false) }
            var simulationResult by remember { mutableStateOf<String?>(null) }
            var testingChannel by remember { mutableStateOf<NotifierType?>(null) }
            var isTestingAllChannels by remember { mutableStateOf(false) }
            var channelTestResults by remember { mutableStateOf<Map<NotifierType, Boolean?>>(emptyMap()) }
            var showClearLogsDialog by remember { mutableStateOf(false) }
            var showBatteryOptSheet by remember { mutableStateOf(false) }
            var isIgnoringBatteryOptimizations by remember {
                mutableStateOf(BatteryOptimizationHelper.isIgnoringBatteryOptimizations(context))
            }
            var oneTimeWorkState by remember { mutableStateOf<String?>(null) }
            var periodicWorkState by remember { mutableStateOf<String?>(null) }
            var lastRunTimeMs by remember { mutableStateOf<Long?>(null) }
            var nextRunTimeMs by remember { mutableStateOf<Long?>(null) }
            var emailQuotaRemaining by remember { mutableStateOf<Int?>(null) }

            LaunchedImpressionEffect {
                analytics.logScreenView(DeveloperPortalScreen::class)
            }

            // Get current device status
            val currentBatteryLevel = batteryMonitor.getBatteryLevel()
            val currentStorageGb = storageMonitor.getAvailableStorageInGB()
            // Keep the measured total (do not inflate small volumes for the slider's convenience).
            val totalStorageGb = remember { storageMonitor.getTotalStorageInGB() }
            val deviceInfo =
                remember {
                    "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL} · " +
                        "Android ${android.os.Build.VERSION.RELEASE}"
                }

            // Get configured notification channels
            var configuredChannels by remember { mutableStateOf<Set<NotifierType>>(emptySet()) }

            LaunchedEffect(Unit) {
                configuredChannels = alertSender.configuredChannels()
                emailQuotaRemaining = emailQuotaManager.getRemainingQuota()

                // Observe one-time WorkManager status
                WorkManager
                    .getInstance(context)
                    .getWorkInfosForUniqueWorkFlow(DEVICE_VITALS_CHECKER_DEBUG_WORKER_ID)
                    .collect { workInfos ->
                        oneTimeWorkState = workInfos.firstOrNull()?.let { workInfo ->
                            when (workInfo.state) {
                                WorkInfo.State.ENQUEUED -> "⏳ Enqueued"
                                WorkInfo.State.RUNNING -> "🔄 Running"
                                WorkInfo.State.SUCCEEDED -> "✅ Succeeded"
                                WorkInfo.State.FAILED -> "❌ Failed"
                                WorkInfo.State.BLOCKED -> "🚫 Blocked"
                                WorkInfo.State.CANCELLED -> "🛑 Cancelled"
                            }
                        } ?: "Not scheduled"
                        // Worker runs can consume email quota; keep the card in sync.
                        emailQuotaRemaining = emailQuotaManager.getRemainingQuota()
                    }
            }

            LaunchedEffect(Unit) {
                // Observe periodic WorkManager status, last run, and next run
                WorkManager
                    .getInstance(context)
                    .getWorkInfosForUniqueWorkFlow(DEVICE_VITALS_CHECKER_WORKER_ID)
                    .collect { workInfos ->
                        val workInfo = workInfos.firstOrNull()
                        periodicWorkState =
                            workInfo?.let {
                                when (it.state) {
                                    WorkInfo.State.ENQUEUED -> "⏳ Scheduled"
                                    WorkInfo.State.RUNNING -> "🔄 Running"
                                    else -> it.state.name
                                }
                            } ?: "Not scheduled"
                        // WorkManager clears progress when a run completes; the durable latest
                        // check-log timestamp is used for "last run" instead.
                        nextRunTimeMs =
                            workInfo?.nextScheduleTimeMillis?.takeIf {
                                it > 0L && it != Long.MAX_VALUE
                            }
                        // Periodic runs can also consume email quota.
                        emailQuotaRemaining = emailQuotaManager.getRemainingQuota()
                    }
            }

            // Refresh battery optimization status when returning from system settings.
            DisposableEffect(Unit) {
                val activity = context.findActivity()
                val observer =
                    LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            isIgnoringBatteryOptimizations =
                                BatteryOptimizationHelper.isIgnoringBatteryOptimizations(context)
                        }
                    }
                activity?.lifecycle?.addObserver(observer)
                onDispose { activity?.lifecycle?.removeObserver(observer) }
            }

            // Get accurate log statistics (not capped to the log viewer page size)
            val totalChecks by produceState(0) {
                repository.getCheckLogCount().collect { value = it }
            }
            val triggeredAlerts by produceState(0) {
                repository.getTriggeredCheckLogCount().collect { value = it }
            }
            val failedDeliveries by produceState(0) {
                repository.getFailedCheckLogCount().collect { value = it }
            }

            // Durable "last run" proxy: the latest alert check log survives worker completion.
            LaunchedEffect(Unit) {
                repository.getLatestCheckLog().collect {
                    lastRunTimeMs = it?.checkedOn
                    emailQuotaRemaining = emailQuotaManager.getRemainingQuota()
                }
            }

            // Get configured alerts count
            val configuredAlertsCount by produceState(0) {
                repository.getAllRemoteAlertFlow().collect { alerts ->
                    value = alerts.size
                }
            }

            val buildVersion =
                buildString {
                    append("v")
                    append(BuildConfig.VERSION_NAME)
                    append(" (")
                    append(BuildConfig.GIT_COMMIT_HASH)
                    append(")")
                }

            suspend fun simulateAlert(
                label: String,
                alert: RemoteAlert,
            ) {
                if (isTestingAllChannels || testingChannel != null) {
                    simulationResult = "✗ Finish the channel test before simulating an alert."
                    return
                }
                isSimulating = true
                simulationResult = null
                try {
                    Timber.d("Simulating $label")
                    val result = alertSender.sendToAll(alert)
                    simulationResult = bulkResultMessage(label, result)
                    emailQuotaRemaining = emailQuotaManager.getRemainingQuota()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Timber.e(e, "Failed to simulate $label")
                    simulationResult = "✗ Error: ${e.message}"
                } finally {
                    isSimulating = false
                }
            }

            return DeveloperPortalScreen.State(
                currentBatteryLevel = currentBatteryLevel,
                currentStorageGb = currentStorageGb,
                totalStorageGb = totalStorageGb,
                buildVersion = buildVersion,
                deviceInfo = deviceInfo,
                isSimulating = isSimulating,
                simulationResult = simulationResult,
                testingChannel = testingChannel,
                isTestingAllChannels = isTestingAllChannels,
                channelTestResults = channelTestResults,
                configuredChannels = configuredChannels,
                configuredAlertsCount = configuredAlertsCount,
                totalChecks = totalChecks,
                triggeredAlerts = triggeredAlerts,
                failedDeliveries = failedDeliveries,
                showClearLogsDialog = showClearLogsDialog,
                isIgnoringBatteryOptimizations = isIgnoringBatteryOptimizations,
                showBatteryOptSheet = showBatteryOptSheet,
                oneTimeWorkState = oneTimeWorkState,
                periodicWorkState = periodicWorkState,
                lastRunTimeMs = lastRunTimeMs,
                nextRunTimeMs = nextRunTimeMs,
                emailQuotaRemaining = emailQuotaRemaining,
            ) { event ->
                when (event) {
                    DeveloperPortalScreen.Event.GoBack -> {
                        navigator.pop()
                    }

                    is DeveloperPortalScreen.Event.SimulateBatteryAlert -> {
                        scope.launch {
                            simulateAlert(
                                label = "Battery alert",
                                alert =
                                    RemoteAlert.BatteryAlert(
                                        alertId = -1L,
                                        batteryPercentage = 20,
                                        currentBatteryLevel = event.simulatedLevel,
                                    ),
                            )
                        }
                    }

                    is DeveloperPortalScreen.Event.SimulateStorageAlert -> {
                        scope.launch {
                            simulateAlert(
                                label = "Storage alert",
                                alert =
                                    RemoteAlert.StorageAlert(
                                        alertId = -1L,
                                        storageMinSpaceGb = 10,
                                        currentStorageGb = event.simulatedStorageGb.toDouble(),
                                    ),
                            )
                        }
                    }

                    is DeveloperPortalScreen.Event.SimulatePeriodicBatteryReport -> {
                        scope.launch {
                            simulateAlert(
                                label = "Battery status report",
                                alert =
                                    RemoteAlert.BatteryAlert(
                                        alertId = -1L,
                                        batteryPercentage = 20,
                                        currentBatteryLevel = event.simulatedLevel,
                                        alertMode = AlertMode.PERIODIC,
                                    ),
                            )
                        }
                    }

                    is DeveloperPortalScreen.Event.SimulatePeriodicStorageReport -> {
                        scope.launch {
                            simulateAlert(
                                label = "Storage status report",
                                alert =
                                    RemoteAlert.StorageAlert(
                                        alertId = -1L,
                                        storageMinSpaceGb = 10,
                                        currentStorageGb = event.simulatedStorageGb.toDouble(),
                                        alertMode = AlertMode.PERIODIC,
                                    ),
                            )
                        }
                    }

                    is DeveloperPortalScreen.Event.TestNotificationChannel -> {
                        scope.launch {
                            if (isSimulating || isTestingAllChannels || testingChannel != null) {
                                simulationResult = "✗ Wait for the current test to finish."
                                return@launch
                            }
                            testingChannel = event.channelType
                            simulationResult = null
                            try {
                                val result =
                                    alertSender.sendToChannel(
                                        notifierType = event.channelType,
                                        alert = testBatteryAlert(),
                                    )
                                channelTestResults =
                                    channelTestResults + (event.channelType to (result == DeveloperPortalChannelResult.SENT))
                                simulationResult =
                                    when (result) {
                                        DeveloperPortalChannelResult.SENT -> {
                                            "✓ ${event.channelType.displayName} test sent successfully!"
                                        }

                                        DeveloperPortalChannelResult.FAILED -> {
                                            "✗ ${event.channelType.displayName} test failed"
                                        }

                                        DeveloperPortalChannelResult.NOT_CONFIGURED -> {
                                            "✗ ${event.channelType.displayName} not configured. Please set it up first."
                                        }

                                        DeveloperPortalChannelResult.NOT_FOUND -> {
                                            "✗ ${event.channelType.displayName} notifier not found"
                                        }
                                    }
                                emailQuotaRemaining = emailQuotaManager.getRemainingQuota()
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                Timber.e(e, "Failed to test channel: ${event.channelType}")
                                channelTestResults = channelTestResults + (event.channelType to false)
                                simulationResult = "✗ Error testing ${event.channelType.displayName}: ${e.message}"
                            } finally {
                                testingChannel = null
                            }
                        }
                    }

                    DeveloperPortalScreen.Event.TestAllChannels -> {
                        scope.launch {
                            if (isSimulating || testingChannel != null) {
                                simulationResult = "✗ Wait for the current test to finish."
                                return@launch
                            }
                            isTestingAllChannels = true
                            simulationResult = null
                            try {
                                val channels = alertSender.configuredChannels()
                                if (channels.isEmpty()) {
                                    simulationResult = "✗ No configured channels to test."
                                    return@launch
                                }
                                var passed = 0
                                var failed = 0
                                val results = mutableMapOf<NotifierType, Boolean?>()
                                channels.sortedBy { it.displayName }.forEach { channelType ->
                                    val result =
                                        alertSender.sendToChannel(
                                            notifierType = channelType,
                                            alert = testBatteryAlert(),
                                        )
                                    val success = result == DeveloperPortalChannelResult.SENT
                                    results[channelType] = success
                                    if (success) passed++ else failed++
                                }
                                channelTestResults = channelTestResults + results
                                simulationResult = "Channel tests: $passed passed, $failed failed"
                                emailQuotaRemaining = emailQuotaManager.getRemainingQuota()
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                Timber.e(e, "Failed to test all channels")
                                simulationResult = "✗ Error testing channels: ${e.message}"
                            } finally {
                                isTestingAllChannels = false
                            }
                        }
                    }

                    DeveloperPortalScreen.Event.ResetEmailQuota -> {
                        scope.launch {
                            try {
                                emailQuotaManager.resetQuota()
                                emailQuotaRemaining = emailQuotaManager.getRemainingQuota()
                                simulationResult = "✓ Email quota reset"
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                Timber.e(e, "Failed to reset email quota")
                                simulationResult = "✗ Failed to reset email quota: ${e.message}"
                            }
                        }
                    }

                    DeveloperPortalScreen.Event.ClearSimulationResult -> {
                        simulationResult = null
                    }

                    DeveloperPortalScreen.Event.NavigateToAlertLogs -> {
                        navigator.goTo(AlertCheckLogViewerScreen)
                    }

                    DeveloperPortalScreen.Event.ShowClearLogsDialog -> {
                        showClearLogsDialog = true
                    }

                    DeveloperPortalScreen.Event.DismissClearLogsDialog -> {
                        showClearLogsDialog = false
                    }

                    DeveloperPortalScreen.Event.ConfirmClearLogs -> {
                        scope.launch {
                            try {
                                repository.clearAlertCheckLogs()
                                simulationResult = "✓ All logs cleared successfully"
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                Timber.e(e, "Failed to clear logs")
                                simulationResult = "✗ Failed to clear logs: ${e.message}"
                            } finally {
                                showClearLogsDialog = false
                            }
                        }
                    }

                    DeveloperPortalScreen.Event.SeedSampleLogs -> {
                        scope.launch {
                            try {
                                val seededCount = repository.seedSampleAlertCheckLogs()
                                simulationResult = "✓ Seeded $seededCount sample log records"
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                Timber.e(e, "Failed to seed sample logs")
                                simulationResult = "✗ Failed to seed sample logs: ${e.message}"
                            }
                        }
                    }

                    DeveloperPortalScreen.Event.ShowBatteryOptSheet -> {
                        showBatteryOptSheet = true
                    }

                    DeveloperPortalScreen.Event.DismissBatteryOptSheet -> {
                        showBatteryOptSheet = false
                    }

                    DeveloperPortalScreen.Event.ResetBatteryOptPreference -> {
                        scope.launch {
                            try {
                                appPreferencesDataStore.setHideBatteryOptReminder(false)
                                simulationResult = "✓ Battery optimization reminder preference reset"
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                Timber.e(e, "Failed to reset preference")
                                simulationResult = "✗ Failed to reset: ${e.message}"
                            }
                        }
                    }

                    DeveloperPortalScreen.Event.OpenBatterySettings -> {
                        try {
                            val intent =
                                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                    data = Uri.fromParts("package", context.packageName, null)
                                }
                            context.startActivity(intent)
                        } catch (e: Exception) {
                            Timber.e(e, "Failed to open battery settings")
                            simulationResult = "✗ Failed to open settings: ${e.message}"
                        }
                    }

                    DeveloperPortalScreen.Event.TriggerOneTimeWork -> {
                        scope.launch {
                            try {
                                sendOneTimeWorkRequest(context)
                                simulationResult = "✓ One-time work request triggered"
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                Timber.e(e, "Failed to trigger work request")
                                simulationResult = "✗ Failed: ${e.message}"
                            }
                        }
                    }
                }
            }
        }

        @CircuitInject(DeveloperPortalScreen::class, AppScope::class)
        @AssistedFactory
        interface Factory {
            fun create(navigator: Navigator): DeveloperPortalPresenter
        }
    }

private fun testBatteryAlert(): RemoteAlert.BatteryAlert =
    RemoteAlert.BatteryAlert(
        alertId = -1L,
        batteryPercentage = 20,
        currentBatteryLevel = 15,
    )

private fun bulkResultMessage(
    label: String,
    result: DeveloperPortalBulkSendResult,
): String =
    when {
        result.sent > 0 -> {
            "✓ $label sent! ${result.sent} succeeded, ${result.failed} failed, ${result.skipped} skipped"
        }

        result.failed > 0 -> {
            "✗ No notifications sent. ${result.failed} failed, ${result.skipped} skipped"
        }

        else -> {
            "✗ No notifications sent. Configure at least one channel first."
        }
    }

@OptIn(ExperimentalMaterial3Api::class)
@CircuitInject(DeveloperPortalScreen::class, AppScope::class)
@Composable
fun DeveloperPortalUi(
    state: DeveloperPortalScreen.State,
    modifier: Modifier = Modifier,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    // Show snackbar when simulation result changes; clear it afterwards so the same message can
    // be shown again on a later attempt.
    LaunchedEffect(state.simulationResult) {
        state.simulationResult?.let { result ->
            snackbarHostState.showSnackbar(result)
            state.eventSink(DeveloperPortalScreen.Event.ClearSimulationResult)
        }
    }

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("🔧 Developer Portal") },
                navigationIcon = {
                    IconButton(onClick = {
                        state.eventSink(DeveloperPortalScreen.Event.GoBack)
                    }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Go back",
                        )
                    }
                },
            )
        },
    ) { contentPaddingValues ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(contentPaddingValues)
                    .padding(horizontal = 16.dp)
                    .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Spacer(modifier = Modifier.height(0.dp))

            // Warning banner
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors =
                    CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                    ),
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Default.Build,
                        contentDescription = "Debug Mode",
                        tint = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.size(32.dp),
                    )
                    Column(modifier = Modifier.padding(start = 16.dp)) {
                        Text(
                            text = "Debug Build Only",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        Text(
                            text = "Test alerts without waiting for actual device conditions",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                }
            }

            // Build info card
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Build Information",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Version: ${state.buildVersion}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        text = "Device: ${state.deviceInfo}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(
                        onClick = {
                            val clipboard = context.getSystemService(ClipboardManager::class.java)
                            clipboard?.setPrimaryClip(
                                ClipData.newPlainText(
                                    "Remote Notify diagnostics",
                                    state.toDiagnosticsText(),
                                ),
                            )
                            scope.launch {
                                snackbarHostState.showSnackbar("Diagnostics copied to clipboard")
                            }
                        },
                    ) {
                        Text("Copy Diagnostics")
                    }
                }
            }

            // Device Simulation Section
            DeviceSimulationCard(
                state = state,
                modifier = Modifier.fillMaxWidth(),
            )

            // Notification Channel Testing Section
            NotificationChannelTestingCard(
                state = state,
                modifier = Modifier.fillMaxWidth(),
            )

            // Alert & Log Management Section
            AlertLogManagementCard(
                state = state,
                modifier = Modifier.fillMaxWidth(),
            )

            // Battery Optimization Testing Section
            BatteryOptimizationTestingCard(
                state = state,
                modifier = Modifier.fillMaxWidth(),
            )

            // WorkManager Testing Section
            WorkManagerTestingCard(
                state = state,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    // Clear logs confirmation dialog
    if (state.showClearLogsDialog) {
        AlertDialog(
            onDismissRequest = { state.eventSink(DeveloperPortalScreen.Event.DismissClearLogsDialog) },
            title = { Text("Clear All Logs?") },
            text = {
                Text(
                    "This will permanently delete all alert check logs. This action cannot be undone.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = { state.eventSink(DeveloperPortalScreen.Event.ConfirmClearLogs) },
                ) {
                    Text("Clear", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { state.eventSink(DeveloperPortalScreen.Event.DismissClearLogsDialog) },
                ) {
                    Text("Cancel")
                }
            },
        )
    }

    // Battery optimization bottom sheet
    if (state.showBatteryOptSheet) {
        val sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden)
        BatteryOptimizationBottomSheet(
            sheetState = sheetState,
            onSettingsClick = {
                state.eventSink(DeveloperPortalScreen.Event.OpenBatterySettings)
                state.eventSink(DeveloperPortalScreen.Event.DismissBatteryOptSheet)
            },
            onDontRemindAgain = {
                // Just dismiss, don't actually set the preference in dev portal
                state.eventSink(DeveloperPortalScreen.Event.DismissBatteryOptSheet)
            },
            onDismiss = {
                state.eventSink(DeveloperPortalScreen.Event.DismissBatteryOptSheet)
            },
        )
    }
}

@Composable
private fun WorkManagerTestingCard(
    state: DeveloperPortalScreen.State,
    modifier: Modifier = Modifier,
) {
    Card(modifier = modifier) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "⚙️ WorkManager Testing",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = "Monitor periodic health checks and trigger immediate runs",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Work Status
            Text(
                text = "📊 Work Status",
                style = MaterialTheme.typography.titleSmall,
            )
            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "One-Time Work:",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = state.oneTimeWorkState ?: "Not scheduled",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.secondary,
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Periodic Work:",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = state.periodicWorkState ?: "Not scheduled",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.secondary,
                )
            }

            state.lastRunTimeMs?.let { lastRun ->
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Last check log:",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = formatTimeElapsed(lastRun),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }

            state.nextRunTimeMs?.let { nextRun ->
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Next run:",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = formatTimeElapsed(nextRun),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Testing Controls
            Text(
                text = "🧪 Testing Controls",
                style = MaterialTheme.typography.titleSmall,
            )
            Spacer(modifier = Modifier.height(8.dp))

            Button(
                onClick = { state.eventSink(DeveloperPortalScreen.Event.TriggerOneTimeWork) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("🚀 Trigger One-Time Check")
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "ℹ️ This will trigger an immediate health check. Check status above and Alert Logs to see results.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun BatteryOptimizationTestingCard(
    state: DeveloperPortalScreen.State,
    modifier: Modifier = Modifier,
) {
    Card(modifier = modifier) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "🔋 Battery Optimization Testing",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = "Test battery optimization status and controls",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Current Status
            Text(
                text = "📊 Current Status",
                style = MaterialTheme.typography.titleSmall,
            )
            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Battery Optimization:",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = if (state.isIgnoringBatteryOptimizations) "Unrestricted ✓" else "Restricted",
                    style = MaterialTheme.typography.bodyMedium,
                    color =
                        if (state.isIgnoringBatteryOptimizations) {
                            MaterialTheme.colorScheme.secondary
                        } else {
                            MaterialTheme.colorScheme.error
                        },
                )
            }

            if (!state.isIgnoringBatteryOptimizations) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "⚠️ For reliable background monitoring, disable battery optimization",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Testing Controls
            Text(
                text = "🧪 Testing Controls",
                style = MaterialTheme.typography.titleSmall,
            )
            Spacer(modifier = Modifier.height(8.dp))

            // Show Reminder Sheet button
            Button(
                onClick = { state.eventSink(DeveloperPortalScreen.Event.ShowBatteryOptSheet) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Show Reminder Sheet")
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Reset Preference button
            Button(
                onClick = { state.eventSink(DeveloperPortalScreen.Event.ResetBatteryOptPreference) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Reset 'Don't Remind' Preference")
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Open Settings button
            Button(
                onClick = { state.eventSink(DeveloperPortalScreen.Event.OpenBatterySettings) },
                modifier = Modifier.fillMaxWidth(),
                colors =
                    androidx.compose.material3.ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ),
            ) {
                Text("⚙️ Open App Battery Settings")
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "ℹ️ Status refreshes when you return from system settings",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun NotificationChannelTestingCard(
    state: DeveloperPortalScreen.State,
    modifier: Modifier = Modifier,
) {
    Card(modifier = modifier) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "📣 Notification Channel Testing",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = "Test each notification channel individually",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Derive from the enum so new channels automatically show up
            val allChannels = NotifierType.entries.map { it to it.icon() }

            Button(
                onClick = { state.eventSink(DeveloperPortalScreen.Event.TestAllChannels) },
                enabled =
                    state.configuredChannels.isNotEmpty() &&
                        !state.isTestingAllChannels &&
                        !state.isSimulating &&
                        state.testingChannel == null,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (state.isTestingAllChannels) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp))
                } else {
                    Text("Test All Configured Channels")
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            allChannels.forEach { (channelType, icon) ->
                val isConfigured = state.configuredChannels.contains(channelType)
                val isTesting = state.testingChannel == channelType
                val testResult = state.channelTestResults[channelType]

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "$icon ${channelType.displayName}",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Spacer(modifier = Modifier.padding(4.dp))
                            if (!isConfigured) {
                                Text(
                                    text = "Not configured",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }

                        // Show test result
                        testResult?.let { success ->
                            Text(
                                text = if (success) "✓ Test passed" else "✗ Test failed",
                                style = MaterialTheme.typography.bodySmall,
                                color =
                                    if (success) {
                                        MaterialTheme.colorScheme.secondary
                                    } else {
                                        MaterialTheme.colorScheme.error
                                    },
                            )
                        }
                    }

                    Button(
                        onClick = {
                            state.eventSink(
                                DeveloperPortalScreen.Event.TestNotificationChannel(channelType),
                            )
                        },
                        enabled =
                            isConfigured &&
                                state.testingChannel == null &&
                                !state.isSimulating &&
                                !state.isTestingAllChannels,
                        modifier = Modifier.padding(start = 8.dp),
                    ) {
                        if (isTesting) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp))
                        } else {
                            Text("Test")
                        }
                    }
                }

                if (channelType != allChannels.last().first) {
                    Spacer(modifier = Modifier.height(8.dp))
                }
            }

            if (state.configuredChannels.isEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "⚠️ No channels configured. Set up at least one to test.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Email quota remaining today:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = state.emailQuotaRemaining?.toString() ?: "—",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            TextButton(
                onClick = { state.eventSink(DeveloperPortalScreen.Event.ResetEmailQuota) },
                enabled = state.configuredChannels.contains(NotifierType.EMAIL),
            ) {
                Text("Reset Email Quota")
            }
        }
    }
}

private fun NotifierType.icon(): String =
    when (this) {
        NotifierType.EMAIL -> "📧"
        NotifierType.TELEGRAM -> "📱"
        NotifierType.TWILIO -> "📞"
        NotifierType.WEBHOOK_SLACK_WORKFLOW -> "💬"
        NotifierType.WEBHOOK_DISCORD -> "🎮"
        NotifierType.WEBHOOK_REST_API -> "🔗"
    }

@Composable
private fun AlertLogManagementCard(
    state: DeveloperPortalScreen.State,
    modifier: Modifier = Modifier,
) {
    Card(modifier = modifier) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "📋 Alert Configuration & Logs",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = "Overview of configured alerts and check history",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Alert Configuration Stats
            Text(
                text = "🔔 Configured Alerts",
                style = MaterialTheme.typography.titleSmall,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Active Alerts:",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "${state.configuredAlertsCount}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Log Statistics
            Text(
                text = "📊 Log Statistics",
                style = MaterialTheme.typography.titleSmall,
            )
            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Total Checks:",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "${state.totalChecks}",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Alerts Triggered:",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "${state.triggeredAlerts}",
                    style = MaterialTheme.typography.bodyMedium,
                    color =
                        if (state.triggeredAlerts > 0) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Failed Deliveries:",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "${state.failedDeliveries}",
                    style = MaterialTheme.typography.bodyMedium,
                    color =
                        if (state.failedDeliveries > 0) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Action Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = { state.eventSink(DeveloperPortalScreen.Event.NavigateToAlertLogs) },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("View All Logs")
                }

                Button(
                    onClick = { state.eventSink(DeveloperPortalScreen.Event.ShowClearLogsDialog) },
                    enabled = state.totalChecks > 0,
                    modifier = Modifier.weight(1f),
                    colors =
                        androidx.compose.material3.ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        ),
                ) {
                    Text("Clear Logs")
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            OutlinedButton(
                onClick = { state.eventSink(DeveloperPortalScreen.Event.SeedSampleLogs) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Seed Sample Logs")
            }

            if (state.totalChecks == 0) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "ℹ️ No check logs yet. Logs will appear after health checks run.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun DeviceSimulationCard(
    state: DeveloperPortalScreen.State,
    modifier: Modifier = Modifier,
) {
    var batterySliderValue by remember { mutableFloatStateOf(state.currentBatteryLevel.toFloat()) }
    var storageSliderValue by remember { mutableFloatStateOf(state.currentStorageGb.toFloat()) }

    Card(modifier = modifier) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "📱 Device Simulation",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = "Test notifications with simulated values",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Battery Simulation
            Text(
                text = "🔋 Battery Level",
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                text = "Simulated: ${batterySliderValue.toInt()}% (Actual: ${state.currentBatteryLevel}%)",
                style = MaterialTheme.typography.bodyMedium,
            )
            val batterySliderState =
                remember {
                    SliderState(
                        value = batterySliderValue,
                        trackRange = 0f..100f,
                    )
                }
            batterySliderState.value = batterySliderValue
            Slider(
                state = batterySliderState,
                onValueChange = {
                    batterySliderState.value = it
                    batterySliderValue = it
                },
                enabled = !state.isSimulating,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("0%", style = MaterialTheme.typography.bodySmall)
                Text("100%", style = MaterialTheme.typography.bodySmall)
            }

            Spacer(modifier = Modifier.height(8.dp))

            Button(
                onClick = {
                    state.eventSink(
                        DeveloperPortalScreen.Event.SimulateBatteryAlert(batterySliderValue.toInt()),
                    )
                },
                modifier = Modifier.fillMaxWidth(),
                enabled =
                    !state.isSimulating &&
                        state.testingChannel == null &&
                        !state.isTestingAllChannels,
            ) {
                if (state.isSimulating) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp))
                } else {
                    Text("Simulate Battery Alert")
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Button(
                onClick = {
                    state.eventSink(
                        DeveloperPortalScreen.Event.SimulatePeriodicBatteryReport(batterySliderValue.toInt()),
                    )
                },
                modifier = Modifier.fillMaxWidth(),
                enabled =
                    !state.isSimulating &&
                        state.testingChannel == null &&
                        !state.isTestingAllChannels,
            ) {
                Text("Send Battery Status Report")
            }

            Spacer(modifier = Modifier.height(24.dp))

            // Storage Simulation
            Text(
                text = "💾 Storage Space",
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                text = "Simulated: ${storageSliderValue.toInt()} GB (Actual: ${state.currentStorageGb} GB)",
                style = MaterialTheme.typography.bodyMedium,
            )
            val storageRange = 1f..maxOf(state.totalStorageGb, 1L).toFloat()
            val storageSliderState =
                remember(storageRange) {
                    SliderState(
                        value = storageSliderValue,
                        trackRange = storageRange,
                    )
                }
            storageSliderState.value = storageSliderValue
            Slider(
                state = storageSliderState,
                onValueChange = {
                    storageSliderState.value = it
                    storageSliderValue = it
                },
                enabled = !state.isSimulating,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("1 GB", style = MaterialTheme.typography.bodySmall)
                Text("${state.totalStorageGb} GB", style = MaterialTheme.typography.bodySmall)
            }

            Spacer(modifier = Modifier.height(8.dp))

            Button(
                onClick = {
                    state.eventSink(
                        DeveloperPortalScreen.Event.SimulateStorageAlert(storageSliderValue.toInt()),
                    )
                },
                modifier = Modifier.fillMaxWidth(),
                enabled =
                    !state.isSimulating &&
                        state.testingChannel == null &&
                        !state.isTestingAllChannels,
            ) {
                if (state.isSimulating) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp))
                } else {
                    Text("Simulate Storage Alert")
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Button(
                onClick = {
                    state.eventSink(
                        DeveloperPortalScreen.Event.SimulatePeriodicStorageReport(storageSliderValue.toInt()),
                    )
                },
                modifier = Modifier.fillMaxWidth(),
                enabled =
                    !state.isSimulating &&
                        state.testingChannel == null &&
                        !state.isTestingAllChannels,
            ) {
                Text("Send Storage Status Report")
            }

            if (state.isSimulating) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "⏳ Sending notifications...",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
@PreviewLightDark
@PreviewDynamicColors
private fun DeveloperPortalScreenPreview() {
    val sampleState =
        DeveloperPortalScreen.State(
            currentBatteryLevel = 75,
            currentStorageGb = 45,
            totalStorageGb = 128,
            buildVersion = "v1.26.0 (abc1234)",
            deviceInfo = "Google Pixel 7 · Android 17",
            isSimulating = false,
            simulationResult = null,
            testingChannel = null,
            isTestingAllChannels = false,
            channelTestResults =
                mapOf(
                    NotifierType.EMAIL to true,
                    NotifierType.TELEGRAM to false,
                ),
            configuredChannels =
                setOf(
                    NotifierType.EMAIL,
                    NotifierType.TELEGRAM,
                    NotifierType.WEBHOOK_SLACK_WORKFLOW,
                ),
            configuredAlertsCount = 3,
            totalChecks = 45,
            triggeredAlerts = 8,
            failedDeliveries = 2,
            showClearLogsDialog = false,
            isIgnoringBatteryOptimizations = true,
            showBatteryOptSheet = false,
            oneTimeWorkState = "✅ Succeeded",
            periodicWorkState = "⏳ Scheduled",
            lastRunTimeMs = System.currentTimeMillis() - 60_000,
            nextRunTimeMs = System.currentTimeMillis() + 3_600_000,
            emailQuotaRemaining = 1,
            eventSink = {},
        )
    ComposeAppTheme {
        DeveloperPortalUi(state = sampleState)
    }
}
