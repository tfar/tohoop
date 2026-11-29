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
import androidx.work.workDataOf
import io.github.tfar.tohoop.core.data.FolderUploadScheduler
import io.github.tfar.tohoop.core.data.SessionManager
import io.github.tfar.tohoop.core.data.SyncTrigger
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit
import kotlin.time.Duration

/** Sends the local changes of one folder. WorkManager runs it even if the app closes during the wait. */
class ChangeUploadWorker(
    context: Context,
    params: WorkerParameters,
    private val sessions: SessionManager,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val folder = inputData.getString(KEY_FOLDER)
        // A removed folder has no session any more: nothing to send.
        val session = sessions.allSessions().firstOrNull { it.account.localId == folder } ?: return Result.success()
        val outcome = session.coordinator.sync(SyncTrigger.LOCAL_CHANGES)
        return if (outcome.isOffline()) Result.retry() else Result.success()
    }

    internal companion object {
        const val KEY_FOLDER = "folder"
    }
}

/**
 * Plans [ChangeUploadWorker]. A waiting upload takes later changes along. If the upload
 * already runs, a new one follows it, so a change during the sync is not left behind.
 */
internal class WorkManagerUploadScheduler(
    private val context: Context,
    private val io: CoroutineDispatcher,
) : FolderUploadScheduler {
    override suspend fun schedule(
        localId: String,
        delay: Duration,
    ) {
        withContext(io) {
            val workManager = WorkManager.getInstance(context)
            // One unique work per folder (ADR-0017), so folders do not wait for each other.
            val name = WORK_NAME + localId
            val states = workManager.getWorkInfosForUniqueWork(name).get().map { it.state }
            if (WorkInfo.State.ENQUEUED in states) return@withContext
            val request =
                OneTimeWorkRequestBuilder<ChangeUploadWorker>()
                    .setInitialDelay(delay.inWholeMilliseconds, TimeUnit.MILLISECONDS)
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                    .setInputData(workDataOf(ChangeUploadWorker.KEY_FOLDER to localId))
                    .build()
            workManager.enqueueUniqueWork(name, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
        }
    }

    private companion object {
        const val WORK_NAME = "tohoop-change-upload-"
    }
}
