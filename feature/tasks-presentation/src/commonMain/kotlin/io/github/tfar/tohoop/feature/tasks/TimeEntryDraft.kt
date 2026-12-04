package io.github.tfar.tohoop.feature.tasks

import io.github.tfar.tohoop.core.model.TimeEntry
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Duration
import kotlin.time.Instant

/**
 * A timed stretch while it is changed (ADR-0053 rule 2): the day it started, its start time and
 * its end time. An end time before the start time ends on the next day, so a stretch over
 * midnight can be fixed without a second date.
 */
public data class TimeEntryDraft(
    val day: LocalDate,
    val start: LocalTime,
    /** Null while the stretch runs. */
    val end: LocalTime?,
) {
    /** The end is on the day after [day]. */
    val endsNextDay: Boolean get() = end != null && end < start

    public fun startAt(zone: TimeZone): Instant = day.atTime(start).toInstant(zone)

    public fun endAt(zone: TimeZone): Instant? =
        end?.let { (if (endsNextDay) day.plus(DatePeriod(days = 1)) else day).atTime(it).toInstant(zone) }

    /** The length of the stretch; up to [now] while it runs. */
    public fun length(
        zone: TimeZone,
        now: Instant,
    ): Duration = (endAt(zone) ?: now) - startAt(zone)

    /** Nothing of the stretch lies after [now]. */
    public fun isPast(
        zone: TimeZone,
        now: Instant,
    ): Boolean = (endAt(zone) ?: startAt(zone)) <= now

    public companion object {
        public fun of(
            entry: TimeEntry,
            zone: TimeZone,
        ): TimeEntryDraft {
            val start = entry.start.toLocalDateTime(zone)
            return TimeEntryDraft(start.date, start.time, entry.end?.toLocalDateTime(zone)?.time)
        }
    }
}
