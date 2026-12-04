package io.github.tfar.tohoop.core.model

import kotlinx.datetime.DatePeriod
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.number
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

/**
 * One timed stretch of work by [user] on a task (ADR-0053 rule 2). [end] is null while it runs.
 * [element] is the stored set element, so an edit removes exactly what is stored.
 */
public data class TimeEntry(
    val id: String,
    val user: UserId,
    val start: Instant,
    val end: Instant?,
    val element: String = "",
) {
    /** The length up to [now] for a running stretch. */
    public fun length(now: Instant): Duration = ((end ?: now) - start).coerceAtLeast(Duration.ZERO)
}

/** The periods of the high scores (ADR-0053 rule 4). */
public enum class TimePeriod { DAY, WEEK, MONTH, QUARTER }

/** A timer of one person on one task: running, or paused and not finished yet (ADR-0053 rule 1). */
public data class Timer(
    val task: Task,
    /** The running stretch, or null while paused. */
    val running: TimeEntry?,
    /** The time of this session so far: the stretches since the last finish. */
    val elapsed: Duration,
    /** A stretch that runs for more than 4 hours: maybe someone forgot to stop (ADR-0053 rule 2). */
    val stillRunning: Boolean,
)

/** Time tracking of household chores (ADR-0053). Pure. */
public object TimeTracking {
    /** Tasks in shopping lists are not timed (ADR-0053 outcome). */
    public fun canTime(
        task: Task,
        lists: Map<ListId, TaskList>,
    ): Boolean = lists[task.listId]?.kind != ListKind.SHOPPING

    /**
     * The timer of [user]: the running stretch, else the task whose newest stretch of [user]
     * ended in the last 12 hours and that nobody finished since (paused).
     */
    public fun timer(
        tasks: Collection<Task>,
        completions: Collection<Completion>,
        user: UserId,
        now: Instant,
    ): Timer? {
        val running =
            tasks.firstNotNullOfOrNull { task ->
                task.timeLog.lastOrNull { it.user == user && it.end == null }?.let {
                    task to
                        it
                }
            }
        val (task, entry) =
            running ?: tasks
                .mapNotNull { task -> task.timeLog.lastOrNull { it.user == user }?.let { task to it } }
                .filter { (task, entry) ->
                    entry.end != null && now - checkNotNull(entry.end) < PAUSE_KEEP &&
                        !finishedAfter(task, completions, entry)
                }.maxByOrNull { it.second.start }
                ?: return null
        val session = session(task, completions, user)
        val elapsed = session.fold(Duration.ZERO) { sum, e -> sum + e.length(now) }
        val open = entry.takeIf { it.end == null }
        return Timer(task, open, elapsed, open != null && now - open.start > STILL_RUNNING)
    }

    /** The stretches of [user] on [task] since the task was last finished, oldest first. */
    private fun session(
        task: Task,
        completions: Collection<Completion>,
        user: UserId,
    ): List<TimeEntry> {
        val lastDone = completions.filter { it.taskId == task.id }.maxOfOrNull { it.at }
        return task.timeLog.filter { it.user == user && (lastDone == null || it.start > lastDone) }
    }

    private fun finishedAfter(
        task: Task,
        completions: Collection<Completion>,
        entry: TimeEntry,
    ): Boolean =
        if (task.recurrence == null) task.done else completions.any { it.taskId == task.id && it.at >= entry.start }

    /** Tracked time per person from [from] (inclusive) to [to] (exclusive), cut to that range. */
    public fun byUser(
        tasks: Collection<Task>,
        from: Instant,
        to: Instant,
        now: Instant,
    ): Map<UserId, Duration> = sum(tasks, from, to, now) { _, entry -> entry.user }

    /** Tracked time per task in the range, as [byUser]. */
    public fun byTask(
        tasks: Collection<Task>,
        from: Instant,
        to: Instant,
        now: Instant,
    ): Map<TaskId, Duration> = sum(tasks, from, to, now) { task, _ -> task.id }

    private fun <K> sum(
        tasks: Collection<Task>,
        from: Instant,
        to: Instant,
        now: Instant,
        key: (Task, TimeEntry) -> K,
    ): Map<K, Duration> =
        tasks
            .flatMap { task -> task.timeLog.map { key(task, it) to overlap(it, from, to, now) } }
            .filter { it.second > Duration.ZERO }
            .groupBy({ it.first }, { it.second })
            .mapValues { (_, parts) -> parts.fold(Duration.ZERO, Duration::plus) }

    private fun overlap(
        entry: TimeEntry,
        from: Instant,
        to: Instant,
        now: Instant,
    ): Duration {
        val start = maxOf(entry.start, from)
        val end = minOf(entry.end ?: now, to)
        return (end - start).coerceAtLeast(Duration.ZERO)
    }

    /** People by tracked time in the current [period], most first; only people with time (ADR-0053 rule 4). */
    public fun highscores(
        tasks: Collection<Task>,
        period: TimePeriod,
        now: Instant,
        zone: TimeZone,
    ): List<Pair<UserId, Duration>> {
        val start = TimePeriods.start(period, now.toLocalDateTime(zone).date)
        return byUser(tasks, start.atStartOfDayIn(zone), TimePeriods.end(period, start).atStartOfDayIn(zone), now)
            .toList()
            .sortedWith(compareByDescending<Pair<UserId, Duration>> { it.second }.thenBy { it.first.value })
    }

    /**
     * True if [user] tracked less than 70 % of an even share this week: the household's total
     * divided by the people who tracked time this week (ADR-0053 rule 5). Needs two people.
     */
    public fun behind(
        tasks: Collection<Task>,
        user: UserId,
        now: Instant,
        zone: TimeZone,
    ): Boolean {
        val week = highscores(tasks, TimePeriod.WEEK, now, zone).toMap()
        val people = (week.keys + user).size
        if (people < 2) return false
        val total = week.values.fold(Duration.ZERO, Duration::plus)
        val mine = week[user] ?: Duration.ZERO
        return total > Duration.ZERO && mine < total / people * BEHIND_SHARE
    }

    private val PAUSE_KEEP = 12.hours
    private val STILL_RUNNING = 4.hours
    private const val BEHIND_SHARE = 0.7
}

/** The day, week (Monday to Sunday), month and quarter of the high scores (ADR-0053 rule 4). */
public object TimePeriods {
    /** The first day of the [period] that contains [today]: Monday, the 1st, or the quarter's start. */
    public fun start(
        period: TimePeriod,
        today: LocalDate,
    ): LocalDate =
        when (period) {
            TimePeriod.DAY -> {
                today
            }

            TimePeriod.WEEK -> {
                today.minus(
                    DatePeriod(
                        days =
                            today.dayOfWeek.isoDayNumber - DayOfWeek.MONDAY.isoDayNumber,
                    ),
                )
            }

            TimePeriod.MONTH -> {
                LocalDate(today.year, today.month.number, 1)
            }

            TimePeriod.QUARTER -> {
                LocalDate(
                    today.year,
                    (today.month.number - 1) / MONTHS_PER_QUARTER * MONTHS_PER_QUARTER + 1,
                    1,
                )
            }
        }

    /** The day after the [period] that starts on [start]. */
    public fun end(
        period: TimePeriod,
        start: LocalDate,
    ): LocalDate =
        when (period) {
            TimePeriod.DAY -> start.plus(DatePeriod(days = 1))
            TimePeriod.WEEK -> start.plus(DatePeriod(days = DAYS_PER_WEEK))
            TimePeriod.MONTH -> start.plus(DatePeriod(months = 1))
            TimePeriod.QUARTER -> start.plus(DatePeriod(months = MONTHS_PER_QUARTER))
        }

    private const val MONTHS_PER_QUARTER = 3
    private const val DAYS_PER_WEEK = 7
}
