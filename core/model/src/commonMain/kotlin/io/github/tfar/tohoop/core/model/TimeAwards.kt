package io.github.tfar.tohoop.core.model

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours

/** Awards for tracked time (ADR-0053 rule 6). Pure. */
internal object TimeAwards {
    fun household(
        tasks: Collection<Task>,
        zone: TimeZone,
    ): List<EarnedAward> {
        val stretches = finished(tasks).sortedBy { it.end }
        return listOfNotNull(
            reaching(stretches, TEN, zone)?.let { EarnedAward(Award.HOURS_10, it) },
            reaching(stretches, FIFTY, zone)?.let { EarnedAward(Award.HOURS_50, it) },
            reaching(stretches, HUNDRED, zone)?.let { EarnedAward(Award.HOURS_100, it) },
        )
    }

    fun personal(
        user: UserId,
        tasks: Collection<Task>,
        zone: TimeZone,
        today: LocalDate?,
        compareTime: Boolean,
    ): List<EarnedAward> {
        val own = finished(tasks).filter { it.user == user }.sortedBy { it.end }
        val first =
            own
                .firstOrNull()
                ?.end
                ?.toLocalDateTime(zone)
                ?.date
        return listOfNotNull(
            first?.let { EarnedAward(Award.FIRST_TIMED, it) },
            reaching(own, TEN, zone)?.let { EarnedAward(Award.OWN_HOURS_10, it) },
        ) +
            if (compareTime && today != null) {
                listOfNotNull(
                    firstTop(user, tasks, TimePeriod.WEEK, own, today, zone)?.let { EarnedAward(Award.TOP_WEEK, it) },
                    firstTop(user, tasks, TimePeriod.MONTH, own, today, zone)?.let { EarnedAward(Award.TOP_MONTH, it) },
                )
            } else {
                emptyList()
            }
    }

    private fun finished(tasks: Collection<Task>): List<TimeEntry> =
        tasks.flatMap { it.timeLog }.filter {
            it.end !=
                null
        }

    /** The day the stretches, in order, add up to [hours]. */
    private fun reaching(
        stretches: List<TimeEntry>,
        hours: Int,
        zone: TimeZone,
    ): LocalDate? {
        var total = Duration.ZERO
        return stretches
            .firstOrNull { entry ->
                total += checkNotNull(entry.end) - entry.start
                total >= hours.hours
            }?.end
            ?.toLocalDateTime(zone)
            ?.date
    }

    /**
     * The last day of the first finished [period] in which [user] tracked strictly the most time
     * of at least two people who tracked time.
     */
    private fun firstTop(
        user: UserId,
        tasks: Collection<Task>,
        period: TimePeriod,
        own: List<TimeEntry>,
        today: LocalDate,
        zone: TimeZone,
    ): LocalDate? =
        own
            .map { TimePeriods.start(period, it.start.toLocalDateTime(zone).date) }
            .distinct()
            .sorted()
            .firstOrNull { start ->
                val end = TimePeriods.end(period, start)
                if (end > today) return@firstOrNull false
                val from = start.atStartOfDayIn(zone)
                val to = end.atStartOfDayIn(zone)
                val times = TimeTracking.byUser(tasks, from, to, to)
                val mine = times[user] ?: Duration.ZERO
                times.size >= 2 && times.filterKeys { it != user }.values.all { it < mine }
            }?.let { kotlinx.datetime.LocalDate.fromEpochDays(TimePeriods.end(period, it).toEpochDays() - 1) }

    private const val TEN = 10
    private const val FIFTY = 50
    private const val HUNDRED = 100
}
