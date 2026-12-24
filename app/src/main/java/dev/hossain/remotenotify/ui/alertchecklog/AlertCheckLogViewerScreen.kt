package dev.hossain.remotenotify.ui.alertchecklog

import android.content.ClipData
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.nativeClipboardManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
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
import dev.hossain.remotenotify.data.RemoteAlertRepository
import dev.hossain.remotenotify.model.AlertCheckLog
import dev.hossain.remotenotify.model.AlertDeliveryStatus
import dev.hossain.remotenotify.model.AlertType
import dev.hossain.remotenotify.notifier.NotifierType
import dev.hossain.remotenotify.theme.ComposeAppTheme
import dev.hossain.remotenotify.utils.formatDateTime
import dev.hossain.remotenotify.utils.formatDuration
import dev.hossain.remotenotify.utils.formatTimeElapsed
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import kotlinx.coroutines.launch
import kotlinx.parcelize.Parcelize
import timber.log.Timber
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Screen to view all the alert check logs with filtering capabilities.
 */
@Parcelize
data object AlertCheckLogViewerScreen : ParcelableScreen {
    data class State(
        val logs: List<AlertCheckLog>,
        val filteredLogs: List<AlertCheckLog>,
        val isLoading: Boolean,
        val checkIntervalMinutes: Long,
        val showTriggeredOnly: Boolean = false,
        val selectedAlertType: AlertType? = null,
        val selectedNotifierType: NotifierType? = null,
        val dateRange: Pair<Long?, Long?> = Pair(null, null),
        val eventSink: (Event) -> Unit,
    ) : CircuitUiState

    sealed interface Event : CircuitUiEvent {
        data object NavigateBack : Event

        data object ToggleTriggeredOnly : Event

        data class FilterByAlertType(
            val alertType: AlertType?,
        ) : Event

        data class FilterByNotifierType(
            val notifierType: NotifierType?,
        ) : Event

        data class FilterByDateRange(
            val startDate: Long?,
            val endDate: Long?,
        ) : Event

        data object ClearFilters : Event

        data class ExportLogs(
            val logs: List<AlertCheckLog>,
        ) : Event
    }
}

@AssistedInject
class AlertCheckLogViewerPresenter
    constructor(
        @Assisted private val navigator: Navigator,
        private val appPreferencesDataStore: AppPreferencesDataStore,
        private val remoteAlertRepository: RemoteAlertRepository,
        private val analytics: Analytics,
    ) : Presenter<AlertCheckLogViewerScreen.State> {
        @Composable
        override fun present(): AlertCheckLogViewerScreen.State {
            var isLoading by remember { mutableStateOf(true) }
            var showTriggeredOnly by rememberSaveable { mutableStateOf(false) }
            var selectedAlertType by rememberSaveable { mutableStateOf<AlertType?>(null) }
            var selectedNotifierType by rememberSaveable { mutableStateOf<NotifierType?>(null) }
            var startDate by rememberSaveable { mutableStateOf<Long?>(null) }
            var endDate by rememberSaveable { mutableStateOf<Long?>(null) }

            LaunchedImpressionEffect {
                analytics.logScreenView(AlertCheckLogViewerScreen::class)
            }

            val checkIntervalMinutes by produceState(0L) {
                appPreferencesDataStore.workerIntervalFlow.collect {
                    value = it
                }
            }

            val allLogs by produceState<List<AlertCheckLog>>(emptyList()) {
                remoteAlertRepository
                    .getAllAlertCheckLogs()
                    .collect {
                        value = it
                        isLoading = false
                    }
            }

            // Apply all filters
            val filteredLogs =
                allLogs.filter { log ->
                    val startDate = startDate
                    val endDate = endDate
                    val matchesTriggeredFilter = !showTriggeredOnly || log.deliveryStatus.isAlertTriggered
                    val matchesAlertTypeFilter = selectedAlertType == null || log.alertType == selectedAlertType
                    val matchesNotifierTypeFilter = selectedNotifierType == null || log.notifierType == selectedNotifierType
                    val matchesDateRange =
                        (startDate == null || log.checkedOn >= startDate) &&
                            (endDate == null || log.checkedOn <= endDate)

                    matchesTriggeredFilter &&
                        matchesAlertTypeFilter &&
                        matchesNotifierTypeFilter &&
                        matchesDateRange
                }

            return AlertCheckLogViewerScreen.State(
                logs = allLogs,
                filteredLogs = filteredLogs,
                isLoading = isLoading,
                checkIntervalMinutes = checkIntervalMinutes,
                showTriggeredOnly = showTriggeredOnly,
                selectedAlertType = selectedAlertType,
                selectedNotifierType = selectedNotifierType,
                dateRange = Pair(startDate, endDate),
                eventSink = { event ->
                    when (event) {
                        AlertCheckLogViewerScreen.Event.NavigateBack -> {
                            Timber.d("Navigating back from alert check logs viewer")
                            navigator.pop()
                        }

                        AlertCheckLogViewerScreen.Event.ToggleTriggeredOnly -> {
                            showTriggeredOnly = !showTriggeredOnly
                            Timber.d("Toggled triggered only filter: $showTriggeredOnly")
                        }

                        is AlertCheckLogViewerScreen.Event.FilterByAlertType -> {
                            selectedAlertType = event.alertType
                            Timber.d("Applied alert type filter: ${event.alertType}")
                        }

                        is AlertCheckLogViewerScreen.Event.FilterByNotifierType -> {
                            selectedNotifierType = event.notifierType
                            Timber.d("Applied notifier type filter: ${event.notifierType}")
                        }

                        is AlertCheckLogViewerScreen.Event.FilterByDateRange -> {
                            startDate = event.startDate
                            endDate = event.endDate
                            Timber.d("Applied date range filter: ${event.startDate} to ${event.endDate}")
                        }

                        AlertCheckLogViewerScreen.Event.ClearFilters -> {
                            Timber.d("Clearing all log filters")
                            showTriggeredOnly = false
                            selectedAlertType = null
                            selectedNotifierType = null
                            startDate = null
                            endDate = null
                        }

                        is AlertCheckLogViewerScreen.Event.ExportLogs -> {
                            Timber.d("Exporting ${event.logs.size} logs")
                            // Export functionality would be implemented here
                        }
                    }
                },
            )
        }

        @CircuitInject(AlertCheckLogViewerScreen::class, AppScope::class)
        @AssistedFactory
        interface Factory {
            fun create(navigator: Navigator): AlertCheckLogViewerPresenter
        }
    }

@OptIn(ExperimentalMaterial3Api::class)
@CircuitInject(AlertCheckLogViewerScreen::class, AppScope::class)
@Composable
fun AlertCheckLogViewerUi(
    state: AlertCheckLogViewerScreen.State,
    modifier: Modifier = Modifier,
) {
    val clipboard: Clipboard = LocalClipboard.current
    val coroutineScope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val snackbarHostState = remember { SnackbarHostState() }

    var showFilterSheet by remember { mutableStateOf(false) }
    var showDatePickerDialog by remember { mutableStateOf(false) }
    var datePickerMode by remember { mutableIntStateOf(0) } // 0 for start date, 1 for end date

    var expandedLogId by remember { mutableLongStateOf(-1L) }

    val filterSheetState =
        rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        )

    val hasActiveFilters =
        state.showTriggeredOnly ||
            state.selectedAlertType != null ||
            state.selectedNotifierType != null ||
            state.dateRange.first != null ||
            state.dateRange.second != null

    val datePickerState = rememberDatePickerState()

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Logs History")
                        if (state.filteredLogs.size != state.logs.size) {
                            Text(
                                "Showing ${state.filteredLogs.size} of ${state.logs.size}",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = {
                        state.eventSink(AlertCheckLogViewerScreen.Event.NavigateBack)
                    }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Navigate back",
                        )
                    }
                },
                actions = {
                    if (hasActiveFilters) {
                        IconButton(
                            onClick = {
                                state.eventSink(AlertCheckLogViewerScreen.Event.ClearFilters)
                            },
                        ) {
                            Icon(
                                imageVector = Icons.Default.Clear,
                                contentDescription = "Clear all filters",
                            )
                        }
                    }

                    // Filter button with badge if filters are active
                    IconButton(onClick = { showFilterSheet = true }) {
                        BadgedBox(
                            badge = {
                                if (hasActiveFilters) {
                                    Badge { }
                                }
                            },
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.filter_alt_24dp),
                                contentDescription = if (hasActiveFilters) "Filter logs (filters active)" else "Filter logs",
                                tint =
                                    if (hasActiveFilters) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                            )
                        }
                    }
                },
            )
        },
    ) { padding ->
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(padding),
        ) {
            if (state.isLoading) {
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    CircularProgressIndicator()
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        "Loading logs...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else if (state.logs.isEmpty()) {
                EmptyLogsState()
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(16.dp),
                ) {
                    item(key = "logs_summary") {
                        LogsSummaryInfo(
                            totalLogs = state.logs.size,
                            filteredLogs = state.filteredLogs.size,
                            checkIntervalMinutes = state.checkIntervalMinutes,
                            hasActiveFilters = hasActiveFilters,
                            onClearFilters = {
                                if (hasActiveFilters) {
                                    state.eventSink(AlertCheckLogViewerScreen.Event.ClearFilters)
                                }
                            },
                        )
                    }

                    item(key = "quick_filters") {
                        QuickFilterChipsRow(
                            showTriggeredOnly = state.showTriggeredOnly,
                            selectedAlertType = state.selectedAlertType,
                            onToggleTriggeredOnly = {
                                state.eventSink(AlertCheckLogViewerScreen.Event.ToggleTriggeredOnly)
                            },
                            onSelectAlertType = { alertType ->
                                val nextType = if (state.selectedAlertType == alertType) null else alertType
                                state.eventSink(AlertCheckLogViewerScreen.Event.FilterByAlertType(nextType))
                            },
                        )
                    }

                    // Active sheet-only filters display (notifier type & date range)
                    val hasSheetFilters =
                        state.selectedNotifierType != null ||
                            state.dateRange.first != null ||
                            state.dateRange.second != null
                    if (hasSheetFilters) {
                        item(key = "active_filters") {
                            ActiveFiltersSection(
                                showTriggeredOnly = false,
                                alertType = null,
                                notifierType = state.selectedNotifierType,
                                dateRange = state.dateRange,
                                onClearFilter = { filter ->
                                    when (filter) {
                                        "notifierType" -> state.eventSink(AlertCheckLogViewerScreen.Event.FilterByNotifierType(null))
                                        "dateRange" -> state.eventSink(AlertCheckLogViewerScreen.Event.FilterByDateRange(null, null))
                                    }
                                },
                                modifier = Modifier.animateItem(),
                            )
                        }
                    }

                    if (state.filteredLogs.isEmpty()) {
                        item(key = "no_matching_logs") {
                            NoMatchingLogsState(
                                onClearFilters = { state.eventSink(AlertCheckLogViewerScreen.Event.ClearFilters) },
                            )
                        }
                    } else {
                        items(
                            count = state.filteredLogs.size,
                            key = { index -> state.filteredLogs[index].id },
                        ) { index ->
                            val log = state.filteredLogs[index]
                            val isExpanded = expandedLogId == log.id

                            LogItemCard(
                                log = log,
                                isExpanded = isExpanded,
                                onClick = {
                                    expandedLogId = if (isExpanded) -1L else log.id
                                },
                                onCopyDetails = {
                                    val logDetails =
                                        buildString {
                                            append("Type: ${log.alertType.name}\n")
                                            append("Time: ${formatDateTime(log.checkedOn)}\n")
                                            append(
                                                "Status: ${
                                                    when (log.deliveryStatus) {
                                                        AlertDeliveryStatus.SENT -> "Alert Sent"
                                                        AlertDeliveryStatus.FAILED -> "Delivery Failed"
                                                        AlertDeliveryStatus.SKIPPED -> "Delivery Skipped"
                                                        AlertDeliveryStatus.UNCONFIRMED -> "Alert Triggered (Unconfirmed)"
                                                        AlertDeliveryStatus.NOT_TRIGGERED -> "Alert Not Triggered"
                                                    }
                                                }\n",
                                            )

                                            if (log.alertType == AlertType.BATTERY) {
                                                append("Battery Level: ${log.stateValue}% (Threshold: ${log.configBatteryPercentage}%)\n")
                                            } else {
                                                append("Free Storage: ${log.stateValue}GB (Threshold: ${log.configStorageMinSpaceGb}GB)\n")
                                            }

                                            if (log.deliveryStatus.isAlertTriggered && log.notifierType != null) {
                                                append("Notifier: ${log.notifierType.displayName}\n")
                                            }
                                        }
                                    clipboard.nativeClipboardManager.setPrimaryClip(ClipData.newPlainText("Log Details", logDetails))
                                    coroutineScope.launch {
                                        snackbarHostState.showSnackbar("Log details copied to clipboard")
                                    }
                                },
                            )
                        }
                    }
                }
            }

            // Show date picker dialog for date range filtering
            if (showDatePickerDialog) {
                val confirmEnabled = datePickerState.selectedDateMillis != null
                val dialogTitle = if (datePickerMode == 0) "Select Start Date" else "Select End Date"

                DatePickerDialog(
                    onDismissRequest = { showDatePickerDialog = false },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                if (datePickerMode == 0) {
                                    // Start date
                                    val startDate = datePickerState.selectedDateMillis
                                    state.eventSink(
                                        AlertCheckLogViewerScreen.Event.FilterByDateRange(
                                            startDate,
                                            state.dateRange.second,
                                        ),
                                    )
                                } else {
                                    // End date - set to end of day
                                    var endDate = datePickerState.selectedDateMillis
                                    if (endDate != null) {
                                        val calendar = Calendar.getInstance()
                                        calendar.timeInMillis = endDate
                                        calendar.set(Calendar.HOUR_OF_DAY, 23)
                                        calendar.set(Calendar.MINUTE, 59)
                                        calendar.set(Calendar.SECOND, 59)
                                        endDate = calendar.timeInMillis
                                    }
                                    state.eventSink(
                                        AlertCheckLogViewerScreen.Event.FilterByDateRange(
                                            state.dateRange.first,
                                            endDate,
                                        ),
                                    )
                                }
                                showDatePickerDialog = false
                            },
                            enabled = confirmEnabled,
                        ) {
                            Text("OK")
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { showDatePickerDialog = false }) {
                            Text("Cancel")
                        }
                    },
                    tonalElevation = 4.dp,
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = dialogTitle,
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(bottom = 16.dp),
                        )
                        DatePicker(
                            state = datePickerState,
                            showModeToggle = false,
                        )
                    }
                }
            }

            // Filter bottom sheet
            if (showFilterSheet) {
                ModalBottomSheet(
                    onDismissRequest = { showFilterSheet = false },
                    sheetState = filterSheetState,
                ) {
                    FilterBottomSheetContent(
                        currentState = state,
                        onFilterByAlertType = { alertType ->
                            state.eventSink(AlertCheckLogViewerScreen.Event.FilterByAlertType(alertType))
                        },
                        onFilterByNotifierType = { notifierType ->
                            state.eventSink(AlertCheckLogViewerScreen.Event.FilterByNotifierType(notifierType))
                        },
                        onToggleTriggeredOnly = {
                            state.eventSink(AlertCheckLogViewerScreen.Event.ToggleTriggeredOnly)
                        },
                        onSelectDateRange = { isStartDate ->
                            datePickerMode = if (isStartDate) 0 else 1
                            showDatePickerDialog = true
                        },
                        onClearFilters = {
                            state.eventSink(AlertCheckLogViewerScreen.Event.ClearFilters)
                            showFilterSheet = false
                        },
                        onClose = {
                            showFilterSheet = false
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickFilterChipsRow(
    showTriggeredOnly: Boolean,
    selectedAlertType: AlertType?,
    onToggleTriggeredOnly: () -> Unit,
    onSelectAlertType: (AlertType) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "quick_triggered") {
            FilterChip(
                selected = showTriggeredOnly,
                onClick = onToggleTriggeredOnly,
                leadingIcon =
                    if (showTriggeredOnly) {
                        {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    } else {
                        null
                    },
                label = { Text("Triggered Only") },
            )
        }

        item(key = "quick_battery") {
            val isSelected = selectedAlertType == AlertType.BATTERY
            FilterChip(
                selected = isSelected,
                onClick = { onSelectAlertType(AlertType.BATTERY) },
                leadingIcon = {
                    Icon(
                        painter = painterResource(R.drawable.battery_5_bar_24dp),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                },
                label = { Text("Battery") },
            )
        }

        item(key = "quick_storage") {
            val isSelected = selectedAlertType == AlertType.STORAGE
            FilterChip(
                selected = isSelected,
                onClick = { onSelectAlertType(AlertType.STORAGE) },
                leadingIcon = {
                    Icon(
                        painter = painterResource(R.drawable.hard_disk_24dp),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                },
                label = { Text("Storage") },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActiveFiltersSection(
    showTriggeredOnly: Boolean,
    alertType: AlertType?,
    notifierType: NotifierType?,
    dateRange: Pair<Long?, Long?>,
    modifier: Modifier = Modifier,
    onClearFilter: (String) -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0]
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp)
                .animateContentSize(
                    animationSpec =
                        spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMedium,
                        ),
                ),
    ) {
        Text(
            text = "Active Filters:",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(bottom = 4.dp),
        )

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(vertical = 4.dp),
        ) {
            // Triggered Only Filter
            AnimatedVisibility(
                visible = showTriggeredOnly,
                enter = fadeIn() + expandHorizontally(),
                exit = fadeOut() + shrinkHorizontally(),
            ) {
                FilterChip(
                    selected = true,
                    onClick = { onClearFilter("triggered") },
                    label = { Text("Triggered Only") },
                    trailingIcon = {
                        Icon(
                            imageVector = Icons.Default.Clear,
                            contentDescription = "Clear Filter",
                            modifier = Modifier.size(16.dp),
                        )
                    },
                )
            }

            // Alert Type Filter
            AnimatedVisibility(
                visible = alertType != null,
                enter = fadeIn() + expandHorizontally(),
                exit = fadeOut() + shrinkHorizontally(),
            ) {
                FilterChip(
                    selected = true,
                    onClick = { onClearFilter("alertType") },
                    label = {
                        Text(
                            when (alertType) {
                                AlertType.BATTERY -> "Battery"
                                AlertType.STORAGE -> "Storage"
                                else -> ""
                            },
                        )
                    },
                    trailingIcon = {
                        Icon(
                            imageVector = Icons.Default.Clear,
                            contentDescription = "Clear Filter",
                            modifier = Modifier.size(16.dp),
                        )
                    },
                )
            }

            // Notifier Type Filter
            AnimatedVisibility(
                visible = notifierType != null,
                enter = fadeIn() + expandHorizontally(),
                exit = fadeOut() + shrinkHorizontally(),
            ) {
                FilterChip(
                    selected = true,
                    onClick = { onClearFilter("notifierType") },
                    label = { Text(notifierType?.displayName ?: "") },
                    trailingIcon = {
                        Icon(
                            imageVector = Icons.Default.Clear,
                            contentDescription = "Clear Filter",
                            modifier = Modifier.size(16.dp),
                        )
                    },
                )
            }

            // Date Range Filter
            AnimatedVisibility(
                visible = dateRange.first != null || dateRange.second != null,
                enter = fadeIn() + expandHorizontally(),
                exit = fadeOut() + shrinkHorizontally(),
            ) {
                FilterChip(
                    selected = true,
                    onClick = { onClearFilter("dateRange") },
                    label = {
                        val dateText =
                            when {
                                dateRange.first != null && dateRange.second != null -> {
                                    "Date Range"
                                }

                                dateRange.first != null -> {
                                    "From ${
                                        SimpleDateFormat("MMM dd", locale)
                                            .format(Date(dateRange.first!!))
                                    }"
                                }

                                else -> {
                                    "Until ${
                                        SimpleDateFormat("MMM dd", locale)
                                            .format(Date(dateRange.second!!))
                                    }"
                                }
                            }
                        Text(dateText)
                    },
                    trailingIcon = {
                        Icon(
                            imageVector = Icons.Default.Clear,
                            contentDescription = "Clear Filter",
                            modifier = Modifier.size(16.dp),
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun LogItemCard(
    log: AlertCheckLog,
    isExpanded: Boolean,
    onClick: () -> Unit,
    onCopyDetails: () -> Unit,
) {
    val cardColor by animateColorAsState(
        when (log.deliveryStatus) {
            AlertDeliveryStatus.SENT -> MaterialTheme.colorScheme.errorContainer

            AlertDeliveryStatus.FAILED -> MaterialTheme.colorScheme.surfaceContainerHigh

            AlertDeliveryStatus.SKIPPED,
            AlertDeliveryStatus.UNCONFIRMED,
            AlertDeliveryStatus.NOT_TRIGGERED,
            -> MaterialTheme.colorScheme.surfaceContainerLow
        },
        label = "cardColor",
    )
    val statusText =
        when (log.deliveryStatus) {
            AlertDeliveryStatus.SENT -> {
                "Sent via ${log.notifierType?.displayName ?: "N/A"}"
            }

            AlertDeliveryStatus.FAILED -> {
                "Delivery failed via ${log.notifierType?.displayName ?: "N/A"}"
            }

            AlertDeliveryStatus.SKIPPED -> {
                "Delivery skipped (${log.notifierType?.displayName ?: "N/A"})"
            }

            AlertDeliveryStatus.UNCONFIRMED -> {
                "Triggered · Unconfirmed (${log.notifierType?.displayName ?: "N/A"})"
            }

            AlertDeliveryStatus.NOT_TRIGGERED -> {
                "Not triggered"
            }
        }
    val isEmphasizedStatus =
        log.deliveryStatus == AlertDeliveryStatus.SENT || log.deliveryStatus == AlertDeliveryStatus.FAILED
    val statusBadgeContainerColor =
        when (log.deliveryStatus) {
            AlertDeliveryStatus.SENT -> MaterialTheme.colorScheme.error.copy(alpha = 0.14f)
            AlertDeliveryStatus.FAILED -> MaterialTheme.colorScheme.errorContainer
            AlertDeliveryStatus.UNCONFIRMED -> MaterialTheme.colorScheme.tertiaryContainer
            AlertDeliveryStatus.SKIPPED -> MaterialTheme.colorScheme.secondaryContainer
            AlertDeliveryStatus.NOT_TRIGGERED -> MaterialTheme.colorScheme.surfaceContainerHighest
        }
    val statusBadgeContentColor =
        when (log.deliveryStatus) {
            AlertDeliveryStatus.SENT -> MaterialTheme.colorScheme.onErrorContainer
            AlertDeliveryStatus.FAILED -> MaterialTheme.colorScheme.onErrorContainer
            AlertDeliveryStatus.UNCONFIRMED -> MaterialTheme.colorScheme.onTertiaryContainer
            AlertDeliveryStatus.SKIPPED -> MaterialTheme.colorScheme.onSecondaryContainer
            AlertDeliveryStatus.NOT_TRIGGERED -> MaterialTheme.colorScheme.onSurfaceVariant
        }

    Card(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = cardColor),
    ) {
        ListItem(
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            content = {
                Text(
                    text =
                        when (log.alertType) {
                            AlertType.BATTERY -> "Battery Check"
                            AlertType.STORAGE -> "Storage Check"
                        },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            },
            supportingContent = {
                Column {
                    // Show configured threshold and actual value
                    Text(
                        text =
                            when (log.alertType) {
                                AlertType.BATTERY -> {
                                    "${log.stateValue}% battery (Threshold: ${log.configBatteryPercentage}%)"
                                }

                                AlertType.STORAGE -> {
                                    "${log.stateValue} GB free (Threshold: ${log.configStorageMinSpaceGb} GB)"
                                }
                            },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Checked ${formatTimeElapsed(log.checkedOn)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = statusBadgeContainerColor,
                    ) {
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.labelSmall,
                            color = statusBadgeContentColor,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }

                    AnimatedVisibility(
                        visible = isExpanded,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut(),
                    ) {
                        Column(
                            modifier = Modifier.padding(top = 8.dp),
                        ) {
                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = 4.dp),
                            )

                            Text(
                                text = "Details:",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                            )

                            Text(
                                text = "Check date: ${formatDateTime(log.checkedOn)}",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(top = 4.dp),
                            )

                            Text(
                                text = "Config created: ${formatDateTime(log.configCreatedOn)}",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(top = 2.dp),
                            )

                            TextButton(
                                onClick = onCopyDetails,
                                modifier = Modifier.align(Alignment.End),
                            ) {
                                Text("Copy Details")
                            }
                        }
                    }
                }
            },
            leadingContent = {
                Icon(
                    painter =
                        painterResource(
                            when (log.alertType) {
                                AlertType.BATTERY -> R.drawable.battery_5_bar_24dp
                                AlertType.STORAGE -> R.drawable.hard_disk_24dp
                            },
                        ),
                    contentDescription = null,
                    tint =
                        if (isEmphasizedStatus) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                )
            },
            trailingContent = {
                Icon(
                    imageVector =
                        if (isExpanded) {
                            Icons.Default.KeyboardArrowUp
                        } else {
                            Icons.Default.KeyboardArrowDown
                        },
                    contentDescription = if (isExpanded) "Collapse details" else "Expand details",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
        )
    }
}

@Composable
private fun LogsSummaryInfo(
    totalLogs: Int,
    filteredLogs: Int,
    checkIntervalMinutes: Long,
    hasActiveFilters: Boolean,
    onClearFilters: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors =
            CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer,
            ),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
        ) {
            if (checkIntervalMinutes > 0L) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.schedule_24dp),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Alerts checked every ${formatDuration(checkIntervalMinutes.toInt())}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }

            if (totalLogs > 0) {
                if (checkIntervalMinutes > 0L) {
                    Spacer(modifier = Modifier.height(8.dp))
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.format_list_bulleted_24dp),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        if (filteredLogs < totalLogs) {
                            Text(
                                text = "Showing $filteredLogs of $totalLogs logs",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        } else {
                            Text(
                                text = "Total $totalLogs logs",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    if (hasActiveFilters) {
                        TextButton(
                            onClick = onClearFilters,
                            colors =
                                ButtonDefaults.textButtonColors(
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                ),
                            modifier = Modifier.padding(start = 8.dp),
                        ) {
                            Text(
                                text = "Clear Filters",
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NoMatchingLogsState(onClearFilters: () -> Unit) {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            painter = painterResource(R.drawable.filter_alt_24dp),
            contentDescription = null,
            modifier = Modifier.size(48.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = "No Matching Logs",
            style = MaterialTheme.typography.titleMedium,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "No logs match your current filters. Try adjusting your filter criteria to see more results.",
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(16.dp))
        TextButton(onClick = onClearFilters) {
            Text("Clear All Filters")
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun PreviewAlertCheckLogViewerUi() {
    val sampleLogs =
        listOf(
            AlertCheckLog(
                id = 1L,
                checkedOn = System.currentTimeMillis() - 3600000, // 1 hour ago
                alertType = AlertType.BATTERY,
                isAlertSent = true,
                notifierType = NotifierType.EMAIL,
                stateValue = 15,
                configId = 1,
                configBatteryPercentage = 20,
                configStorageMinSpaceGb = 0,
                configCreatedOn = System.currentTimeMillis() - 86400000 * 7, // 7 days ago
            ),
            AlertCheckLog(
                id = 2L,
                checkedOn = System.currentTimeMillis() - 7200000, // 2 hours ago
                alertType = AlertType.STORAGE,
                isAlertSent = false,
                notifierType = null,
                stateValue = 20,
                configId = 2,
                configBatteryPercentage = 0,
                configStorageMinSpaceGb = 25,
                configCreatedOn = System.currentTimeMillis() - 86400000 * 5, // 5 days ago
            ),
            AlertCheckLog(
                id = 3L,
                checkedOn = System.currentTimeMillis() - 86400000, // 1 day ago
                alertType = AlertType.BATTERY,
                isAlertSent = false,
                notifierType = null,
                stateValue = 80,
                configId = 1,
                configBatteryPercentage = 20,
                configStorageMinSpaceGb = 0,
                configCreatedOn = System.currentTimeMillis() - 86400000 * 7, // 7 days ago
            ),
            AlertCheckLog(
                id = 4L,
                checkedOn = System.currentTimeMillis() - 9250000,
                alertType = AlertType.STORAGE,
                isAlertSent = true,
                notifierType = NotifierType.TELEGRAM,
                stateValue = 2,
                configId = 2,
                configBatteryPercentage = 0,
                configStorageMinSpaceGb = 25,
                configCreatedOn = System.currentTimeMillis() - 86400000 * 5, // 5 days ago
            ),
        )

    ComposeAppTheme {
        AlertCheckLogViewerUi(
            state =
                AlertCheckLogViewerScreen.State(
                    logs = sampleLogs,
                    filteredLogs = sampleLogs,
                    isLoading = false,
                    checkIntervalMinutes = 60,
                    eventSink = {},
                ),
        )
    }
}
