package io.github.tfar.tohoop.core.model

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

class SchedulerTest {
    private val berlin = TimeZone.of("Europe/Berlin")
    private val created = Instant.parse("2026-01-01T08:00:00Z")

    private fun task(
        id: String,
        recurrence: Recurrence?,
        title: String = id,
        createdAt: Instant = created,
    ) = Task(
        id = TaskId(id),
        listId = ListId("l"),
        title = title,
        notes = "",
        quantity = null,
        sortKey = "",
        recurrence = recurrence,
        done = false,
        tags = emptySet(),
        createdAt = createdAt,
    )

    private fun done(
        task: String,
        at: Instant,
        id: String = at.toString(),
    ) = Completion(CompletionId(id), TaskId(task), UserId("u"), DeviceId("dev_a"), at)

    private fun local(text: String) = LocalDateTime.parse(text).toInstant(berlin)

    @Test
    fun floatingIsDueIntervalAfterLastCompletion() {
        val lastDone = local("2026-11-20T18:00")
        val schedule =
            Scheduler.schedule(
                task("t", Recurrence.Floating(3)),
                listOf(done("t", lastDone)),
                local("2026-11-24T18:00"),
                berlin,
            )
        assertEquals(lastDone, schedule.lastDone)
        assertEquals(local("2026-11-23T18:00"), schedule.due)
        assertEquals(1.0 / 3, checkNotNull(schedule.overdueRatio), 1e-9)
    }

    @Test
    fun floatingKeepsLocalTimeAcrossDaylightSavingChange() {
        // Europe/Berlin switches to summer time on 2026-03-29.
        val lastDone = local("2026-03-28T09:00")
        val schedule =
            Scheduler.schedule(
                task("t", Recurrence.Floating(1)),
                listOf(done("t", lastDone)),
                lastDone,
                berlin,
            )
        val due = checkNotNull(schedule.due)
        assertEquals(LocalDateTime.parse("2026-03-29T09:00"), due.toLocalDateTime(berlin))
        assertEquals(23.hours, due - lastDone)
    }

    @Test
    fun neverDoneTaskIsDueAtCreation() {
        val schedule = Scheduler.schedule(task("t", Recurrence.Floating(7)), emptyList(), created + 14.days, berlin)
        assertNull(schedule.lastDone)
        assertEquals(created, schedule.due)
        assertEquals(2.0, checkNotNull(schedule.overdueRatio), 1e-9)
    }

    @Test
    fun taskWithoutRecurrenceHasNoDueDate() {
        val schedule = Scheduler.schedule(task("t", null), listOf(done("t", created)), created, berlin)
        assertEquals(created, schedule.lastDone)
        assertNull(schedule.due)
        assertNull(schedule.overdueRatio)
    }

    @Test
    fun everyNDaysFollowsAnchorNotCompletion() {
        val recurrence = Recurrence.EveryNDays(14, LocalDate(2026, 11, 2))
        val late = done("t", local("2026-11-05T20:00")) // three days late for the 2 Nov occurrence
        val schedule = Scheduler.schedule(task("t", recurrence), listOf(late), local("2026-11-06T12:00"), berlin)
        assertEquals(local("2026-11-16T00:00"), schedule.due)
    }

    @Test
    fun everyNDaysCompletedOnOccurrenceDayMovesToNextOccurrence() {
        val recurrence = Recurrence.EveryNDays(7, LocalDate(2026, 11, 2))
        val schedule =
            Scheduler.schedule(
                task("t", recurrence),
                listOf(done("t", local("2026-11-09T07:00"))),
                local("2026-11-09T08:00"),
                berlin,
            )
        assertEquals(local("2026-11-16T00:00"), schedule.due)
    }

    @Test
    fun weekdaysPickNextMatchingDay() {
        val recurrence = Recurrence.Weekdays(setOf(DayOfWeek.MONDAY, DayOfWeek.THURSDAY))
        // 2026-11-26 is a Thursday.
        val schedule =
            Scheduler.schedule(
                task("t", recurrence),
                listOf(done("t", local("2026-11-26T19:00"))),
                local("2026-11-27T10:00"),
                berlin,
            )
        assertEquals(local("2026-11-30T00:00"), schedule.due)
        assertEquals(3.5.days, Scheduler.interval(recurrence))
    }

    private val everyMonday = Recurrence.Weekdays(setOf(DayOfWeek.MONDAY))

    @Test
    fun fixedNeverDoneIsDueAtFirstScheduledDateAfterCreation() {
        // 2026-11-24 is a Tuesday. ADR-0011 rule 2: not overdue at once.
        val created = local("2026-11-24T15:00")
        val schedule = Scheduler.schedule(task("t", everyMonday, createdAt = created), emptyList(), created, berlin)
        assertEquals(local("2026-11-30T00:00"), schedule.due)
        assertTrue(checkNotNull(schedule.overdueRatio) < 0)
    }

    @Test
    fun fixedNeverDoneCreatedOnScheduledDayIsDueThatDay() {
        val created = local("2026-11-23T10:00") // a Monday
        val schedule = Scheduler.schedule(task("t", everyMonday, createdAt = created), emptyList(), created, berlin)
        assertEquals(local("2026-11-23T00:00"), schedule.due)
    }

    @Test
    fun everyNDaysNeverDoneCreatedBeforeAnchorIsDueAtAnchor() {
        val recurrence = Recurrence.EveryNDays(14, LocalDate(2026, 12, 7))
        val created = local("2026-11-24T15:00")
        val schedule = Scheduler.schedule(task("t", recurrence, createdAt = created), emptyList(), created, berlin)
        assertEquals(local("2026-12-07T00:00"), schedule.due)
    }

    @Test
    fun completionOneDayEarlyCoversTheNextDate() {
        // Done on Sunday 2026-11-29: covers Monday 2026-11-30, so next due is 2026-12-07.
        val sunday = local("2026-11-29T20:00")
        val schedule = Scheduler.schedule(task("t", everyMonday), listOf(done("t", sunday)), sunday, berlin)
        assertEquals(local("2026-12-07T00:00"), schedule.due)
    }

    @Test
    fun completionTwoDaysLateCoversThePreviousDate() {
        // Done on Wednesday 2026-11-25: covers Monday 2026-11-23, so next due is 2026-11-30.
        val wednesday = local("2026-11-25T09:00")
        val schedule = Scheduler.schedule(task("t", everyMonday), listOf(done("t", wednesday)), wednesday, berlin)
        assertEquals(local("2026-11-30T00:00"), schedule.due)
    }

    @Test
    fun tieBetweenTwoDatesCoversTheLaterDate() {
        // Dates 23, 25, 27 Nov. Done on the 26th: one day from the 25th and from the 27th.
        val recurrence = Recurrence.EveryNDays(2, LocalDate(2026, 11, 23))
        val doneAt = local("2026-11-26T12:00")
        val schedule = Scheduler.schedule(task("t", recurrence), listOf(done("t", doneAt)), doneAt, berlin)
        assertEquals(local("2026-11-29T00:00"), schedule.due)
    }

    @Test
    fun fixedDueDateStaysAtLocalMidnightAcrossDaylightSavingEnd() {
        // Europe/Berlin returns to standard time on 2026-10-25.
        val monday = local("2026-10-19T08:00")
        val due =
            checkNotNull(Scheduler.schedule(task("t", everyMonday), listOf(done("t", monday)), monday, berlin).due)
        assertEquals(LocalDateTime.parse("2026-10-26T00:00"), due.toLocalDateTime(berlin))
    }

    @Test
    fun newestCompletionOfTheTaskCounts() {
        val completions =
            listOf(
                done("t", local("2026-11-01T10:00")),
                done("t", local("2026-11-10T10:00")),
                done("other", local("2026-11-20T10:00")),
            )
        assertEquals(
            local("2026-11-10T10:00"),
            Scheduler.schedule(task("t", Recurrence.Floating(1)), completions, created, berlin).lastDone,
        )
    }

    @Test
    fun mostOverdueRanksLateDailyAboveSlightlyLateMonthly() {
        val now = local("2026-11-28T12:00")
        val daily = task("daily", Recurrence.Floating(1))
        val monthly = task("monthly", Recurrence.Floating(30))
        val notDue = task("weekly", Recurrence.Floating(7))
        val plain = task("plain", null)
        val completions =
            listOf(
                done("daily", now - 2.days), // 1 day late: ratio 1.0
                done("monthly", now - 33.days), // 3 days late: ratio 0.1
                done("weekly", now - 1.days), // not due: ratio < 0
            )
        val all = listOf(plain, notDue, monthly, daily)
        val schedules = all.associate { it.id to Scheduler.schedule(it, completions, now, berlin) }
        val order = TaskOrdering.sort(all, SortMode.MOST_OVERDUE, schedules).map { it.id.value }
        assertEquals(listOf("daily", "monthly", "weekly", "plain"), order)
    }

    @Test
    fun otherSortModes() {
        val a = task("1", null, title = "banana").copy(sortKey = "b", tags = setOf(TagId("s2")))
        val b = task("2", null, title = "Apple").copy(sortKey = "c", tags = setOf(TagId("s1")))
        val c = task("3", null, title = "cherry").copy(sortKey = "a")
        val tasks = listOf(a, b, c)
        assertEquals(listOf("3", "1", "2"), TaskOrdering.sort(tasks, SortMode.MANUAL).map { it.id.value })
        assertEquals(listOf("2", "1", "3"), TaskOrdering.sort(tasks, SortMode.ALPHABETICAL).map { it.id.value })
        val tagNames = mapOf(TagId("s1") to "Rewe", TagId("s2") to "Aldi")
        assertEquals(
            listOf("1", "2", "3"),
            TaskOrdering.sort(tasks, SortMode.TAG, tagNames = tagNames).map { it.id.value },
        )
        assertTrue(TaskOrdering.sort(emptyList(), SortMode.TAG).isEmpty())
    }

    @Test
    fun skipFloatingMovesOnOneIntervalAndNamesTheOccurrence() {
        val lastDone = local("2026-11-20T18:00")
        val base = task("t", Recurrence.Floating(7))
        val skipped = base.copy(postponed = mapOf(LocalDate(2026, 11, 27) to Postponement.Skip))
        val schedule = Scheduler.schedule(skipped, listOf(done("t", lastDone)), local("2026-11-28T08:00"), berlin)
        assertEquals(local("2026-12-04T18:00"), schedule.due)
        assertEquals(LocalDate(2026, 12, 4), schedule.occurrence, "the next occurrence can be skipped too")
        val again = skipped.copy(postponed = skipped.postponed + (LocalDate(2026, 12, 4) to Postponement.Skip))
        assertEquals(
            local("2026-12-11T18:00"),
            Scheduler.schedule(again, listOf(done("t", lastDone)), local("2026-11-28T08:00"), berlin).due,
        )
    }

    @Test
    fun skipFixedGoesToTheNextScheduledDate() {
        val weekdays = Recurrence.Weekdays(setOf(DayOfWeek.MONDAY, DayOfWeek.THURSDAY))
        val lastDone = local("2026-11-23T09:00") // Monday
        val task = task("t", weekdays).copy(postponed = mapOf(LocalDate(2026, 11, 26) to Postponement.Skip))
        val schedule = Scheduler.schedule(task, listOf(done("t", lastDone)), local("2026-11-27T08:00"), berlin)
        assertEquals(local("2026-11-30T00:00"), schedule.due, "Thursday skipped, so Monday")
    }

    @Test
    fun postponeKeepsTheOccurrenceDateAndMovesTheDueDate() {
        val lastDone = local("2026-11-20T18:00")
        val task =
            task("t", Recurrence.Floating(7))
                .copy(postponed = mapOf(LocalDate(2026, 11, 27) to Postponement.To(LocalDate(2026, 11, 29))))
        val schedule = Scheduler.schedule(task, listOf(done("t", lastDone)), local("2026-11-28T08:00"), berlin)
        assertEquals(local("2026-11-29T18:00"), schedule.due)
        assertEquals(LocalDate(2026, 11, 27), schedule.occurrence)
        assertTrue(!Scheduler.isOpen(task, listOf(done("t", lastDone)), local("2026-11-28T08:00"), berlin))
    }

    @Test
    fun floatingMonthsKeepTheDayOfTheMonth() {
        val lastDone = local("2026-01-31T10:00")
        val schedule =
            Scheduler.schedule(task("t", Recurrence.Floating.months(1)), listOf(done("t", lastDone)), lastDone, berlin)
        assertEquals(local("2026-02-28T10:00"), schedule.due, "February has no 31st")
        assertEquals(30.days, Scheduler.interval(Recurrence.Floating.months(1)))
    }

    @Test
    fun fixedMonthsFollowTheAnchorAndTheMonthEnd() {
        val monthly = Recurrence.EveryNDays.months(1, LocalDate(2026, 1, 31))
        val created = local("2026-01-01T08:00")
        val never = Scheduler.schedule(task("t", monthly, createdAt = created), emptyList(), created, berlin)
        assertEquals(local("2026-01-31T00:00"), never.due)
        // Done on Jan 31: next is Feb 28, then Mar 31 (always from the anchor, no drift).
        val afterJan =
            Scheduler.schedule(
                task("t", monthly, createdAt = created),
                listOf(done("t", local("2026-01-31T09:00"))),
                created,
                berlin,
            )
        assertEquals(local("2026-02-28T00:00"), afterJan.due)
        val afterFeb =
            Scheduler.schedule(
                task("t", monthly, createdAt = created),
                listOf(done("t", local("2026-02-28T09:00"))),
                created,
                berlin,
            )
        assertEquals(local("2026-03-31T00:00"), afterFeb.due)
        val quarterly = Recurrence.EveryNDays.months(3, LocalDate(2026, 1, 15))
        val afterQ =
            Scheduler.schedule(
                task("t", quarterly, createdAt = created),
                listOf(done("t", local("2026-04-14T09:00"))),
                created,
                berlin,
            )
        assertEquals(local("2026-07-15T00:00"), afterQ.due, "one day early covers April 15")
    }

    @Test
    fun aWeekRhythmSkipsTheWeeksBetween() {
        // Every 2 weeks on Monday and Thursday, from the week of Monday 2026-11-30.
        val rhythm =
            Recurrence.Weekdays(
                setOf(DayOfWeek.MONDAY, DayOfWeek.THURSDAY),
                weeks = 2,
                anchor = LocalDate(2026, 11, 30),
            )
        val created = local("2026-11-30T08:00")
        val afterThursday =
            Scheduler.schedule(
                task("t", rhythm, createdAt = created),
                listOf(done("t", local("2026-12-03T09:00"))),
                created,
                berlin,
            )
        assertEquals(local("2026-12-14T00:00"), afterThursday.due, "the week of Dec 7 is left out")
        assertEquals(7.days, Scheduler.interval(rhythm), "2 weeks for 2 days")
    }
}
