package io.github.tfar.tohoop.android

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.tfar.tohoop.core.data.SessionManager
import io.github.tfar.tohoop.core.data.SessionState
import io.github.tfar.tohoop.core.data.SummaryController
import io.github.tfar.tohoop.core.data.SummaryNotifier
import io.github.tfar.tohoop.core.data.SyncOutcome
import io.github.tfar.tohoop.core.data.SyncTrigger
import io.github.tfar.tohoop.core.sync.SyncFailure
import io.github.tfar.tohoop.core.sync.SyncResult
import java.util.concurrent.TimeUnit
import kotlin.time.Clock

/**
 * Background sync. Runs as an automatic sync, so [SessionManager]'s coordinator skips it in
 * battery saver mode. A network error asks WorkManager to retry with backoff.
 */
class SyncWorker(
    context: Context,
    params: WorkerParameters,
    private val sessions: SessionManager,
    private val notifier: SummaryNotifier,
    private val clock: Clock,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val session = sessions.open() as? SessionState.Connected ?: return Result.success()
        val outcome = session.coordinator.sync(SyncTrigger.AUTOMATIC)
        // A dismissal on another device or a completion may close or change the summary (ADR-0013).
        SummaryController(session, notifier, clock).refresh()
        val failure = ((outcome as? SyncOutcome.Completed)?.result as? SyncResult.Failure)?.failure
        val offline = failure is SyncFailure.RemoteUnavailable
        return if (offline) Result.retry() else Result.success()
    }
}

internal object BackgroundSync {
    private const val WORK_NAME = "tohoop-background-sync"
    private const val INTERVAL_MINUTES = 30L

    fun schedule(context: Context) {
        val request =
            PeriodicWorkRequestBuilder<SyncWorker>(INTERVAL_MINUTES, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
    }
}
