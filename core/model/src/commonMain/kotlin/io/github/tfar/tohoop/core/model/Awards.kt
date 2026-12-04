package io.github.tfar.tohoop.core.model

import kotlinx.datetime.DatePeriod
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime

/** Who sees an award (ADR-0038 rule 3). */
public enum class AwardScope {
    /** Everyone in the shared folder. */
    HOUSEHOLD,

    /** Only the person who earned it. */
    PERSONAL,
}

/** The awards of ADR-0038 rule 3. None compares people. */
public enum class Award(
    public val scope: AwardScope,
) {
    FIRST_TOGETHER(AwardScope.HOUSEHOLD),
    COMPLETIONS_100(AwardScope.HOUSEHOLD),
    COMPLETIONS_500(AwardScope.HOUSEHOLD),
    COMPLETIONS_1000(AwardScope.HOUSEHOLD),

    /** A calendar week in which every due chore was done on time. */
    PERFECT_WEEK(AwardScope.HOUSEHOLD),
    STREAK_10(AwardScope.HOUSEHOLD),
    STREAK_25(AwardScope.HOUSEHOLD),
    FIRST_COMPLETION(AwardScope.PERSONAL),
    OWN_50(AwardScope.PERSONAL),
    OWN_250(AwardScope.PERSONAL),
    OWN_1000(AwardScope.PERSONAL),

    /** Ten completions before 8:00. */
    EARLY_BIRD(AwardScope.PERSONAL),

    /** Completions on seven days in a row. */
    SEVEN_DAYS(AwardScope.PERSONAL),

    /** Hours of chores tracked together (ADR-0053 rule 6). */
    HOURS_10(AwardScope.HOUSEHOLD),
    HOURS_50(AwardScope.HOUSEHOLD),
    HOURS_100(AwardScope.HOUSEHOLD),
    FIRST_TIMED(AwardScope.PERSONAL),
    OWN_HOURS_10(AwardScope.PERSONAL),

    /** The most tracked time in a week or month; only with "Compare time" on (ADR-0053 rule 6). */
    TOP_WEEK(AwardScope.PERSONAL),
    TOP_MONTH(AwardScope.PERSONAL),
}

/** An award and the day it was earned. The day follows from the history, the same on every device. */
public data class EarnedAward(
    val award: Award,
    val on: LocalDate,
)

/**
 * Computes awards from the history (ADR-0038 rule 3). Counts use the detailed completions and
 * the folded counts (ADR-0003); the other awards need the detailed history of the last 90 days.
 */
public object Awards {
    /** The household awards of the shared folder, in the order of [Award]. */
    public fun household(
        tasks: Collection<Task>,
        input: StatsInput,
        today: LocalDate,
        zone: TimeZone,
    ): List<EarnedAward> {
        val occurrences = CompletionStats.occurrences(input.completions)
        val timeline = timeline(occurrences.map { it.at.toLocalDateTime(zone).date }, input.folded)
        val histories =
            tasks.filter { it.recurrence != null }.map {
                TaskHistory.occurrences(
                    it,
                    input.completions,
                    zone,
                )
            }
        return listOfNotNull(
            timeline.reaching(1)?.let { EarnedAward(Award.FIRST_TOGETHER, it) },
            timeline.reaching(HUNDRED)?.let { EarnedAward(Award.COMPLETIONS_100, it) },
            timeline.reaching(FIVE_HUNDRED)?.let { EarnedAward(Award.COMPLETIONS_500, it) },
            timeline.reaching(THOUSAND)?.let { EarnedAward(Award.COMPLETIONS_1000, it) },
            perfectWeek(tasks, histories, input.completions, today, zone)?.let { EarnedAward(Award.PERFECT_WEEK, it) },
            streakReaching(histories, STREAK_10, zone)?.let { EarnedAward(Award.STREAK_10, it) },
            streakReaching(histories, STREAK_25, zone)?.let { EarnedAward(Award.STREAK_25, it) },
        ) + TimeAwards.household(tasks, zone)
    }

    /** The personal awards of [user], in the order of [Award]. */
    public fun personal(
        user: UserId,
        input: StatsInput,
        zone: TimeZone,
        /** For the time awards (ADR-0053 rule 6). */
        tasks: Collection<Task> = emptyList(),
        today: LocalDate? = null,
        compareTime: Boolean = false,
    ): List<EarnedAward> {
        val own = CompletionStats.occurrences(input.completions).filter { user in it.users }
        val days = own.map { it.at.toLocalDateTime(zone).date }
        val timeline = timeline(days, input.folded.filter { it.userId == user })
        val early =
            own
                .filter {
                    it.at
                        .toLocalDateTime(
                            zone,
                        ).hour < EARLY_HOUR
                }.map { it.at.toLocalDateTime(zone).date }
        return listOfNotNull(
            timeline.reaching(1)?.let { EarnedAward(Award.FIRST_COMPLETION, it) },
            timeline.reaching(FIFTY)?.let { EarnedAward(Award.OWN_50, it) },
            timeline.reaching(TWO_HUNDRED_FIFTY)?.let { EarnedAward(Award.OWN_250, it) },
            timeline.reaching(THOUSAND)?.let { EarnedAward(Award.OWN_1000, it) },
            early.sorted().getOrNull(EARLY_COUNT - 1)?.let { EarnedAward(Award.EARLY_BIRD, it) },
            daysInARow(days, DAYS_IN_A_ROW)?.let { EarnedAward(Award.SEVEN_DAYS, it) },
        ) + TimeAwards.personal(user, tasks, zone, today, compareTime)
    }

    /** Counts by day, oldest first: a folded month counts on its first day. */
    private fun timeline(
        days: List<LocalDate>,
        folded: List<FoldedCount>,
    ): List<Pair<LocalDate, Int>> =
        (days.map { it to 1 } + folded.map { LocalDate(it.month.year, it.month.month, 1) to it.count })
            .sortedBy { it.first }

    /** The day the running total reaches [count], or null. */
    private fun List<Pair<LocalDate, Int>>.reaching(count: Int): LocalDate? {
        var total = 0
        for ((day, add) in this) {
            total += add
            if (total >= count) return day
        }
        return null
    }

    /**
     * The last day of the first calendar week that is over, had at least one due chore, and in
     * which every due chore was done on time. A due date that passed without a completion fails
     * its week.
     */
    private fun perfectWeek(
        tasks: Collection<Task>,
        histories: List<List<DueOccurrence>>,
        completions: List<Completion>,
        today: LocalDate,
        zone: TimeZone,
    ): LocalDate? {
        val results = histories.flatten().map { it.due to it.onTime(zone) }.toMutableList()
        // The open occurrence of each chore: due, not done yet.
        tasks.filter { it.recurrence != null }.forEach { task ->
            // The due date does not depend on the time passed; the start of today will do.
            val due =
                Scheduler
                    .schedule(
                        task,
                        completions,
                        today.atStartOfDayIn(zone),
                        zone,
                    ).due
                    ?.toLocalDateTime(zone)
                    ?.date
            if (due != null && due < today) results += due to false
        }
        return results
            .groupBy({ weekStart(it.first) }, { it.second })
            .filter { (start, onTime) -> start.plus(DatePeriod(days = LAST_WEEKDAY)) < today && onTime.all { it } }
            .keys
            .minOrNull()
            ?.plus(DatePeriod(days = LAST_WEEKDAY))
    }

    /** The day of the occurrence that first made any chore's streak reach [length]. */
    private fun streakReaching(
        histories: List<List<DueOccurrence>>,
        length: Int,
        zone: TimeZone,
    ): LocalDate? =
        histories
            .mapNotNull { history ->
                var run = 0
                history.firstNotNullOfOrNull { occurrence ->
                    run = if (occurrence.onTime(zone)) run + 1 else 0
                    occurrence.occurrence.at
                        .toLocalDateTime(zone)
                        .date
                        .takeIf { run == length }
                }
            }.minOrNull()

    /** The last day of the first run of [length] days in a row. */
    private fun daysInARow(
        days: List<LocalDate>,
        length: Int,
    ): LocalDate? {
        var run = 0
        var previous: LocalDate? = null
        for (day in days.distinct().sorted()) {
            run = if (previous != null && previous.plus(DatePeriod(days = 1)) == day) run + 1 else 1
            if (run == length) return day
            previous = day
        }
        return null
    }

    private fun weekStart(day: LocalDate): LocalDate =
        day.minus(DatePeriod(days = day.dayOfWeek.isoDayNumber - DayOfWeek.MONDAY.isoDayNumber))

    private const val HUNDRED = 100
    private const val FIVE_HUNDRED = 500
    private const val THOUSAND = 1000
    private const val FIFTY = 50
    private const val TWO_HUNDRED_FIFTY = 250
    private const val STREAK_10 = 10
    private const val STREAK_25 = 25
    private const val EARLY_HOUR = 8
    private const val EARLY_COUNT = 10
    private const val DAYS_IN_A_ROW = 7
    private const val LAST_WEEKDAY = 6
}
