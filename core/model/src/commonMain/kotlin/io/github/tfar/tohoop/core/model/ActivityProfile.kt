package io.github.tfar.tohoop.core.model

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/**
 * How busy the household is (ADR-0024): changes per hour in 12 buckets, 6 day parts of 4 hours
 * × weekday or weekend, in the device's time zone. Pure, so tests can call it directly.
 */
public class ActivityProfile private constructor(
    private val rates: DoubleArray,
    private val timeZone: TimeZone,
    /** False with less than [MIN_HISTORY] of data: callers use the Normal preset. */
    public val hasEnoughHistory: Boolean,
) {
    /** Changes per hour in the bucket of [at]. */
    public fun rateAt(at: Instant): Double = rates[bucketOf(at, timeZone)]

    /** The interval while the app is open: a quarter of the mean gap, 1 to 15 minutes. */
    public fun foregroundInterval(at: Instant): Duration =
        interval(rateAt(at), FOREGROUND_FRACTION, FOREGROUND_MIN, FOREGROUND_MAX)

    /** The interval in the background: half of the mean gap, 15 minutes to 4 hours. */
    public fun backgroundInterval(at: Instant): Duration =
        interval(rateAt(at), BACKGROUND_FRACTION, BACKGROUND_MIN, BACKGROUND_MAX)

    public companion object {
        /** The window of history that counts. */
        public val WINDOW: Duration = 28.days

        /** Less history than this gives no profile. */
        public val MIN_HISTORY: Duration = 7.days

        public val FOREGROUND_MIN: Duration = 1.minutes
        public val FOREGROUND_MAX: Duration = 15.minutes
        public val BACKGROUND_MIN: Duration = 15.minutes
        public val BACKGROUND_MAX: Duration = 4.hours

        private const val FOREGROUND_FRACTION = 0.25
        private const val BACKGROUND_FRACTION = 0.5
        private const val PARTS = 6
        private const val PART_HOURS = 4
        private const val BUCKETS = PARTS * 2

        /** The profile of [events] (times of changes by other devices) in the [WINDOW] before [now]. */
        public fun of(
            events: List<Instant>,
            now: Instant,
            timeZone: TimeZone,
        ): ActivityProfile {
            val start = now - WINDOW
            val recent = events.filter { it in start..now }
            val counts = IntArray(BUCKETS)
            recent.forEach { counts[bucketOf(it, timeZone)]++ }
            val (weekdays, weekendDays) = dayCounts(start, now, timeZone)
            val rates =
                DoubleArray(BUCKETS) { bucket ->
                    val days = if (bucket < PARTS) weekdays else weekendDays
                    if (days == 0) 0.0 else counts[bucket].toDouble() / (days * PART_HOURS)
                }
            val oldest = recent.minOrNull()
            return ActivityProfile(rates, timeZone, oldest != null && now - oldest >= MIN_HISTORY)
        }

        private fun bucketOf(
            at: Instant,
            timeZone: TimeZone,
        ): Int {
            val local = at.toLocalDateTime(timeZone)
            val part = local.hour / PART_HOURS
            return if (local.date.isWeekend()) PARTS + part else part
        }

        /** Weekdays and weekend days in the window. */
        private fun dayCounts(
            start: Instant,
            end: Instant,
            timeZone: TimeZone,
        ): Pair<Int, Int> {
            var date = start.toLocalDateTime(timeZone).date
            val last = end.toLocalDateTime(timeZone).date
            var weekdays = 0
            var weekend = 0
            while (date <= last) {
                if (date.isWeekend()) weekend++ else weekdays++
                date = LocalDate.fromEpochDays(date.toEpochDays() + 1)
            }
            return weekdays to weekend
        }

        private fun LocalDate.isWeekend(): Boolean = dayOfWeek == DayOfWeek.SATURDAY || dayOfWeek == DayOfWeek.SUNDAY

        /** [fraction] of the mean gap between changes, within the bounds. No changes: the upper bound. */
        private fun interval(
            rate: Double,
            fraction: Double,
            min: Duration,
            max: Duration,
        ): Duration {
            if (rate <= 0.0) return max
            val gap = 1.hours / rate
            return (gap * fraction).coerceIn(min, max)
        }
    }
}
