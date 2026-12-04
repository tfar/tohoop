package io.github.tfar.tohoop.feature.stats

import io.github.tfar.tohoop.core.model.PersonLabel
import io.github.tfar.tohoop.core.model.Statistics
import io.github.tfar.tohoop.core.model.StatsPeriod
import io.github.tfar.tohoop.core.model.TaskId
import io.github.tfar.tohoop.core.model.TimePeriod
import io.github.tfar.tohoop.core.model.TimeTracking
import io.github.tfar.tohoop.core.model.UserId
import io.github.tfar.tohoop.core.sync.RepositoryView
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Duration
import kotlin.time.Instant

/** A person and their tracked time. */
public data class PersonTime(
    val person: PersonLabel,
    val time: Duration,
) {
    /** For the native app, which cannot read a Kotlin [Duration]. */
    val minutes: Long get() = time.inWholeMinutes
}

/** A chore and its tracked time, with the average per finished occurrence (ADR-0053 rule 3). */
public data class TaskTime(
    val id: TaskId,
    val title: String,
    val time: Duration,
    val average: Duration?,
) {
    val minutes: Long get() = time.inWholeMinutes
    val averageMinutes: Long? get() = average?.inWholeMinutes
}

/** The "Time" section of the statistics (ADR-0053 rules 3 and 4). */
public data class TimeStatsUi(
    /** Time per person in the chosen period, by name: no ranking. */
    val people: List<PersonTime> = emptyList(),
    val tasks: List<TaskTime> = emptyList(),
    /** "Compare time" of the household (ADR-0053 rule 4). */
    val compare: Boolean = false,
    val highscorePeriod: TimePeriod = TimePeriod.WEEK,
    /** Most time first; empty while "Compare time" is off. */
    val highscores: List<PersonTime> = emptyList(),
    /** My "you're behind" reminder (ADR-0053 rule 5). */
    val behindReminder: Boolean = true,
) {
    val isEmpty: Boolean get() = people.isEmpty() && !compare
}

internal object TimeStatsBuilder {
    fun build(
        view: RepositoryView,
        period: StatsPeriod,
        highscorePeriod: TimePeriod,
        behindReminder: Boolean,
        now: Instant,
        zone: TimeZone,
    ): TimeStatsUi {
        val tasks = view.tasks.values
        val from = Statistics.periodStart(period, now.toLocalDateTime(zone).date).atStartOfDayIn(zone)
        val person = { user: UserId -> PersonLabel.of(user, view.users[user]) }
        val people =
            TimeTracking
                .byUser(tasks, from, now, now)
                .map { (user, time) -> PersonTime(person(user), time) }
                .sortedBy { it.person.text.lowercase() }
        val perTask =
            TimeTracking
                .byTask(tasks, from, now, now)
                .mapNotNull { (id, time) ->
                    view.tasks[id]?.let { TaskTime(id, it.title, time, average(view, id, now)) }
                }.sortedByDescending { it.time }
        val compare = view.lists.values.any { it.compareTime }
        val scores =
            if (compare) {
                TimeTracking.highscores(tasks, highscorePeriod, now, zone).map { (user, time) ->
                    PersonTime(person(user), time)
                }
            } else {
                emptyList()
            }
        return TimeStatsUi(people, perTask, compare, highscorePeriod, scores, behindReminder)
    }

    /** All tracked time of [id] divided by its finished occurrences; null before the first. */
    fun average(
        view: RepositoryView,
        id: TaskId,
        now: Instant,
    ): Duration? {
        val task = view.tasks[id] ?: return null
        val total = task.timeLog.fold(Duration.ZERO) { sum, entry -> sum + entry.length(now) }
        val done =
            if (task.recurrence ==
                null
            ) {
                (if (task.done) 1 else 0)
            } else {
                view.completions.count { it.taskId == id }
            }
        return if (done == 0 || total == Duration.ZERO) null else total / done
    }
}
