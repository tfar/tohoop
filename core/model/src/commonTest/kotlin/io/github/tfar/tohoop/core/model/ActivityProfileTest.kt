package io.github.tfar.tohoop.core.model

import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/** ADR-0024: 6 day parts × weekday/weekend, intervals within the Often and Rarely bounds. */
class ActivityProfileTest {
    private val berlin = TimeZone.of("Europe/Berlin")

    // Monday 2026-11-30, 12:00 in Berlin.
    private val now = LocalDateTime(2026, 11, 30, 12, 0).toInstant(berlin)

    private fun at(
        daysAgo: Int,
        hour: Int,
        minute: Int = 0,
    ): Instant {
        val date = (now - daysAgo.days).toLocalDateTime(berlin).date
        return LocalDateTime(date, LocalTime(hour, minute)).toInstant(berlin)
    }

    /** Six changes per hour on every weekday evening (20:00–24:00) in the last 4 weeks. */
    private fun busyWeekdayEvenings(): List<Instant> =
        (1..27).flatMap { daysAgo ->
            val date = (now - daysAgo.days).toLocalDateTime(berlin).date
            val weekend = date.dayOfWeek.ordinal >= 5
            if (weekend) emptyList() else (0 until 24).map { at(daysAgo, 20 + it / 6, (it % 6) * 10) }
        }

    @Test
    fun withoutHistoryThereIsNoProfileAndQuietTimesUseTheUpperBounds() {
        val profile = ActivityProfile.of(emptyList(), now, berlin)
        assertFalse(profile.hasEnoughHistory)
        assertEquals(15.minutes, profile.foregroundInterval(now))
        assertEquals(4.hours, profile.backgroundInterval(now))
    }

    @Test
    fun busyTimesSyncOftenAndQuietTimesRarely() {
        val profile = ActivityProfile.of(busyWeekdayEvenings(), now, berlin)
        assertTrue(profile.hasEnoughHistory)
        val tuesdayEvening = now + 1.days + 9.hours // Tuesday 21:00
        // 19 busy evenings in a window with 21 weekdays (the window's first and last day count too).
        assertEquals(19.0 * 24 / (21 * 4), profile.rateAt(tuesdayEvening), 0.001)
        // Mean gap about 11 minutes: a quarter while open, half (but at least 15 minutes) in the background.
        val open = profile.foregroundInterval(tuesdayEvening)
        assertTrue(open in 2.5.minutes..3.minutes, "was $open")
        assertEquals(15.minutes, profile.backgroundInterval(tuesdayEvening))

        val tuesdayNight = now + 1.days - 9.hours // Tuesday 03:00
        assertEquals(15.minutes, profile.foregroundInterval(tuesdayNight))
        assertEquals(4.hours, profile.backgroundInterval(tuesdayNight))
    }

    @Test
    fun weekendsAreSeparateFromWeekdays() {
        val profile = ActivityProfile.of(busyWeekdayEvenings(), now, berlin)
        val saturdayEvening = now + 5.days + 9.hours // Saturday 21:00
        assertEquals(0.0, profile.rateAt(saturdayEvening))
        assertEquals(15.minutes, profile.foregroundInterval(saturdayEvening))
    }

    @Test
    fun changesOutsideTheWindowDoNotCount() {
        val old = (29..40).map { at(it, 21) }
        val profile = ActivityProfile.of(old, now, berlin)
        assertFalse(profile.hasEnoughHistory)
        assertEquals(0.0, profile.rateAt(now + 1.days + 9.hours))
    }

    @Test
    fun aFewDaysOfHistoryAreNotEnough() {
        val recent = (1..5).map { at(it, 21) }
        assertFalse(ActivityProfile.of(recent, now, berlin).hasEnoughHistory)
        val week = (1..8).map { at(it, 21) }
        assertTrue(ActivityProfile.of(week, now, berlin).hasEnoughHistory)
    }
}
