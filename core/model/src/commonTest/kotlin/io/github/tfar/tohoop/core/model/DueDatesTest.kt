package io.github.tfar.tohoop.core.model

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.hours

/** Due dates of one-time tasks: quick add and schedule (ADR-0041). */
class DueDatesTest {
    // Thursday.
    private val today = LocalDate(2026, 12, 3)

    private fun parse(
        text: String,
        ignore: Set<QuickAddPart> = emptySet(),
    ) = QuickAdd.parse(text, quantities = false, ignore = ignore, today = today)

    @Test
    fun todayAndTomorrowInThreeLanguages() {
        assertEquals("Call plumber" to today, parse("Call plumber today").let { it.title to it.due })
        assertEquals(LocalDate(2026, 12, 4), parse("Klempner anrufen morgen").due)
        assertEquals(LocalDate(2026, 12, 4), parse("Klempner anrufen bis morgen").due)
        assertEquals(today, parse("Klempner anropen vundaag").due)
        assertEquals("bis morgen", parse("Klempner anrufen bis morgen").found[QuickAddPart.DUE])
    }

    @Test
    fun aWeekdayIsTheNextOneFromTodayOn() {
        assertEquals(LocalDate(2026, 12, 4), parse("Insurance by Friday").due)
        assertEquals(LocalDate(2026, 12, 4), parse("Versicherung bis Freitag").due)
        assertEquals(LocalDate(2026, 12, 7), parse("Versekern an'n Maandag").due)
        assertEquals(today, parse("Bring bins out Thursday").due, "today's weekday is today")
        assertEquals("Insurance", parse("Insurance by Friday").title)
    }

    @Test
    fun aDayOfTheMonthIsTheNextOneFromTodayOn() {
        assertEquals(LocalDate(2026, 12, 15), parse("Renew insurance on the 15th").due)
        assertEquals(LocalDate(2027, 1, 2), parse("Renew insurance by the 2nd").due, "past this month: next month")
        assertEquals(LocalDate(2026, 12, 15), parse("Versicherung verlängern am 15.").due)
        assertEquals(LocalDate(2026, 12, 20), parse("Versekern bet to'n 20.").due)
        val november30 = QuickAdd.parse("Pay rent on the 31st", quantities = false, today = LocalDate(2026, 11, 30))
        assertEquals(LocalDate(2026, 12, 31), november30.due, "November has no 31st")
    }

    @Test
    fun titlesThatOnlyLookLikeDatesStay() {
        assertNull(parse("Party Fr").due, "short names do not count")
        assertNull(parse("Kapitel 15.").due, "a German day of the month needs a word before it")
        assertNull(parse("Morgen").due, "the title would be empty")
        assertNull(parse("Insurance by Friday", ignore = setOf(QuickAddPart.DUE)).due, "kept as text")
        assertNull(QuickAdd.parse("Call plumber today", quantities = false).due, "no date without today")
        assertNull(parse("Bad putzen jeden Samstag", ignore = setOf(QuickAddPart.REPEAT)).due, "a repeat kept as text")
        val repeating = parse("Müll rausbringen jeden Freitag")
        assertEquals(null to true, repeating.due to (repeating.recurrence != null), "a repeat phrase wins")
    }

    @Test
    fun aOneTimeTaskIsDueOnItsDateUntilDone() {
        val zone = TimeZone.UTC
        val task =
            Task(
                id = TaskId("t"),
                listId = ListId("l"),
                title = "Insurance",
                notes = "",
                quantity = null,
                sortKey = "",
                recurrence = null,
                done = false,
                tags = emptySet(),
                createdAt = today.atStartOfDayIn(zone),
                due = LocalDate(2026, 12, 1),
            )
        val now = today.atStartOfDayIn(zone) + 12.hours
        val schedule = Scheduler.schedule(task, emptyList(), now, zone)
        assertEquals(LocalDate(2026, 12, 1).atStartOfDayIn(zone), schedule.due)
        assertEquals(2.5, schedule.overdueRatio, "days overdue, as a daily chore")
        assertNull(Scheduler.schedule(task.copy(done = true), emptyList(), now, zone).due, "done: no longer due")
    }
}
