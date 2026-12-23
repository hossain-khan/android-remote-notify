package dev.hossain.remotenotify.ui.alertmediumlist

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.PreviewDynamicColors
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.slack.circuit.codegen.annotations.CircuitInject
import com.slack.circuit.runtime.CircuitUiEvent
import com.slack.circuit.runtime.CircuitUiState
import com.slack.circuit.runtime.Navigator
import com.slack.circuit.runtime.presenter.Presenter
import com.slack.circuit.runtime.rememberAnsweringNavigator
import com.slack.circuit.runtime.screen.ParcelableScreen
import com.slack.circuitx.effects.LaunchedImpressionEffect
import dev.hossain.remotenotify.R
import dev.hossain.remotenotify.analytics.Analytics
import dev.hossain.remotenotify.data.AppPreferencesDataStore
import dev.hossain.remotenotify.model.configPreviewText
import dev.hossain.remotenotify.notifier.NotificationSender
import dev.hossain.remotenotify.notifier.NotifierType
import dev.hossain.remotenotify.theme.ComposeAppTheme
import dev.hossain.remotenotify.ui.alertmediumconfig.ConfigureNotificationMediumScreen
import dev.hossain.remotenotify.worker.AlertMonitoringScheduler
import dev.hossain.remotenotify.worker.DEFAULT_PERIODIC_INTERVAL_MINUTES
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.parcelize.Parcelize
import timber.log.Timber

/**
 * Screen to list all notification mediums that allows user to configure, edit, and reset.
 * This also allows user to configure worker interval using [WorkerConfigCard].
 */
@Parcelize
data object NotificationMediumListScreen : ParcelableScreen {
    /**
     * Represents the state of the [NotificationMediumListScreen].
     */
    data class State(
        /** The interval in minutes for the background worker. */
        val workerIntervalMinutes: Long,
        /** A list of [NotifierMediumInfo] objects representing the available notification mediums. */
        val notifiers: List<NotifierMediumInfo>,
        /** A function to send events from the UI to the presenter. */
        val eventSink: (Event) -> Unit,
    ) : CircuitUiState

    /**
     * Represents information about a notification medium.
     */
    data class NotifierMediumInfo(
        /** The type of the notifier (e.g., Email, Slack). */
        val notifierType: NotifierType,
        /** The display name of the notification medium. */
        val name: String,
        /** A boolean indicating whether the notification medium is configured. */
        val isConfigured: Boolean,
        /** A preview text of the configuration, if available. */
        val configPreviewText: String? = null,
    )

    /**
     * Represents events that can occur on the [NotificationMediumListScreen].
     */
    sealed interface Event : CircuitUiEvent {
        /**
         * Event triggered when the user wants to edit the configuration of a notification medium.
         * @property notifierType The type of the notifier to edit.
         */
        data class EditMediumConfig(
            val notifierType: NotifierType,
        ) : Event

        /**
         * Event triggered when the user wants to reset the configuration of a notification medium.
         * @property notifierType The type of the notifier to reset.
         */
        data class ResetMediumConfig(
            val notifierType: NotifierType,
        ) : Event

        /**
         * Event triggered when the worker interval is updated.
         * @property minutes The new worker interval in minutes.
         */
        data class OnWorkerIntervalUpdated(
            val minutes: Long,
        ) : Event

        /**
         * Event triggered when the user wants to share feedback.
         */
        data object ShareFeedback : Event

        /**
         * Event triggered when the user wants to navigate back.
         */
        data object NavigateBack : Event
    }
}

/**
 * Presenter for the [NotificationMediumListScreen].
 *
 * @param navigator The navigator for navigating to other screens.
 * @param appPreferencesDataStore The data store for application preferences.
 * @param notifiers A set of available [NotificationSender] implementations.
 * @param analytics The analytics tracker.
 */
@AssistedInject
class NotificationMediumListPresenter
    constructor(
        @Assisted private val navigator: Navigator,
        private val appPreferencesDataStore: AppPreferencesDataStore,
        private val notifiers: Set<@JvmSuppressWildcards NotificationSender>,
        private val analytics: Analytics,
        private val alertMonitoringScheduler: AlertMonitoringScheduler,
    ) : Presenter<NotificationMediumListScreen.State> {
        // Null until the user changes the interval, so opening this screen never overwrites a
        // persisted custom interval with the default value.
        private val workerIntervalUpdates = MutableStateFlow<Long?>(null)

        @OptIn(FlowPreview::class)
        @Composable
        override fun present(): NotificationMediumListScreen.State {
            val scope = rememberCoroutineScope()
            // Use remember and mutableStateOf to make the list observable
            var notifierMediumInfoList by remember { mutableStateOf(emptyList<NotificationMediumListScreen.NotifierMediumInfo>()) }

            LaunchedImpressionEffect {
                analytics.logScreenView(NotificationMediumListScreen::class)
            }

            // Collect worker interval directly from DataStore preferences
            val workerIntervalMinutes by appPreferencesDataStore.workerIntervalFlow
                .collectAsState(initial = DEFAULT_PERIODIC_INTERVAL_MINUTES)

            // Helper function to update the list
            suspend fun updateNotifierList() {
                notifierMediumInfoList = buildNotifierMediumInfoList(notifiers)
            }

            val configureMediumNavigator =
                rememberAnsweringNavigator<ConfigureNotificationMediumScreen.ConfigurationResult>(navigator) { result ->
                    Timber.d("ConfigureNotificationMediumScreen result received: $result")
                    scope.launch {
                        if (result is ConfigureNotificationMediumScreen.ConfigurationResult.Configured) {
                            Timber.d("Notifier configured: ${result.notifierType}, ensuring monitoring is scheduled")
                        }
                        // Refresh list even on NotConfigured because test config can persist credentials before returning.
                        updateNotifierList()
                        alertMonitoringScheduler.ensureScheduled()
                    }
                }

            // Load initial state
            LaunchedEffect(Unit) {
                updateNotifierList()
            }

            LaunchedEffect(Unit) {
                // Set up debounced updates to avoid frequent worker setup
                workerIntervalUpdates
                    .filterNotNull()
                    // Wait for 1 second of inactivity
                    .debounce(1_000L)
                    .collect { minutes ->
                        Timber.d("Worker interval updated: $minutes minutes")
                        appPreferencesDataStore.saveWorkerInterval(minutes)
                        // Reconcile the schedule for every interval, including the default value
                        alertMonitoringScheduler.ensureScheduled()
                    }
            }

            return NotificationMediumListScreen.State(
                workerIntervalMinutes = workerIntervalMinutes,
                notifiers = notifierMediumInfoList,
            ) { event ->
                when (event) {
                    is NotificationMediumListScreen.Event.EditMediumConfig -> {
                        configureMediumNavigator.goTo(ConfigureNotificationMediumScreen(event.notifierType))
                    }

                    is NotificationMediumListScreen.Event.ResetMediumConfig -> {
                        scope.launch {
                            notifiers.find { it.notifierType == event.notifierType }?.clearConfig()
                            // Update the list after clearing config
                            updateNotifierList()
                            // Cancel monitoring when the last valid notifier was removed
                            alertMonitoringScheduler.ensureScheduled()
                        }
                    }

                    NotificationMediumListScreen.Event.NavigateBack -> {
                        navigator.pop()
                    }

                    is NotificationMediumListScreen.Event.OnWorkerIntervalUpdated -> {
                        workerIntervalUpdates.value = event.minutes // Trigger debounced update
                    }

                    NotificationMediumListScreen.Event.ShareFeedback -> {
                        scope.launch {
                            analytics.logSendFeedback()
                        }
                    }
                }
            }
        }

        /**
         * Factory for creating instances of [NotificationMediumListPresenter].
         */
        @CircuitInject(NotificationMediumListScreen::class, AppScope::class)
        @AssistedFactory
        interface Factory {
            /**
             * Creates an instance of [NotificationMediumListPresenter].
             * @param navigator The navigator for navigating to other screens.
             * @return An instance of [NotificationMediumListPresenter].
             */
            fun create(navigator: Navigator): NotificationMediumListPresenter
        }
    }

/**
 * Builds sorted [NotificationMediumListScreen.NotifierMediumInfo] items from [notifiers],
 * evaluating [NotificationSender.hasValidConfig] once per sender.
 */
internal suspend fun buildNotifierMediumInfoList(
    notifiers: Set<NotificationSender>,
): List<NotificationMediumListScreen.NotifierMediumInfo> =
    notifiers
        .sortedBy { it.notifierType.displayName }
        .map { sender ->
            val isConfigured = sender.hasValidConfig()
            NotificationMediumListScreen.NotifierMediumInfo(
                notifierType = sender.notifierType,
                name = sender.notifierType.displayName,
                isConfigured = isConfigured,
                configPreviewText = if (isConfigured) sender.getConfig().configPreviewText() else null,
            )
        }

/**
 * Composable function for the notification medium list UI.
 *
 * @param state The current state of the UI.
 * @param modifier The modifier to apply to the UI.
 */
@OptIn(ExperimentalMaterial3Api::class)
@CircuitInject(NotificationMediumListScreen::class, AppScope::class)
@Composable
fun NotificationMediumListUi(
    state: NotificationMediumListScreen.State,
    modifier: Modifier = Modifier,
) {
    var notifierToReset by remember { mutableStateOf<NotificationMediumListScreen.NotifierMediumInfo?>(null) }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text("Notification Mediums") },
                navigationIcon = {
                    IconButton(onClick = {
                        state.eventSink(NotificationMediumListScreen.Event.NavigateBack)
                    }) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Navigate back",
                        )
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 0.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Add a focus requester to the first item
            // This is a workaround to focus on the first item when screen is loaded
            // Otherwise the check frequency slider and share feedback was staling focus, resulting in scrolling to bottom
            item(key = "top-focus") {
                val focusRequester = remember { FocusRequester() }
                Box(
                    modifier =
                        Modifier
                            .focusRequester(focusRequester)
                            .focusable()
                            .height(1.dp),
                ) {}

                LaunchedEffect(Unit) {
                    delay(100)
                    focusRequester.requestFocus()
                }
            }
            items(
                items = state.notifiers,
                key = { it.notifierType },
            ) { notifier ->
                NotifierCard(
                    notifier = notifier,
                    onEditConfiguration = {
                        state.eventSink(
                            NotificationMediumListScreen.Event.EditMediumConfig(notifier.notifierType),
                        )
                    },
                    onResetConfiguration = {
                        notifierToReset = notifier
                    },
                )
            }
            // Add this item right after your existing notifiers items
            item(key = "worker-config") {
                WorkerConfigCard(
                    state = state,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                )
            }
            item(key = "bottom-feedback") {
                FeedbackAndRequestMediumUi {
                    state.eventSink(NotificationMediumListScreen.Event.ShareFeedback)
                }
            }
        }

        notifierToReset?.let { pendingReset ->
            AlertDialog(
                onDismissRequest = { notifierToReset = null },
                title = { Text("Reset ${pendingReset.name}?") },
                text = {
                    Text("This will clear your ${pendingReset.name} configuration and stop sending alerts through this channel.")
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            state.eventSink(
                                NotificationMediumListScreen.Event.ResetMediumConfig(pendingReset.notifierType),
                            )
                            notifierToReset = null
                        },
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    ) {
                        Text("Reset")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { notifierToReset = null }) {
                        Text("Cancel")
                    }
                },
            )
        }
    }
}

/**
 * Private composable function to display a card for a notifier medium.
 *
 * @param notifier The [NotificationMediumListScreen.NotifierMediumInfo] to display.
 * @param onEditConfiguration Callback invoked when the edit configuration action is triggered.
 * @param onResetConfiguration Callback invoked when the reset configuration action is triggered.
 * @param modifier The modifier to apply to the card.
 */
@Composable
private fun NotifierCard(
    notifier: NotificationMediumListScreen.NotifierMediumInfo,
    onEditConfiguration: () -> Unit,
    onResetConfiguration: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier =
            modifier
                .fillMaxWidth()
                .clickable(onClick = onEditConfiguration),
        colors =
            CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            ),
    ) {
        ListItem(
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            content = {
                Text(
                    text = notifier.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            },
            supportingContent = {
                if (notifier.isConfigured) {
                    Text(
                        text = notifier.configPreviewText ?: "Configured",
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                } else {
                    Text(
                        text = "Not Configured",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            },
            leadingContent = {
                Icon(
                    painter = painterResource(id = notifier.notifierType.iconResId()),
                    contentDescription = "${notifier.name} notification medium",
                    tint =
                        if (notifier.isConfigured) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    modifier = Modifier.size(28.dp),
                )
            },
            trailingContent = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AnimatedVisibility(
                        visible = notifier.isConfigured,
                        enter = fadeIn() + expandHorizontally(),
                        exit = fadeOut() + shrinkHorizontally(),
                    ) {
                        IconButton(onClick = onResetConfiguration) {
                            Icon(
                                painter = painterResource(id = R.drawable.reset_settings_24dp),
                                contentDescription = "Reset ${notifier.name} configuration",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = "Configure ${notifier.name}",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
        )
    }
}

/**
 * Private extension function to get the icon resource ID for a [NotifierType].
 *
 * @return The drawable resource ID for the icon.
 */
@DrawableRes
private fun NotifierType.iconResId(): Int =
    when (this) {
        NotifierType.EMAIL -> R.drawable.mail_24dp
        NotifierType.TELEGRAM -> R.drawable.telegram_logo_outline
        NotifierType.TWILIO -> R.drawable.twilio_logo_outline
        NotifierType.WEBHOOK_DISCORD -> R.drawable.discord_logo_outline
        NotifierType.WEBHOOK_REST_API -> R.drawable.webhook_24dp
        NotifierType.WEBHOOK_SLACK_WORKFLOW -> R.drawable.slack_logo_outline
    }

@Composable
@PreviewLightDark
@PreviewDynamicColors
private fun PreviewNotificationMediumListUi() {
    ComposeAppTheme {
        NotificationMediumListUi(
            state =
                NotificationMediumListScreen.State(
                    workerIntervalMinutes = 60,
                    notifiers =
                        listOf(
                            NotificationMediumListScreen.NotifierMediumInfo(
                                notifierType = NotifierType.EMAIL,
                                name = "Email",
                                isConfigured = true,
                                configPreviewText = "user@example.com",
                            ),
                            NotificationMediumListScreen.NotifierMediumInfo(
                                notifierType = NotifierType.WEBHOOK_SLACK_WORKFLOW,
                                name = "Slack",
                                isConfigured = false,
                            ),
                            NotificationMediumListScreen.NotifierMediumInfo(
                                notifierType = NotifierType.WEBHOOK_DISCORD,
                                name = "Discord",
                                isConfigured = true,
                                configPreviewText = "https://discord.com/api/webhooks/...",
                            ),
                            NotificationMediumListScreen.NotifierMediumInfo(
                                notifierType = NotifierType.TELEGRAM,
                                name = "Telegram",
                                isConfigured = false,
                            ),
                            NotificationMediumListScreen.NotifierMediumInfo(
                                notifierType = NotifierType.TWILIO,
                                name = "Twilio SMS",
                                isConfigured = true,
                                configPreviewText = "+1234...7890",
                            ),
                            NotificationMediumListScreen.NotifierMediumInfo(
                                notifierType = NotifierType.WEBHOOK_REST_API,
                                name = "Webhook",
                                isConfigured = false,
                            ),
                        ),
                    eventSink = {},
                ),
        )
    }
}
