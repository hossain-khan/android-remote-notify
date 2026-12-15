package dev.hossain.remotenotify.worker

import android.content.Context
import dev.hossain.remotenotify.data.AppPreferencesDataStore
import dev.hossain.remotenotify.notifier.NotificationSender
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber

/**
 * Single entry point for keeping the periodic health-check worker in sync with the user's
 * configuration.
 *
 * The worker is scheduled when at least one notifier has a valid configuration, using the persisted
 * worker interval. When no notifier is usable, any previously scheduled work is cancelled.
 *
 * Call [ensureScheduled] on app startup, after configuration import, and whenever notifier
 * configuration or the worker interval changes. Repeated calls are safe because work is enqueued
 * with [androidx.work.ExistingPeriodicWorkPolicy.UPDATE].
 */
@SingleIn(AppScope::class)
@Inject
class AlertMonitoringScheduler
    constructor(
        private val context: Context,
        private val appPreferencesDataStore: AppPreferencesDataStore,
        private val notifiers: Set<@JvmSuppressWildcards NotificationSender>,
    ) {
        // Serializes the full config-read + schedule/cancel sequence so overlapping callers
        // (startup, import, presenter updates) cannot act on stale notifier state.
        private val reconcileMutex = Mutex()

        /**
         * Ensures the periodic worker matches the current notifier configuration.
         *
         * @return `true` if monitoring is scheduled, `false` if no valid notifier exists and the
         * periodic work was cancelled.
         */
        suspend fun ensureScheduled(): Boolean =
            reconcileMutex.withLock {
                val hasValidNotifier = notifiers.any { it.hasValidConfig() }
                if (!hasValidNotifier) {
                    Timber.i("No valid notifier configured; cancelling periodic health check")
                    cancelPeriodicWorkRequest(context)
                    return@withLock false
                }

                val intervalMinutes = appPreferencesDataStore.workerIntervalFlow.first()
                Timber.i("Ensuring periodic health check is scheduled with interval: $intervalMinutes minutes")
                sendPeriodicWorkRequest(context, intervalMinutes)
                true
            }
    }
