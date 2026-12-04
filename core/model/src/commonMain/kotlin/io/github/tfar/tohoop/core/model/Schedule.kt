package io.github.tfar.tohoop.core.model

import kotlinx.datetime.DatePeriod
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.number
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

/**
 * Derived schedule state of one task (ADR-0011). It is calculated from completion facts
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
    /**
     * The date ADR-0011 gives the open occurrence, before a postponement (ADR-0040). Skip and
     * Postpone write their field for this date. Null for a task without recurrence.
     */
    val occurrence: LocalDate? = null,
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
        val recurrence = task.recurrence ?: return oneTime(task, lastDone, now, timeZone)
        val (occurrence, due) =
            resolve(
                recurrence,
                task.postponed,
                dueAfter(recurrence, lastDone, task.createdAt, timeZone),
                timeZone,
                task.pause,
            )
        val ratio = (now - due) / interval(recurrence)
        return TaskSchedule(lastDone, due, ratio, occurrence)
    }

    /**
     * A one-time task is due on its due date until it is done (ADR-0041). The overdue ratio
     * counts days, as for a daily chore, so "Most overdue" can compare both kinds.
     */
    private fun oneTime(
        task: Task,
        lastDone: Instant?,
        now: Instant,
        timeZone: TimeZone,
    ): TaskSchedule {
        val due = task.due?.takeUnless { task.done }?.atStartOfDayIn(timeZone)
        return TaskSchedule(lastDone, due, due?.let { (now - it) / 1.days })
    }

    /**
     * True for a one-time task that is not done, and for a repeating task that is due today or
     * overdue. The lists, the milestones and the widgets use this rule.
     */
    public fun isOpen(
        task: Task,
        completions: Collection<Completion>,
        now: Instant,
        timeZone: TimeZone,
    ): Boolean {
        if (task.recurrence == null) return !task.done
        val due = schedule(task, completions, now, timeZone).due?.toLocalDateTime(timeZone)?.date
        return due != null && due <= now.toLocalDateTime(timeZone).date
    }

    /**
     * The due time after a completion at [lastDone], or the first due time of a task that was
     * never done (ADR-0011 rules 2 and 7). The history of a task uses it for each occurrence.
     */
    public fun dueAfter(
        recurrence: Recurrence,
        lastDone: Instant?,
        createdAt: Instant,
        timeZone: TimeZone,
    ): Instant =
        if (lastDone ==
            null
        ) {
            firstDue(recurrence, createdAt, timeZone)
        } else {
            nextDue(recurrence, lastDone, timeZone)
        }

    /**
     * Applies skips and postponements to the due time [due] (ADR-0040 rule 2). Returns the
     * occurrence's own date, which names its field, and the time it is due. A skip moves on to
     * the next occurrence as if the task was done on the skipped date; that one can be skipped
     * or postponed too.
     */
    public fun resolve(
        recurrence: Recurrence,
        postponed: Map<LocalDate, Postponement>,
        due: Instant,
        timeZone: TimeZone,
        pause: Pause? = null,
    ): Pair<LocalDate, Instant> {
        var current = due

        // A skipped occurrence, or one due in a household pause (ADR-0047), passes on to the next.
        fun skipped(): Boolean {
            val day = current.toLocalDateTime(timeZone).date
            return postponed[day] == Postponement.Skip || (pause != null && day in pause)
        }
        var skips = 0
        while (skipped() && skips < MAX_SKIPS) {
            current = nextDue(recurrence, current, timeZone)
            skips++
        }
        val local = current.toLocalDateTime(timeZone)
        val moved =
            (postponed[local.date] as? Postponement.To)?.let {
                LocalDateTime(
                    it.date,
                    local.time,
                ).toInstant(timeZone)
            }
        return local.date to (moved ?: current)
    }

    /** The typical time between two due dates. The overdue ratio divides by it. */
    public fun interval(recurrence: Recurrence): Duration =
        when (recurrence) {
            is Recurrence.Floating -> recurrence.days.days
            is Recurrence.EveryNDays -> recurrence.days.days
            is Recurrence.Weekdays -> (DAYS_PER_WEEK.toDouble() * recurrence.weeks / recurrence.days.size).days
        }

    /** ADR-0011 rule 2: due time of a task that was never done. */
    private fun firstDue(
        recurrence: Recurrence,
        createdAt: Instant,
        timeZone: TimeZone,
    ): Instant =
        when (recurrence) {
            is Recurrence.Floating -> {
                createdAt
            }

            is Recurrence.Fixed -> {
                val created = createdAt.toLocalDateTime(timeZone).date
                val onCreationDay = onOrBefore(recurrence, created)?.takeIf { it == created }
                (onCreationDay ?: after(recurrence, created)).atStartOfDayIn(timeZone)
            }
        }

    private fun nextDue(
        recurrence: Recurrence,
        lastDone: Instant,
        timeZone: TimeZone,
    ): Instant =
        when (recurrence) {
            is Recurrence.Floating -> {
                // Calendar months keep the day of the month (ADR-0042).
                if (recurrence.months > 0) {
                    lastDone.plus(recurrence.months, DateTimeUnit.MONTH, timeZone)
                } else {
                    lastDone.plus(recurrence.days, DateTimeUnit.DAY, timeZone)
                }
            }

            is Recurrence.Fixed -> {
                val covered = coveredDate(recurrence, lastDone.toLocalDateTime(timeZone).date)
                after(recurrence, covered).atStartOfDayIn(timeZone)
            }
        }

    /** ADR-0011 rule 7: the scheduled date nearest to [doneOn]. A tie goes to the later date. */
    private fun coveredDate(
        recurrence: Recurrence.Fixed,
        doneOn: LocalDate,
    ): LocalDate {
        val previous = onOrBefore(recurrence, doneOn)
        val next = after(recurrence, doneOn)
        return if (previous != null && previous.daysUntil(doneOn) < doneOn.daysUntil(next)) previous else next
    }

    /** The latest scheduled date on or before [date], or null if the schedule starts later. */
    private fun onOrBefore(
        recurrence: Recurrence.Fixed,
        date: LocalDate,
    ): LocalDate? =
        when (recurrence) {
            is Recurrence.EveryNDays if recurrence.months > 0 -> {
                Months.steps(recurrence, date).lastOrNull { it <= date }
            }

            is Recurrence.EveryNDays -> {
                val sinceAnchor = recurrence.anchor.daysUntil(date)
                if (sinceAnchor < 0) {
                    null
                } else {
                    recurrence.anchor.plus(sinceAnchor / recurrence.days * recurrence.days, DateTimeUnit.DAY)
                }
            }

            is Recurrence.Weekdays -> {
                (0 until DAYS_PER_WEEK * recurrence.weeks)
                    .map { date.minus(it, DateTimeUnit.DAY) }
                    .firstOrNull { Weeks.isScheduled(recurrence, it) }
            }
        }

    /** The earliest scheduled date after [date]. */
    private fun after(
        recurrence: Recurrence.Fixed,
        date: LocalDate,
    ): LocalDate =
        when (recurrence) {
            is Recurrence.EveryNDays if recurrence.months > 0 -> {
                Months.steps(recurrence, date).first { it > date }
            }

            is Recurrence.EveryNDays -> {
                val sinceAnchor = recurrence.anchor.daysUntil(date)
                val steps = if (sinceAnchor < 0) 0 else sinceAnchor / recurrence.days + 1
                recurrence.anchor.plus(steps * recurrence.days, DateTimeUnit.DAY)
            }

            is Recurrence.Weekdays -> {
                (1..DAYS_PER_WEEK * recurrence.weeks)
                    .map { date.plus(it, DateTimeUnit.DAY) }
                    .first { Weeks.isScheduled(recurrence, it) }
            }
        }

    private const val DAYS_PER_WEEK = 7

    /** Ends a loop of skips; far more than any real chore has. */
    private const val MAX_SKIPS = 1000
}

private fun LocalDate.daysUntil(other: LocalDate): Int = (other.toEpochDays() - toEpochDays()).toInt()

/** Week rhythms of weekday schedules (ADR-0042 rule 3). */
private object Weeks {
    /** A weekday of the schedule, in every N-th Monday-to-Sunday week from the anchor's week. */
    fun isScheduled(
        recurrence: Recurrence.Weekdays,
        date: LocalDate,
    ): Boolean {
        val anchor = recurrence.anchor
        val inRhythm =
            anchor == null || recurrence.weeks == 1 ||
                (mondayOf(anchor).daysUntil(mondayOf(date)) / DAYS_PER_WEEK).mod(recurrence.weeks) == 0
        return date.dayOfWeek in recurrence.days && inRhythm
    }

    private fun mondayOf(date: LocalDate): LocalDate = date.minus(date.dayOfWeek.isoDayNumber - 1, DateTimeUnit.DAY)

    private const val DAYS_PER_WEEK = 7
}

/** Calendar-month schedules (ADR-0042 rule 2). */
private object Months {
    /**
     * The scheduled dates around [date]: the anchor + k × months for the k that come near it,
     * oldest first. A day the month lacks moves to its last day (plus clamps it).
     */
    fun steps(
        recurrence: Recurrence.EveryNDays,
        date: LocalDate,
    ): List<LocalDate> {
        val anchor = recurrence.anchor
        val between = (date.year - anchor.year) * MONTHS_PER_YEAR + (date.month.number - anchor.month.number)
        val k = maxOf(0, between / recurrence.months - 1)
        return (k..k + 2).map { anchor.plus(DatePeriod(months = it * recurrence.months)) }
    }

    private const val MONTHS_PER_YEAR = 12
}

/** Orders tasks for display by a list's [SortMode] (ADR-0011). */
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
            SortMode.MANUAL -> {
                tasks.sortedWith(compareBy<Task> { it.sortKey }.thenBy { it.id.value })
            }

            SortMode.ALPHABETICAL -> {
                tasks.sortedWith(byTitle)
            }

            SortMode.MOST_OVERDUE -> {
                tasks.sortedWith(
                    compareBy<Task> { schedules[it.id]?.overdueRatio == null }
                        .thenByDescending { schedules[it.id]?.overdueRatio }
                        .then(byTitle),
                )
            }

            SortMode.SECTION -> {
                // Walking order; items without a section last, then the manual order (ADR-0045).
                tasks.sortedWith(
                    compareBy<Task>({ it.section?.ordinal ?: Int.MAX_VALUE }, { it.sortKey }, { it.id.value }),
                )
            }

            SortMode.TAG -> {
                tasks.sortedWith(
                    compareBy<Task> { firstTagName(it, tagNames) == null }
                        .thenBy(nullsLast(String.CASE_INSENSITIVE_ORDER)) { firstTagName(it, tagNames) }
                        .then(byTitle),
                )
            }
        }

    private fun firstTagName(
        task: Task,
        tagNames: Map<TagId, String>,
    ): String? = task.tags.mapNotNull { tagNames[it] }.minWithOrNull(String.CASE_INSENSITIVE_ORDER)
}
