package dev.hossain.remotenotify.ui.addalert

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.PreviewDynamicColors
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.slack.circuit.codegen.annotations.CircuitInject
import com.slack.circuit.runtime.CircuitUiEvent
import com.slack.circuit.runtime.CircuitUiState
import com.slack.circuit.runtime.Navigator
import com.slack.circuit.runtime.presenter.Presenter
import com.slack.circuit.runtime.screen.ParcelableScreen
import com.slack.circuitx.effects.LaunchedImpressionEffect
import dev.hossain.remotenotify.R
import dev.hossain.remotenotify.analytics.Analytics
import dev.hossain.remotenotify.data.AppPreferencesDataStore
import dev.hossain.remotenotify.data.EmailConfigDataStore
import dev.hossain.remotenotify.data.RemoteAlertRepository
import dev.hossain.remotenotify.model.AlertMode
import dev.hossain.remotenotify.model.AlertType
import dev.hossain.remotenotify.model.RemoteAlert
import dev.hossain.remotenotify.model.toAlertType
import dev.hossain.remotenotify.model.toIconResId
import dev.hossain.remotenotify.monitor.StorageMonitor
import dev.hossain.remotenotify.theme.ComposeAppTheme
import dev.hossain.remotenotify.utils.BatteryOptimizationHelper
import dev.hossain.remotenotify.utils.findActivity
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import kotlinx.coroutines.launch
import kotlinx.parcelize.Parcelize
import timber.log.Timber

@Parcelize
data class AddNewRemoteAlertScreen(
    val alertId: Long? = null,
) : ParcelableScreen {
    data class State(
        val isEditMode: Boolean,
        val showBatteryOptSheet: Boolean,
        val isBatteryOptimized: Boolean,
        val selectedAlertType: AlertType,
        val selectedAlertMode: AlertMode,
        val hasEmailConfigured: Boolean = false,
        val threshold: Int,
        val availableStorage: Int,
        val storageSliderMax: Int,
        val hideBatteryOptReminder: Boolean,
        val eventSink: (Event) -> Unit,
    ) : CircuitUiState

    sealed interface Event : CircuitUiEvent {
        data class SaveNotification(
            val notification: RemoteAlert,
        ) : Event

        data object NavigateBack : Event

        data object ShowBatteryOptimizationSheet : Event

        data object DismissBatteryOptimizationSheet : Event

        data object OpenBatterySettings : Event

        data object HideBatteryOptimizationReminder : Event

        data class UpdateAlertType(
            val alertType: AlertType,
        ) : Event

        data class UpdateAlertMode(
            val alertMode: AlertMode,
        ) : Event

        data class UpdateThreshold(
            val value: Int,
        ) : Event
    }
}

@AssistedInject
class AddNewRemoteAlertPresenter
    constructor(
        @Assisted private val screen: AddNewRemoteAlertScreen,
        @Assisted private val navigator: Navigator,
        private val remoteAlertRepository: RemoteAlertRepository,
        private val storageMonitor: StorageMonitor,
        private val appPreferencesDataStore: AppPreferencesDataStore,
        private val emailConfigDataStore: EmailConfigDataStore,
        private val analytics: Analytics,
    ) : Presenter<AddNewRemoteAlertScreen.State> {
        @Composable
        override fun present(): AddNewRemoteAlertScreen.State {
            val scope = rememberCoroutineScope()
            val context = LocalContext.current
            var showBatteryOptimizeSheet by remember { mutableStateOf(false) }
            var isBatteryOptimized by remember {
                mutableStateOf(BatteryOptimizationHelper.isIgnoringBatteryOptimizations(context))
            }
            var hideBatteryOptReminder by remember { mutableStateOf(false) }
            var hasEmailConfigured by remember { mutableStateOf(false) }

            val isEditMode = screen.alertId != null
            var selectedType by remember { mutableStateOf(AlertType.BATTERY) }
            var selectedMode by remember { mutableStateOf(AlertMode.THRESHOLD) }
            var threshold by remember { mutableIntStateOf(10) }
            var existingAlertId by remember { mutableStateOf<Long?>(null) }

            val availableStorage = remember { storageMonitor.getAvailableStorageInGB().toInt() }

            /**
             * Round up to nearest 10 for slider max value.
             * Ensure minimum value of 10 to accommodate slider range 1..max.
             */
            val storageSliderMax =
                remember(availableStorage) {
                    val rounded = ((availableStorage + 9) / 10) * 10
                    maxOf(rounded, 10) // Ensure at least 10 for valid range
                }

            LaunchedImpressionEffect {
                analytics.logScreenView(AddNewRemoteAlertScreen::class)
            }

            // Load existing alert data in edit mode
            LaunchedEffect(screen.alertId) {
                screen.alertId?.let { alertId ->
                    val existingAlert = remoteAlertRepository.getRemoteAlertById(alertId)
                    if (existingAlert == null) {
                        Timber.w("Alert with ID $alertId not found")
                        navigator.pop()
                        return@LaunchedEffect
                    }
                    existingAlertId = existingAlert.alertId
                    when (existingAlert) {
                        is RemoteAlert.BatteryAlert -> {
                            selectedType = AlertType.BATTERY
                            selectedMode = existingAlert.alertMode
                            threshold = existingAlert.batteryPercentage
                        }

                        is RemoteAlert.StorageAlert -> {
                            selectedType = AlertType.STORAGE
                            selectedMode = existingAlert.alertMode
                            threshold = existingAlert.storageMinSpaceGb
                        }
                    }
                }
            }

            // Update threshold if needed when switching types
            LaunchedEffect(selectedType) {
                if (selectedType == AlertType.STORAGE && threshold > storageSliderMax) {
                    threshold = storageSliderMax
                }
            }

            LaunchedEffect(Unit) {
                launch {
                    hasEmailConfigured = emailConfigDataStore.hasValidConfig()
                }
                launch {
                    appPreferencesDataStore.hideBatteryOptReminder.collect { hidden ->
                        hideBatteryOptReminder = hidden
                    }
                }
            }

            // Battery optimization observer
            DisposableEffect(Unit) {
                val activity = context.findActivity()
                val lifecycleObserver =
                    LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            isBatteryOptimized = BatteryOptimizationHelper.isIgnoringBatteryOptimizations(context)
                        }
                    }
                activity?.lifecycle?.addObserver(lifecycleObserver)

                onDispose {
                    activity?.lifecycle?.removeObserver(lifecycleObserver)
                }
            }

            return AddNewRemoteAlertScreen.State(
                isEditMode = isEditMode,
                showBatteryOptSheet = showBatteryOptimizeSheet,
                isBatteryOptimized = isBatteryOptimized,
                selectedAlertType = selectedType,
                selectedAlertMode = selectedMode,
                hasEmailConfigured = hasEmailConfigured,
                threshold = threshold,
                availableStorage = availableStorage,
                storageSliderMax = storageSliderMax,
                hideBatteryOptReminder = hideBatteryOptReminder,
            ) { event ->
                when (event) {
                    is AddNewRemoteAlertScreen.Event.SaveNotification -> {
                        scope.launch {
                            try {
                                val alertIdForUpdate = existingAlertId
                                if (isEditMode && alertIdForUpdate != null) {
                                    // Update existing alert
                                    val updatedAlert =
                                        when (event.notification) {
                                            is RemoteAlert.BatteryAlert -> {
                                                event.notification.copy(alertId = alertIdForUpdate)
                                            }

                                            is RemoteAlert.StorageAlert -> {
                                                event.notification.copy(alertId = alertIdForUpdate)
                                            }
                                        }
                                    analytics.logAlertEdited(updatedAlert.toAlertType())
                                    val rowsUpdated = remoteAlertRepository.updateRemoteAlert(updatedAlert)
                                    if (rowsUpdated == 0) {
                                        Timber.w("Alert with ID $alertIdForUpdate was not found during update")
                                    }
                                } else {
                                    // Save new alert
                                    analytics.logAlertAdded(event.notification.toAlertType())
                                    remoteAlertRepository.saveRemoteAlert(event.notification)
                                }
                                navigator.pop()
                            } catch (e: Exception) {
                                Timber.e(e, "Failed to save/update alert")
                            }
                        }
                    }

                    AddNewRemoteAlertScreen.Event.NavigateBack -> {
                        navigator.pop()
                    }

                    AddNewRemoteAlertScreen.Event.ShowBatteryOptimizationSheet -> {
                        showBatteryOptimizeSheet = true
                        scope.launch {
                            analytics.logOptimizeBatteryInfoShown()
                        }
                    }

                    AddNewRemoteAlertScreen.Event.DismissBatteryOptimizationSheet -> {
                        showBatteryOptimizeSheet = false
                    }

                    AddNewRemoteAlertScreen.Event.OpenBatterySettings -> {
                        scope.launch {
                            analytics.logOptimizeBatteryGoToSettings()
                        }
                        showBatteryOptimizeSheet = false
                        val intent =
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                data = Uri.fromParts("package", context.packageName, null)
                            }
                        context.startActivity(intent)
                    }

                    is AddNewRemoteAlertScreen.Event.UpdateAlertType -> {
                        selectedType = event.alertType
                    }

                    is AddNewRemoteAlertScreen.Event.UpdateAlertMode -> {
                        selectedMode = event.alertMode
                    }

                    is AddNewRemoteAlertScreen.Event.UpdateThreshold -> {
                        threshold = event.value
                    }

                    AddNewRemoteAlertScreen.Event.HideBatteryOptimizationReminder -> {
                        scope.launch {
                            analytics.logOptimizeBatteryIgnore()
                            appPreferencesDataStore.setHideBatteryOptReminder(true)
                        }
                    }
                }
            }
        }

        @CircuitInject(AddNewRemoteAlertScreen::class, AppScope::class)
        @AssistedFactory
        interface Factory {
            fun create(
                screen: AddNewRemoteAlertScreen,
                navigator: Navigator,
            ): AddNewRemoteAlertPresenter
        }
    }

@CircuitInject(screen = AddNewRemoteAlertScreen::class, scope = AppScope::class)
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddNewRemoteAlertUi(
    state: AddNewRemoteAlertScreen.State,
    modifier: Modifier = Modifier,
) {
    val sheetState =
        rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        )
    val screenTitle = if (state.isEditMode) "Edit Alert" else "Add New Alert"
    val buttonText = if (state.isEditMode) "Update Alert" else "Save Alert"

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(screenTitle) },
                navigationIcon = {
                    IconButton(onClick = { state.eventSink(AddNewRemoteAlertScreen.Event.NavigateBack) }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Navigate back")
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier =
                Modifier
                    .padding(innerPadding)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .verticalScroll(rememberScrollState())
                    .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Alert Type Selection
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors =
                    CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        "Alert Type",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    AlertTypeSelector(
                        selectedType = state.selectedAlertType,
                        onTypeSelected = { type ->
                            state.eventSink(AddNewRemoteAlertScreen.Event.UpdateAlertType(type))
                        },
                        modifier = Modifier.padding(top = 4.dp),
                        enabled = !state.isEditMode, // Disable alert type change in edit mode
                    )
                }
            }

            // Alert Mode Selection
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors =
                    CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        "Check Mode",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    AlertModeSelector(
                        selectedMode = state.selectedAlertMode,
                        onModeSelected = { mode ->
                            state.eventSink(AddNewRemoteAlertScreen.Event.UpdateAlertMode(mode))
                        },
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    Text(
                        text =
                            when (state.selectedAlertMode) {
                                AlertMode.THRESHOLD -> "Notifies when the level drops below your threshold"
                                AlertMode.PERIODIC -> "Sends current status on every scheduled check"
                            },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (state.selectedAlertMode == AlertMode.PERIODIC && state.hasEmailConfigured) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors =
                        CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        ),
                ) {
                    ListItem(
                        colors =
                            ListItemDefaults.colors(
                                containerColor = Color.Transparent,
                            ),
                        leadingContent = {
                            Icon(
                                imageVector = Icons.Default.Info,
                                contentDescription = null,
                                modifier = Modifier.size(24.dp),
                                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            )
                        },
                        content = {
                            Text(
                                "Email Notifications Skipped",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                            )
                        },
                        supportingContent = {
                            Text(
                                "Email notify will be skipped for Periodic check mode due to daily email quota limits (max 2/day). Other configured notification mediums will continue to receive periodic updates.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                            )
                        },
                    )
                }
            }

            // Threshold Selection
            if (state.selectedAlertMode == AlertMode.THRESHOLD) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors =
                        CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        ),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text =
                                    when (state.selectedAlertType) {
                                        AlertType.BATTERY -> "Battery Level Threshold"
                                        AlertType.STORAGE -> "Storage Space Threshold"
                                    },
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                            ) {
                                Text(
                                    text =
                                        when (state.selectedAlertType) {
                                            AlertType.BATTERY -> "${state.threshold}%"
                                            AlertType.STORAGE -> "${state.threshold} GB"
                                        },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                when (state.selectedAlertType) {
                                    AlertType.BATTERY -> "Alert when battery falls below ${state.threshold}%"
                                    AlertType.STORAGE -> "Alert when available storage is below ${state.threshold} GB"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            val thresholdRange =
                                when (state.selectedAlertType) {
                                    AlertType.BATTERY -> 5f..50f
                                    AlertType.STORAGE -> 1f..state.storageSliderMax.toFloat()
                                }
                            val thresholdSteps =
                                when (state.selectedAlertType) {
                                    AlertType.BATTERY -> 44

                                    // Total steps: (50-5) - 1 = 44 steps
                                    AlertType.STORAGE -> (state.storageSliderMax - 1) // From 1 to max, so max-1 steps
                                }
                            val thresholdSliderState =
                                remember(thresholdSteps, thresholdRange) {
                                    SliderState(
                                        value = state.threshold.toFloat(),
                                        steps = thresholdSteps,
                                        trackRange = thresholdRange,
                                    )
                                }
                            thresholdSliderState.value = state.threshold.toFloat()
                            Slider(
                                state = thresholdSliderState,
                                onValueChange = { value ->
                                    thresholdSliderState.value = value
                                    state.eventSink(AddNewRemoteAlertScreen.Event.UpdateThreshold(value.toInt()))
                                },
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text =
                                        when (state.selectedAlertType) {
                                            AlertType.BATTERY -> "5%"
                                            AlertType.STORAGE -> "1 GB"
                                        },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text =
                                        when (state.selectedAlertType) {
                                            AlertType.BATTERY -> "50%"
                                            AlertType.STORAGE -> "${state.storageSliderMax} GB"
                                        },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            // Preview Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors =
                    CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ),
            ) {
                ListItem(
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    content = {
                        Text(
                            text =
                                when (state.selectedAlertType) {
                                    AlertType.BATTERY -> {
                                        if (state.selectedAlertMode == AlertMode.PERIODIC) {
                                            "Battery Status"
                                        } else {
                                            "Battery Alert"
                                        }
                                    }

                                    AlertType.STORAGE -> {
                                        if (state.selectedAlertMode == AlertMode.PERIODIC) {
                                            "Storage Status"
                                        } else {
                                            "Storage Alert"
                                        }
                                    }
                                },
                            fontWeight = FontWeight.SemiBold,
                        )
                    },
                    supportingContent = {
                        Column {
                            Text(
                                when (state.selectedAlertType) {
                                    AlertType.BATTERY -> {
                                        if (state.selectedAlertMode == AlertMode.PERIODIC) {
                                            "Will send current battery status every configured check interval"
                                        } else {
                                            "Will notify when battery is below ${state.threshold}%"
                                        }
                                    }

                                    AlertType.STORAGE -> {
                                        if (state.selectedAlertMode == AlertMode.PERIODIC) {
                                            buildString {
                                                append("Will send current storage status every configured check interval")
                                                append(" (Currently: ${state.availableStorage}GB available)")
                                            }
                                        } else {
                                            buildString {
                                                append("Will notify when storage is below ${state.threshold}GB")
                                                append(" (Currently: ${state.availableStorage}GB available)")
                                            }
                                        }
                                    }
                                },
                            )
                            if (state.selectedAlertMode == AlertMode.THRESHOLD) {
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    "NOTE: Same alert will be sent only once every 24 hours.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                    fontStyle = FontStyle.Italic,
                                )
                            }
                        }
                    },
                    leadingContent = {
                        Icon(
                            painter = painterResource(state.selectedAlertType.toIconResId()),
                            contentDescription =
                                when (state.selectedAlertType) {
                                    AlertType.BATTERY -> "Battery alert"
                                    AlertType.STORAGE -> "Storage alert"
                                },
                        )
                    },
                )
            }

            // Save Button
            Button(
                onClick = {
                    val notification =
                        when (state.selectedAlertType) {
                            AlertType.BATTERY -> {
                                RemoteAlert.BatteryAlert(
                                    batteryPercentage = state.threshold,
                                    alertMode = state.selectedAlertMode,
                                )
                            }

                            AlertType.STORAGE -> {
                                RemoteAlert.StorageAlert(
                                    storageMinSpaceGb = state.threshold,
                                    alertMode = state.selectedAlertMode,
                                )
                            }
                        }
                    state.eventSink(AddNewRemoteAlertScreen.Event.SaveNotification(notification))
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = state.threshold > 0,
            ) {
                Text(buttonText)
            }

            // Only show card if both conditions are met
            if (!state.isBatteryOptimized && !state.hideBatteryOptReminder) {
                BatteryOptimizationCard(
                    onOptimizeClick = {
                        state.eventSink(AddNewRemoteAlertScreen.Event.ShowBatteryOptimizationSheet)
                    },
                )
                Spacer(modifier = Modifier.height(8.dp))
            }
        }

        // Show bottom sheet if needed
        if (state.showBatteryOptSheet) {
            BatteryOptimizationBottomSheet(
                sheetState = sheetState,
                onSettingsClick = {
                    state.eventSink(AddNewRemoteAlertScreen.Event.OpenBatterySettings)
                },
                onDontRemindAgain = {
                    state.eventSink(AddNewRemoteAlertScreen.Event.HideBatteryOptimizationReminder)
                    state.eventSink(AddNewRemoteAlertScreen.Event.DismissBatteryOptimizationSheet)
                },
                onDismiss = {
                    state.eventSink(AddNewRemoteAlertScreen.Event.DismissBatteryOptimizationSheet)
                },
            )
        }
    }
}

@Composable
private fun AlertTypeSelector(
    selectedType: AlertType,
    onTypeSelected: (AlertType) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    SingleChoiceSegmentedButtonRow(modifier = modifier.fillMaxWidth()) {
        AlertType.entries.forEachIndexed { index, alertType ->
            SegmentedButton(
                shape =
                    SegmentedButtonDefaults.itemShape(
                        index = index,
                        count = AlertType.entries.size,
                    ),
                icon = {
                    SegmentedButtonDefaults.Icon(active = alertType == selectedType) {
                        Icon(
                            painter =
                                painterResource(
                                    when (alertType) {
                                        AlertType.BATTERY -> R.drawable.battery_5_bar_24dp
                                        AlertType.STORAGE -> R.drawable.hard_disk_24dp
                                    },
                                ),
                            contentDescription = null, // Button text provides context
                        )
                    }
                },
                onClick = { onTypeSelected(alertType) },
                selected = alertType == selectedType,
                enabled = enabled,
            ) {
                Text(
                    when (alertType) {
                        AlertType.BATTERY -> "Battery"
                        AlertType.STORAGE -> "Storage"
                    },
                )
            }
        }
    }
}

@Composable
private fun AlertModeSelector(
    selectedMode: AlertMode,
    onModeSelected: (AlertMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    SingleChoiceSegmentedButtonRow(modifier = modifier.fillMaxWidth()) {
        AlertMode.entries.forEachIndexed { index, alertMode ->
            SegmentedButton(
                shape =
                    SegmentedButtonDefaults.itemShape(
                        index = index,
                        count = AlertMode.entries.size,
                    ),
                icon = {
                    SegmentedButtonDefaults.Icon(active = alertMode == selectedMode) {
                        Icon(
                            painter =
                                painterResource(
                                    when (alertMode) {
                                        AlertMode.THRESHOLD -> R.drawable.notification_settings_24dp
                                        AlertMode.PERIODIC -> R.drawable.schedule_24dp
                                    },
                                ),
                            contentDescription = null,
                        )
                    }
                },
                onClick = { onModeSelected(alertMode) },
                selected = alertMode == selectedMode,
            ) {
                Text(
                    when (alertMode) {
                        AlertMode.THRESHOLD -> "Threshold"
                        AlertMode.PERIODIC -> "Periodic"
                    },
                )
            }
        }
    }
}

@Composable
@PreviewLightDark
@PreviewDynamicColors
private fun PreviewAddNewRemoteAlertUi() {
    ComposeAppTheme {
        AddNewRemoteAlertUi(
            state =
                AddNewRemoteAlertScreen.State(
                    isEditMode = false,
                    showBatteryOptSheet = false,
                    isBatteryOptimized = false,
                    selectedAlertType = AlertType.BATTERY,
                    selectedAlertMode = AlertMode.THRESHOLD,
                    threshold = 10,
                    availableStorage = 56,
                    storageSliderMax = 96,
                    hideBatteryOptReminder = false,
                    eventSink = {},
                ),
        )
    }
}

@Composable
@PreviewLightDark
@PreviewDynamicColors
private fun PreviewStorageAlertUi() {
    ComposeAppTheme {
        AddNewRemoteAlertUi(
            state =
                AddNewRemoteAlertScreen.State(
                    isEditMode = false,
                    showBatteryOptSheet = false,
                    isBatteryOptimized = true,
                    selectedAlertType = AlertType.STORAGE,
                    selectedAlertMode = AlertMode.PERIODIC,
                    hasEmailConfigured = true,
                    threshold = 8,
                    availableStorage = 16,
                    storageSliderMax = 20,
                    hideBatteryOptReminder = false,
                    eventSink = {},
                ),
        )
    }
}

@Composable
@PreviewLightDark
@PreviewDynamicColors
private fun PreviewEditAlertUi() {
    ComposeAppTheme {
        AddNewRemoteAlertUi(
            state =
                AddNewRemoteAlertScreen.State(
                    isEditMode = true,
                    showBatteryOptSheet = false,
                    isBatteryOptimized = true,
                    selectedAlertType = AlertType.BATTERY,
                    selectedAlertMode = AlertMode.THRESHOLD,
                    threshold = 20,
                    availableStorage = 56,
                    storageSliderMax = 96,
                    hideBatteryOptReminder = false,
                    eventSink = {},
                ),
        )
    }
}
