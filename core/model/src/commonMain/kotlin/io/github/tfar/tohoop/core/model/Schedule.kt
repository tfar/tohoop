package io.github.tfar.tohoop.core.model

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

/**
 * Derived schedule state of one task (ADR-0005). It is calculated from completion facts
 * and never stored.
 *
 * @property lastDone the newest completion, or null if the task was never done.
 * @property due when the task is due next, or null for a task without recurrence.
 * @property overdueRatio `(now − due) / interval`. Negative while the task is not due yet.
 */
public data class TaskSchedule(
    val lastDone: Instant?,
    val due: Instant?,
    val overdueRatio: Double?,
)

public object Scheduler {
    /**
     * Calculates the schedule of [task] at [now]. [completions] may contain completions of
     * other tasks; they are ignored. Calendar days use [timeZone], so a daily task stays at
     * the same local time across daylight saving changes.
     */
    public fun schedule(
        task: Task,
        completions: Collection<Completion>,
        now: Instant,
        timeZone: TimeZone,
    ): TaskSchedule {
        val lastDone = completions.asSequence().filter { it.taskId == task.id }.maxOfOrNull { it.at }
        val recurrence = task.recurrence ?: return TaskSchedule(lastDone, due = null, overdueRatio = null)
        // ADR-0005 rule 2: a repeating task that was never done is due at its creation time.
        val due = if (lastDone == null) task.createdAt else nextDue(recurrence, lastDone, timeZone)
        val ratio = (now - due) / interval(recurrence)
        return TaskSchedule(lastDone, due, ratio)
    }

    /** The typical time between two due dates. The overdue ratio divides by it. */
    public fun interval(recurrence: Recurrence): Duration =
        when (recurrence) {
            is Recurrence.Floating -> recurrence.days.days
            is Recurrence.EveryNDays -> recurrence.days.days
            is Recurrence.Weekdays -> (DAYS_PER_WEEK.toDouble() / recurrence.days.size).days
        }

    private fun nextDue(
        recurrence: Recurrence,
        lastDone: Instant,
        timeZone: TimeZone,
    ): Instant {
        val lastDoneDate = lastDone.toLocalDateTime(timeZone).date
        return when (recurrence) {
            is Recurrence.Floating -> lastDone.plus(recurrence.days, DateTimeUnit.DAY, timeZone)

            is Recurrence.EveryNDays -> firstOccurrenceAfter(recurrence, lastDoneDate).atStartOfDayIn(timeZone)

            is Recurrence.Weekdays ->
                generateSequence(lastDoneDate.plus(1, DateTimeUnit.DAY)) { it.plus(1, DateTimeUnit.DAY) }
                    .first { it.dayOfWeek in recurrence.days }
                    .atStartOfDayIn(timeZone)
        }
    }

    /** The first date on the schedule that is later than [date]. */
    private fun firstOccurrenceAfter(
        recurrence: Recurrence.EveryNDays,
        date: LocalDate,
    ): LocalDate {
        val daysSinceAnchor = recurrence.anchor.daysUntil(date)
        val steps = if (daysSinceAnchor < 0) 0 else daysSinceAnchor / recurrence.days + 1
        return recurrence.anchor.plus(steps * recurrence.days, DateTimeUnit.DAY)
    }

    private const val DAYS_PER_WEEK = 7
}

private fun LocalDate.daysUntil(other: LocalDate): Int = (other.toEpochDays() - toEpochDays()).toInt()

/** Orders tasks for display by a list's [SortMode] (ADR-0005). */
public object TaskOrdering {
    private val byTitle: Comparator<Task> =
        compareBy<Task, String>(String.CASE_INSENSITIVE_ORDER) { it.title }.thenBy { it.id.value }

    /**
     * Sorts [tasks]. [schedules] supplies the overdue ratio for [SortMode.MOST_OVERDUE].
     * [tagNames] supplies tag names for [SortMode.TAG]. Tasks without a value for the chosen
     * order go last.
     */
    public fun sort(
        tasks: Collection<Task>,
        mode: SortMode,
        schedules: Map<TaskId, TaskSchedule> = emptyMap(),
        tagNames: Map<TagId, String> = emptyMap(),
    ): List<Task> =
        when (mode) {
            SortMode.MANUAL -> tasks.sortedWith(compareBy<Task> { it.sortKey }.thenBy { it.id.value })

            SortMode.ALPHABETICAL -> tasks.sortedWith(byTitle)

            SortMode.MOST_OVERDUE ->
                tasks.sortedWith(
                    compareBy<Task> { schedules[it.id]?.overdueRatio == null }
                        .thenByDescending { schedules[it.id]?.overdueRatio }
                        .then(byTitle),
                )

            SortMode.TAG ->
                tasks.sortedWith(
                    compareBy<Task> { firstTagName(it, tagNames) == null }
                        .thenBy(nullsLast(String.CASE_INSENSITIVE_ORDER)) { firstTagName(it, tagNames) }
                        .then(byTitle),
                )
        }

    private fun firstTagName(
        task: Task,
        tagNames: Map<TagId, String>,
    ): String? = task.tags.mapNotNull { tagNames[it] }.minWithOrNull(String.CASE_INSENSITIVE_ORDER)
}
