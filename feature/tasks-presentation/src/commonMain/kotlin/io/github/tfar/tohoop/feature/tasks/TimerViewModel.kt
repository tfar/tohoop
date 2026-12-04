package io.github.tfar.tohoop.feature.tasks

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tfar.tohoop.core.data.SessionState
import io.github.tfar.tohoop.core.data.minuteTicker
import io.github.tfar.tohoop.core.model.TaskId
import io.github.tfar.tohoop.core.model.TimeTracking
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Instant

/** My running or paused timer, for the timer bar (ADR-0053 rule 1). */
public data class TimerUi(
    val task: TaskId,
    val title: String,
    val listName: String,
    /** The start of the running stretch; null while paused. */
    val runningSince: Instant?,
    /** The time of the session before [runningSince]. The bar adds the running part each second. */
    val before: Duration,
    /** Running for more than 4 hours: "Still at it?" with Fix time (ADR-0053 rule 2). */
    val stillRunning: Boolean,
) {
    public fun elapsed(now: Instant): Duration =
        before + (runningSince?.let { (now - it).coerceAtLeast(Duration.ZERO) } ?: Duration.ZERO)

    /** [elapsed] in whole seconds at [nowMillis], for the native app's clock. */
    public fun elapsedSeconds(nowMillis: Long): Long = elapsed(Instant.fromEpochMilliseconds(nowMillis)).inWholeSeconds
}

/** The timer bar: my timer, or null for none. */
public data class TimerBarState(
    val timer: TimerUi? = null,
)

/** The timer bar at the bottom of the app: Pause or Resume, Finish, and Fix time (ADR-0053). */
public class TimerViewModel(
    private val session: SessionState.Connected,
    private val clock: Clock,
    ticker: Flow<Instant> = minuteTicker(clock),
) : ViewModel() {
    private val commands get() = session.commands.time

    public val state: StateFlow<TimerBarState> =
        combine(session.coordinator.view, ticker) { view, now ->
            TimerBarState(
                TimeTracking.timer(view.tasks.values, view.completions, session.account.userId, now)?.let { timer ->
                    val running = timer.running
                    TimerUi(
                        task = timer.task.id,
                        title = timer.task.title,
                        listName = view.lists[timer.task.listId]?.name.orEmpty(),
                        runningSince = running?.start,
                        before = timer.elapsed - (running?.length(now) ?: Duration.ZERO),
                        stillRunning = timer.stillRunning,
                    )
                },
            )
        }.stateIn(viewModelScope, SharingStarted.Eagerly, TimerBarState())

    public fun onPause() {
        viewModelScope.launch { commands.pause(clock.now()) }
    }

    public fun onResume() {
        val task = state.value.timer?.task ?: return
        viewModelScope.launch { commands.start(task, clock.now()) }
    }

    public fun onFinish() {
        val task = state.value.timer?.task ?: return
        viewModelScope.launch { commands.finish(task, clock.now()) }
    }

    /** "I stopped at …": the running stretch ends at [at], not now (ADR-0053 rule 2). */
    public fun onStoppedAt(at: Instant) {
        val since = state.value.timer?.runningSince ?: return
        viewModelScope.launch { commands.pause(maxOf(since, minOf(at, clock.now()))) }
    }
}
