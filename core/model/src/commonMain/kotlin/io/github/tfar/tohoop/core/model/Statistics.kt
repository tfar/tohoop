package io.github.tfar.tohoop.core.model

import kotlinx.datetime.DatePeriod
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.YearMonth
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.yearMonth

/**
 * Occurrences of a task in one month, folded by compaction (ADR-0003 rule 3). Every user in an
 * occurrence has credit, so one occurrence of two users gives each user one count.
 */
public data class FoldedCount(
    val taskId: TaskId,
    val userId: UserId,
    val month: YearMonth,
    val count: Int,
)

/** A calendar period in the local time zone. */
public enum class StatsPeriod { WEEK, MONTH, YEAR }

/** Statistics input: full facts of the last 90 days plus older folded counts. */
public data class StatsInput(
    val completions: List<Completion>,
    val folded: List<FoldedCount>,
)

public data class TaskCount(
    val taskId: TaskId,
    val count: Int,
    val lastDone: LocalDate?,
    val users: Set<UserId>,
)

public data class HeatMapDay(
    val date: LocalDate,
    val count: Int,
)

/** Statistics for the statistics screen (G6). All counts are occurrences (ADR-0011 rule 5). */
public object Statistics {
    /** Daily resolution exists for 90 days (ADR-0003), so the heat map shows 13 full weeks. */
    public const val HEAT_MAP_WEEKS: Int = 13

    /** First day of the period that contains [today]. Weeks start on [weekStart]. */
    public fun periodStart(
        period: StatsPeriod,
        today: LocalDate,
        weekStart: DayOfWeek = DayOfWeek.MONDAY,
    ): LocalDate =
        when (period) {
            StatsPeriod.WEEK -> today.minus(DatePeriod(days = daysSinceWeekStart(today, weekStart)))
            StatsPeriod.MONTH -> LocalDate(today.year, today.month, 1)
            StatsPeriod.YEAR -> LocalDate(today.year, 1, 1)
        }

    /** Occurrences per user from [from] to today. Folded counts count from the month of [from] on. */
    public fun countByUser(
        input: StatsInput,
        from: LocalDate,
        zone: TimeZone,
    ): Map<UserId, Int> {
        val recent = CompletionStats.countByUser(occurrencesFrom(input, from, zone))
        val old = foldedFrom(input, from).groupBy { it.userId }.mapValues { (_, f) -> f.sumOf { it.count } }
        return (recent.keys + old.keys).associateWith { (recent[it] ?: 0) + (old[it] ?: 0) }
    }

    /**
     * Occurrences per task from [from] to today, most first. A folded occurrence of two users
     * counts once per user here, because folds keep no occurrence identity.
     */
    public fun countByTask(
        input: StatsInput,
        from: LocalDate,
        zone: TimeZone,
    ): List<TaskCount> {
        val recent = occurrencesFrom(input, from, zone).groupBy { it.taskId }
        val old = foldedFrom(input, from).groupBy { it.taskId }
        return (recent.keys + old.keys)
            .map { task ->
                val occurrences = recent[task].orEmpty()
                val folds = old[task].orEmpty()
                TaskCount(
                    taskId = task,
                    count = occurrences.size + folds.sumOf { it.count },
                    lastDone = occurrences.maxOfOrNull { it.at }?.toLocalDateTime(zone)?.date,
                    users = occurrences.flatMapTo(mutableSetOf()) { it.users } + folds.map { it.userId },
                )
            }.sortedWith(compareByDescending<TaskCount> { it.count }.thenBy { it.taskId.value })
    }

    /** Occurrences per list from [from] to today. Tasks not in [tasks] (deleted) are left out. */
    public fun countByList(
        input: StatsInput,
        from: LocalDate,
        zone: TimeZone,
        tasks: Map<TaskId, Task>,
    ): Map<ListId, Int> =
        countByTask(input, from, zone)
            .mapNotNull { count -> tasks[count.taskId]?.let { it.listId to count.count } }
            .groupBy({ it.first }, { it.second })
            .mapValues { (_, counts) -> counts.sum() }

    /** One entry per day for [HEAT_MAP_WEEKS] full weeks, ending with the week of [today]. Oldest first. */
    public fun heatMap(
        input: StatsInput,
        today: LocalDate,
        zone: TimeZone,
        weekStart: DayOfWeek = DayOfWeek.MONDAY,
    ): List<HeatMapDay> {
        val first =
            periodStart(StatsPeriod.WEEK, today, weekStart).minus(
                DatePeriod(
                    days =
                        (HEAT_MAP_WEEKS - 1) * DAYS_PER_WEEK,
                ),
            )
        val perDay =
            occurrencesFrom(input, first, zone)
                .groupingBy { it.at.toLocalDateTime(zone).date }
                .eachCount()
        return (0 until HEAT_MAP_WEEKS * DAYS_PER_WEEK).map { offset ->
            val date = first.plus(DatePeriod(days = offset))
            HeatMapDay(date, if (date > today) 0 else perDay[date] ?: 0)
        }
    }

    private fun occurrencesFrom(
        input: StatsInput,
        from: LocalDate,
        zone: TimeZone,
    ): List<Occurrence> =
        CompletionStats.occurrences(input.completions).filter {
            it.at.toLocalDateTime(zone).date >=
                from
        }

    private fun foldedFrom(
        input: StatsInput,
        from: LocalDate,
    ): List<FoldedCount> = input.folded.filter { it.month >= from.yearMonth }

    private fun daysSinceWeekStart(
        date: LocalDate,
        weekStart: DayOfWeek,
    ): Int = (date.dayOfWeek.isoDayNumber - weekStart.isoDayNumber + DAYS_PER_WEEK) % DAYS_PER_WEEK

    private const val DAYS_PER_WEEK = 7
}
