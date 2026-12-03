package io.github.tfar.tohoop.feature.tasks

import io.github.tfar.tohoop.core.model.Recurrence
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

/** Units, calendar months, week rhythms and start dates in the repeat editor (ADR-0042). */
class RecurrenceDraftTest {
    private val today = LocalDate(2026, 12, 3)

    private fun RecurrenceDraft.saved(stored: Recurrence? = null) = toRecurrence(stored, today)?.value

    @Test
    fun weeksAreStoredAsDaysAndMonthsAsCalendarMonths() {
        assertEquals(
            Recurrence.Floating(14),
            RecurrenceDraft(RepeatKind.AFTER_DONE, "2", unit = IntervalUnit.WEEKS).saved(),
        )
        assertEquals(
            Recurrence.Floating.months(3),
            RecurrenceDraft(RepeatKind.AFTER_DONE, "3", unit = IntervalUnit.MONTHS).saved(),
        )
        val start = LocalDate(2026, 12, 15)
        assertEquals(
            Recurrence.EveryNDays.months(1, start),
            RecurrenceDraft(RepeatKind.EVERY_N_DAYS, "1", unit = IntervalUnit.MONTHS, anchor = start).saved(),
            "every month on the 15th",
        )
    }

    @Test
    fun aWeekRhythmStartsInTheChosenWeek() {
        val draft = RecurrenceDraft(RepeatKind.WEEKDAYS, weekdays = setOf(DayOfWeek.MONDAY), weeks = "2")
        assertEquals(Recurrence.Weekdays(setOf(DayOfWeek.MONDAY), 2, today), draft.saved())
        assertEquals(
            Recurrence.Weekdays(setOf(DayOfWeek.MONDAY)),
            draft.copy(weeks = "1").saved(),
            "every week needs no start",
        )
        assertNull(draft.copy(weeks = "0").toRecurrence(null, today), "invalid input")
    }

    @Test
    fun storedRepeatsOpenInTheLargestUnitThatFits() {
        assertEquals(IntervalUnit.WEEKS to "2", Recurrence.Floating(14).toDraft().let { it.unit to it.count })
        assertEquals(IntervalUnit.DAYS to "10", Recurrence.Floating(10).toDraft().let { it.unit to it.count })
        assertEquals(
            IntervalUnit.MONTHS to "1",
            Recurrence.Floating
                .months(1)
                .toDraft()
                .let { it.unit to it.count },
        )
        val monthly = Recurrence.EveryNDays.months(1, LocalDate(2026, 1, 31))
        assertEquals(monthly, monthly.toDraft().saved(stored = monthly), "unchanged on save")
    }

    @Test
    fun theLimitDependsOnTheUnit() {
        assertFalse(RecurrenceDraft(RepeatKind.AFTER_DONE, "121", unit = IntervalUnit.MONTHS).countValid)
        assertEquals(true, RecurrenceDraft(RepeatKind.AFTER_DONE, "121", unit = IntervalUnit.DAYS).countValid)
    }
}
