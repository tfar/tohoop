package io.github.tfar.tohoop.android

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.tfar.tohoop.core.data.SessionManager
import io.github.tfar.tohoop.core.data.SummaryController
import io.github.tfar.tohoop.core.data.SummaryNotifier
import io.github.tfar.tohoop.core.data.SummaryScheduler
import io.github.tfar.tohoop.core.data.SyncTrigger
import java.util.concurrent.TimeUnit
import kotlin.time.Clock
import kotlin.time.Instant

/** Runs at the summary time: sync, then show or close the summary, then plan the next run (ADR-0013). */
class SummaryWorker(
    context: Context,
    params: WorkerParameters,
    private val sessions: SessionManager,
    private val notifier: SummaryNotifier,
    private val scheduler: SummaryScheduler,
    private val clock: Clock,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        // Runs on battery too, but not in battery saver mode: then the summary uses the last synced data.
        sessions.allSessions().forEach { it.coordinator.sync(SyncTrigger.DAILY_SUMMARY) }
        val controller = SummaryController(sessions::allSessions, notifier, clock)
        controller.refresh()
        scheduler.schedule(controller.nextTrigger())
        // Alarms end with a reboot; this daily run plans the next reminder again (ADR-0044).
        reminderController().refresh()
        return Result.success()
    }
}

/** Plans [SummaryWorker] with WorkManager (ADR-0013, option D1). Not exact: Doze can delay it. */
internal class WorkManagerSummaryScheduler(
    private val context: Context,
    private val clock: Clock,
) : SummaryScheduler {
    private var planned: Instant? = null

    @Synchronized
    override fun schedule(at: Instant) {
        // The foreground loop calls this every minute; enqueue only when the time changes.
        if (at == planned) return
        planned = at
        val delay = (at - clock.now()).inWholeMilliseconds.coerceAtLeast(0)
        val request = OneTimeWorkRequestBuilder<SummaryWorker>().setInitialDelay(delay, TimeUnit.MILLISECONDS).build()
        WorkManager.getInstance(context).enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.REPLACE, request)
    }

    private companion object {
        const val WORK_NAME = "tohoop-daily-summary"
    }
}
