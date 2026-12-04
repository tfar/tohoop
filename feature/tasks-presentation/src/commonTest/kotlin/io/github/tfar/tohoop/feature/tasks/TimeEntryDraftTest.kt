package io.github.tfar.tohoop.feature.tasks

import io.github.tfar.tohoop.core.model.TimeEntry
import io.github.tfar.tohoop.core.model.UserId
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

class TimeEntryDraftTest {
    private val zone = TimeZone.of("Europe/Berlin")
    private val now = Instant.parse("2026-12-04T12:00:00Z")

    @Test
    fun anEndBeforeTheStartEndsOnTheNextDay() {
        val draft = TimeEntryDraft(LocalDate(2026, 12, 2), LocalTime(23, 40), LocalTime(0, 25))

        assertTrue(draft.endsNextDay)
        assertEquals(Instant.parse("2026-12-02T23:25:00Z"), draft.endAt(zone))
        assertEquals(45.minutes, draft.length(zone, now))
    }

    @Test
    fun aStretchCanMoveToAnotherDay() {
        val entry =
            TimeEntry(
                "t1",
                UserId("anna"),
                Instant.parse("2026-12-03T08:00:00Z"),
                Instant.parse("2026-12-03T08:30:00Z"),
            )
        val moved = TimeEntryDraft.of(entry, zone).copy(day = LocalDate(2026, 12, 1))

        assertFalse(moved.endsNextDay)
        assertEquals(Instant.parse("2026-12-01T08:00:00Z"), moved.startAt(zone))
        assertEquals(Instant.parse("2026-12-01T08:30:00Z"), moved.endAt(zone))
    }

    @Test
    fun aRunningStretchHasNoEndAndCountsUpToNow() {
        val draft = TimeEntryDraft(LocalDate(2026, 12, 4), LocalTime(12, 30), null)

        assertNull(draft.endAt(zone))
        assertEquals(30.minutes, draft.length(zone, now))
        assertTrue(draft.isPast(zone, now))
    }

    @Test
    fun aStretchThatEndsLaterThanNowIsNotPast() {
        val draft = TimeEntryDraft(LocalDate(2026, 12, 4), LocalTime(12, 30), LocalTime(13, 30))

        assertFalse(draft.isPast(zone, now))
    }
}
