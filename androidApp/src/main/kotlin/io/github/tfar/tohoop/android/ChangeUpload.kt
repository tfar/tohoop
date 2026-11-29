package io.github.tfar.tohoop.android

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.tfar.tohoop.core.data.SessionManager
import io.github.tfar.tohoop.core.data.SessionState
import io.github.tfar.tohoop.core.data.SyncTrigger
import io.github.tfar.tohoop.core.data.UploadScheduler
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit
import kotlin.time.Duration

/** Sends local changes. WorkManager runs it even if the app closes during the wait. */
class ChangeUploadWorker(
    context: Context,
    params: WorkerParameters,
    private val sessions: SessionManager,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val session = sessions.open() as? SessionState.Connected ?: return Result.success()
        val outcome = session.coordinator.sync(SyncTrigger.LOCAL_CHANGES)
        return if (outcome.isOffline()) Result.retry() else Result.success()
    }
}

/**
 * Plans [ChangeUploadWorker]. A waiting upload takes later changes along. If the upload
 * already runs, a new one follows it, so a change during the sync is not left behind.
 */
internal class WorkManagerUploadScheduler(
    private val context: Context,
    private val io: CoroutineDispatcher,
) : UploadScheduler {
    override suspend fun schedule(delay: Duration) {
        withContext(io) {
            val workManager = WorkManager.getInstance(context)
            val states = workManager.getWorkInfosForUniqueWork(WORK_NAME).get().map { it.state }
            if (WorkInfo.State.ENQUEUED in states) return@withContext
            val request =
                OneTimeWorkRequestBuilder<ChangeUploadWorker>()
                    .setInitialDelay(delay.inWholeMilliseconds, TimeUnit.MILLISECONDS)
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                    .build()
            workManager.enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
        }
    }

    private companion object {
        const val WORK_NAME = "tohoop-change-upload"
    }
}
