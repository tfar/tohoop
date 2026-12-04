package io.github.tfar.tohoop.core.model

import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

/** One occurrence of a repeating task with the date it was due (ADR-0038). */
public data class DueOccurrence(
    val occurrence: Occurrence,
    val due: LocalDate,
) {
    /** Done on or before its due date (ADR-0038 rule 2). */
    public fun onTime(zone: TimeZone): Boolean = occurrence.at.toLocalDateTime(zone).date <= due
}

/** The on-time streak of a chore: the current run and the best run (ADR-0038 rule 2). */
public data class Streak(
    val current: Int,
    val best: Int,
)

/** Statistics of one repeating task (ADR-0038 rule 1, issue #51). */
public data class TaskStats(
    /** Occurrences in the detailed history plus folded counts (ADR-0003). */
    val total: Int,
    val streak: Streak,
    /** Occurrences due in the last 13 weeks that were done on time ("8 of 10 on time"). */
    val recentOnTime: Int,
    /** Occurrences due in the last 13 weeks. */
    val recentDue: Int,
    /** Average days between occurrences in the detailed history; null below two occurrences. */
    val averageDays: Double?,
    /** Days between due dates by the schedule (ADR-0011). */
    val plannedDays: Double,
    /** Occurrences per person; every user in an occurrence has credit (ADR-0011 rule 5). */
    val byUser: Map<UserId, Int>,
    /** The task's own days for the 13-week heat map. */
    val heatMap: List<HeatMapDay>,
)

/** History of repeating tasks: due date, on time and streak per occurrence (ADR-0038). Pure. */
public object TaskHistory {
    /** A streak shows on a task row from this length on (ADR-0038 rule 2). */
    public const val SHOWN_STREAK: Int = 3

    /**
     * The occurrences of [task] in time order, each with its due date: the first due date of the
     * schedule for the first one, else the due date after the previous occurrence (ADR-0011).
     * Skipped occurrences are passed over and postponed ones are due on their new date
     * (ADR-0040), so a skip neither counts nor breaks a streak.
     */
    public fun occurrences(
        task: Task,
        completions: Collection<Completion>,
        zone: TimeZone,
    ): List<DueOccurrence> {
        val recurrence = task.recurrence ?: return emptyList()
        val own = completions.filter { it.taskId == task.id }
        var lastDone: Instant? = null
        return CompletionStats.occurrences(own).map { occurrence ->
            val planned = Scheduler.dueAfter(recurrence, lastDone, task.createdAt, zone)
            val due =
                Scheduler
                    .resolve(recurrence, task.postponed, planned, zone, task.pause)
                    .second
                    .toLocalDateTime(zone)
                    .date
            lastDone = own.filter { it.id in occurrence.completions }.maxOf { it.at }
            DueOccurrence(occurrence, due)
        }
    }

    /** The current and the best on-time run of [occurrences], oldest first. */
    public fun streak(
        occurrences: List<DueOccurrence>,
        zone: TimeZone,
    ): Streak {
        var current = 0
        var best = 0
        for (occurrence in occurrences) {
            current = if (occurrence.onTime(zone)) current + 1 else 0
            best = maxOf(best, current)
        }
        return Streak(current, best)
    }

    /** Statistics of [task]; empty values for a one-time task. */
    public fun stats(
        task: Task,
        input: StatsInput,
        today: LocalDate,
        zone: TimeZone,
    ): TaskStats? {
        val recurrence = task.recurrence ?: return null
        val history = occurrences(task, input.completions, zone)
        val folded = input.folded.filter { it.taskId == task.id }
        val since = today.minus(DatePeriod(days = RATE_DAYS))
        val recent = history.filter { it.due >= since && it.due <= today }
        val ownInput = StatsInput(input.completions.filter { it.taskId == task.id }, emptyList())
        return TaskStats(
            total = history.size + folded.sumOf { it.count },
            streak = streak(history, zone),
            recentOnTime = recent.count { it.onTime(zone) },
            recentDue = recent.size,
            averageDays = averageDays(history.map { it.occurrence.at }),
            plannedDays = Scheduler.interval(recurrence).inWholeHours / HOURS_PER_DAY,
            byUser =
                (
                    CompletionStats.countByUser(history.map { it.occurrence }).toList() +
                        folded.map { it.userId to it.count }
                ).groupBy({ it.first }, { it.second })
                    .mapValues { (_, counts) -> counts.sum() },
            heatMap = Statistics.heatMap(ownInput, today, zone),
        )
    }

    private fun averageDays(times: List<Instant>): Double? {
        if (times.size < 2) return null
        val span = times.last() - times.first()
        return span.inWholeHours / HOURS_PER_DAY / (times.size - 1)
    }

    /** The on-time rate looks at 13 weeks, as the heat map. */
    private const val RATE_DAYS = 91
    private const val HOURS_PER_DAY = 24.0
}
