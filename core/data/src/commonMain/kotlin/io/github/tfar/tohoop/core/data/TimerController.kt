package io.github.tfar.tohoop.core.data

import io.github.tfar.tohoop.core.model.TaskId
import io.github.tfar.tohoop.core.model.TimeTracking
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Instant

/** My timer in one folder, for a system notification (ADR-0053 outcome). */
public data class ActiveTimer(
    val folder: String,
    val task: TaskId,
    val title: String,
    /** The start of the running stretch; null while paused. */
    val runningSince: Instant?,
    /** The time of the session before [runningSince]. */
    val before: Duration,
)

/** Shows my running or paused timer outside the app, or removes it for null. */
public fun interface TimerNotifier {
    public suspend fun show(timer: ActiveTimer?)
}

/**
 * Keeps the timer notification in step with the data: the first folder with my timer, else
 * none. Pause, Resume and Finish from the notification run here (ADR-0053).
 */
public class TimerController(
    private val sessions: suspend () -> List<SessionState.Connected>,
    private val notifier: TimerNotifier,
    private val clock: Clock,
) {
    private var shown: ActiveTimer? = null
    private var started = false

    public suspend fun refresh() {
        val timer = current()
        if (!started || timer != shown) notifier.show(timer)
        shown = timer
        started = true
    }

    public suspend fun pause(folder: String) {
        session(folder)?.commands?.time?.pause(clock.now())
        refresh()
    }

    public suspend fun resume(
        folder: String,
        task: TaskId,
    ) {
        session(folder)?.commands?.time?.start(task, clock.now())
        refresh()
    }

    public suspend fun finish(
        folder: String,
        task: TaskId,
    ) {
        session(folder)?.commands?.time?.finish(task, clock.now())
        refresh()
    }

    private suspend fun session(folder: String) = sessions().firstOrNull { it.account.localId == folder }

    private suspend fun current(): ActiveTimer? {
        val now = clock.now()
        return sessions().firstNotNullOfOrNull { session ->
            val view = session.coordinator.view.value
            TimeTracking.timer(view.tasks.values, view.completions, session.account.userId, now)?.let { timer ->
                val running = timer.running
                ActiveTimer(
                    folder = session.account.localId,
                    task = timer.task.id,
                    title = timer.task.title,
                    runningSince = running?.start,
                    before = timer.elapsed - (running?.length(now) ?: Duration.ZERO),
                )
            }
        }
    }
}
