package io.github.tfar.tohoop.android

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequest
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.tfar.tohoop.core.data.DeviceSettings
import io.github.tfar.tohoop.core.data.SessionManager
import io.github.tfar.tohoop.core.data.SmartSync
import io.github.tfar.tohoop.core.data.SummaryController
import io.github.tfar.tohoop.core.data.SummaryNotifier
import io.github.tfar.tohoop.core.data.SyncFrequency
import io.github.tfar.tohoop.core.data.SyncOutcome
import io.github.tfar.tohoop.core.data.SyncTrigger
import io.github.tfar.tohoop.core.sync.SyncFailure
import io.github.tfar.tohoop.core.sync.SyncResult
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit
import kotlin.time.Clock

/**
 * Background sync on the timer of the sync settings. [SyncTrigger.TIMER] follows all sync
 * settings (SyncPolicy). A network error asks WorkManager to retry with backoff.
 */
class SyncWorker(
    context: Context,
    params: WorkerParameters,
    private val sessions: SessionManager,
    private val notifier: SummaryNotifier,
    private val clock: Clock,
    private val settings: DeviceSettings,
    private val smart: SmartSync,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        // Smart (ADR-0024): this work runs every 15 minutes; sync only when the learned interval has passed.
        val isSmart = settings.syncFrequency.first() == SyncFrequency.SMART
        if (isSmart && !smart.backgroundSyncDue()) return Result.success()
        // Every shared folder (ADR-0017).
        val outcomes = sessions.allSessions().map { it.coordinator.sync(SyncTrigger.TIMER) }
        if (isSmart) smart.markBackgroundSync()
        // A dismissal on another device or a completion may close or change the summary (ADR-0013).
        SummaryController(sessions::allSessions, notifier, clock).refresh()
        return if (outcomes.any { it.isOffline() }) Result.retry() else Result.success()
    }
}

internal fun SyncOutcome.isOffline(): Boolean =
    ((this as? SyncOutcome.Completed)?.result as? SyncResult.Failure)?.failure is SyncFailure.RemoteUnavailable

internal object BackgroundSync {
    private const val WORK_NAME = "tohoop-background-sync"

    /**
     * Plans the periodic work for [frequency], or removes it for [SyncFrequency.MANUAL]. With
     * [onlyWhileCharging], Android runs it only while the device charges.
     */
    fun schedule(
        context: Context,
        frequency: SyncFrequency,
        onlyWhileCharging: Boolean,
    ) {
        val workManager = WorkManager.getInstance(context)
        val request = request(frequency, onlyWhileCharging)
        if (request == null) {
            workManager.cancelUniqueWork(WORK_NAME)
        } else {
            workManager.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
        }
    }

    /** The work request for the settings, or null if there is no background timer. */
    internal fun request(
        frequency: SyncFrequency,
        onlyWhileCharging: Boolean,
    ): PeriodicWorkRequest? {
        val interval = frequency.inBackground ?: return null
        val constraints =
            Constraints
                .Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .setRequiresCharging(onlyWhileCharging)
                .build()
        return PeriodicWorkRequestBuilder<SyncWorker>(interval.inWholeMinutes, TimeUnit.MINUTES)
            .setConstraints(constraints)
            .build()
    }
}
