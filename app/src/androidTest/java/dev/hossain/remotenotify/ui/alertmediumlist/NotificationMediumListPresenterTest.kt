package dev.hossain.remotenotify.ui.alertmediumlist

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import com.slack.circuit.backstack.rememberSaveableBackStack
import com.slack.circuit.foundation.Circuit
import com.slack.circuit.foundation.CircuitCompositionLocals
import com.slack.circuit.foundation.NavigableCircuitContent
import com.slack.circuit.foundation.rememberCircuitNavigator
import com.slack.circuit.runtime.CircuitUiState
import com.slack.circuit.runtime.Navigator
import com.slack.circuit.runtime.presenter.Presenter
import dev.hossain.remotenotify.analytics.Analytics
import dev.hossain.remotenotify.data.AppPreferencesDataStore
import dev.hossain.remotenotify.model.AlertMediumConfig
import dev.hossain.remotenotify.model.configPreviewText
import dev.hossain.remotenotify.notifier.NotificationSender
import dev.hossain.remotenotify.notifier.NotifierType
import dev.hossain.remotenotify.ui.alertmediumconfig.ConfigureNotificationMediumScreen
import dev.hossain.remotenotify.worker.AlertMonitoringScheduler
import dev.hossain.remotenotify.worker.DEFAULT_PERIODIC_INTERVAL_MINUTES
import io.mockk.MockKAnnotations
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.impl.annotations.MockK
import io.mockk.just
import io.mockk.runs
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class NotificationMediumListPresenterTest {
    @get:Rule
    val composeRule = createComposeRule()

    @MockK
    lateinit var appPreferencesDataStore: AppPreferencesDataStore

    @MockK
    lateinit var notifier: NotificationSender

    @MockK
    lateinit var analytics: Analytics

    @MockK
    lateinit var alertMonitoringScheduler: AlertMonitoringScheduler

    private var isConfigured = false
    private val telegramConfig = AlertMediumConfig.TelegramConfig(botToken = "123456:ABC-DEF", chatId = "@alerts")

    @Before
    fun setUp() {
        MockKAnnotations.init(this)

        every { appPreferencesDataStore.workerIntervalFlow } returns flowOf(DEFAULT_PERIODIC_INTERVAL_MINUTES)
        every { notifier.notifierType } returns NotifierType.TELEGRAM
        coEvery { notifier.hasValidConfig() } answers { isConfigured }
        coEvery { notifier.getConfig() } returns telegramConfig
        coEvery { notifier.clearConfig() } just runs

        coEvery { analytics.logScreenView(any()) } just runs
        coEvery { analytics.logSendFeedback() } just runs
        coEvery { alertMonitoringScheduler.ensureScheduled() } answers { isConfigured }
    }

    @Test
    fun returningConfiguredResultRefreshesNotifierListAndSchedulesMonitoring() {
        val (getState, getConfigNavigator) = renderPresenterInNavigableContent()

        val initialInfo = getState().notifiers.single()
        assertFalse(initialInfo.isConfigured)
        assertNull(initialInfo.configPreviewText)

        composeRule.runOnIdle {
            getState().eventSink(NotificationMediumListScreen.Event.EditMediumConfig(NotifierType.TELEGRAM))
        }
        composeRule.waitForIdle()

        isConfigured = true
        composeRule.runOnIdle {
            getConfigNavigator().pop(
                result = ConfigureNotificationMediumScreen.ConfigurationResult.Configured(NotifierType.TELEGRAM),
            )
        }
        composeRule.waitForIdle()

        val updatedInfo = getState().notifiers.single()
        assertTrue(updatedInfo.isConfigured)
        assertEquals(telegramConfig.configPreviewText(), updatedInfo.configPreviewText)
        coVerify(exactly = 1) { alertMonitoringScheduler.ensureScheduled() }
    }

    @Test
    fun returningNotConfiguredResultRefreshesNotifierListAndSchedulesMonitoring() {
        val (getState, getConfigNavigator) = renderPresenterInNavigableContent()

        assertFalse(getState().notifiers.single().isConfigured)

        composeRule.runOnIdle {
            getState().eventSink(NotificationMediumListScreen.Event.EditMediumConfig(NotifierType.TELEGRAM))
        }
        composeRule.waitForIdle()

        // Simulate test-config saving valid credentials before returning NotConfigured
        isConfigured = true
        composeRule.runOnIdle {
            getConfigNavigator().pop(
                result = ConfigureNotificationMediumScreen.ConfigurationResult.NotConfigured,
            )
        }
        composeRule.waitForIdle()

        val updatedInfo = getState().notifiers.single()
        assertTrue(updatedInfo.isConfigured)
        assertEquals(telegramConfig.configPreviewText(), updatedInfo.configPreviewText)
        coVerify(exactly = 1) { alertMonitoringScheduler.ensureScheduled() }
    }

    private fun renderPresenterInNavigableContent(): Pair<() -> NotificationMediumListScreen.State, () -> Navigator> {
        var latestState by mutableStateOf<NotificationMediumListScreen.State?>(null)
        var latestConfigNavigator by mutableStateOf<Navigator?>(null)
        val circuit =
            Circuit
                .Builder()
                .addPresenter<NotificationMediumListScreen, NotificationMediumListScreen.State> { _, nav, _ ->
                    NotificationMediumListPresenter(
                        navigator = nav,
                        appPreferencesDataStore = appPreferencesDataStore,
                        notifiers = setOf(notifier),
                        analytics = analytics,
                        alertMonitoringScheduler = alertMonitoringScheduler,
                    )
                }.addUi<NotificationMediumListScreen, NotificationMediumListScreen.State> { state, _ ->
                    latestState = state
                }.addPresenter<ConfigureNotificationMediumScreen, CircuitUiState> { _, nav, _ ->
                    object : Presenter<CircuitUiState> {
                        @androidx.compose.runtime.Composable
                        override fun present(): CircuitUiState {
                            latestConfigNavigator = nav
                            return object : CircuitUiState {}
                        }
                    }
                }.addUi<ConfigureNotificationMediumScreen, CircuitUiState> { _, _ -> }
                .build()

        composeRule.setContent {
            val backStack = rememberSaveableBackStack(root = NotificationMediumListScreen)
            val navigator = rememberCircuitNavigator(backStack = backStack)
            CircuitCompositionLocals(circuit) {
                NavigableCircuitContent(
                    navigator = navigator,
                    backStack = backStack,
                )
            }
        }
        composeRule.waitForIdle()
        return Pair({ requireNotNull(latestState) }, { requireNotNull(latestConfigNavigator) })
    }
}
