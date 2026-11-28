package io.github.tfar.tohoop.core.model

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

class DueSummariesTest {
    private val berlin = TimeZone.of("Europe/Berlin")
    private val created = Instant.parse("2026-01-01T08:00:00Z")

    private fun local(text: String) = LocalDateTime.parse(text).toInstant(berlin)

    private fun list(
        id: String,
        notify: Boolean,
    ) = TaskList(
        ListId(id),
        id.uppercase(),
        null,
        null,
        null,
        "",
        SortMode.MOST_OVERDUE,
        false,
        ListKind.HOUSEHOLD,
        notify,
    )

    private fun task(
        id: String,
        list: String,
        days: Int?,
    ) = Task(
        TaskId(id),
        ListId(list),
        id,
        "",
        null,
        "",
        days?.let { Recurrence.Floating(it) },
        false,
        emptySet(),
        created,
    )

    private fun done(
        task: String,
        at: Instant,
    ) = Completion(CompletionId("$task@$at"), TaskId(task), UserId("u"), DeviceId("d"), at)

    private val now = local("2026-11-28T19:00")
    private val lists =
        mapOf(
            ListId("bath") to list("bath", notify = true),
            ListId("garden") to list("garden", notify = false),
        )
    private val tasks =
        listOf(
            task("sink", "bath", 1), // done 3 days ago: 2 days overdue
            task("tub", "bath", 7), // done yesterday: not due
            task("mat", "bath", null), // one-time: never in the summary
            task("hedge", "garden", 1), // list notifications off
            task("towels", "bath", 2), // done 2 days ago: due today
        )
    private val completions =
        listOf(
            done("sink", now - 3.days),
            done("tub", now - 1.days),
            done("hedge", now - 5.days),
            done(
                "towels",
                now - 2.days,
            ),
        )

    @Test
    fun summaryHasDueRepeatingTasksOfNotifyingListsMostOverdueFirst() {
        val summary = DueSummaries.build(lists, tasks, completions, NotificationSettings(), now, berlin)
        assertEquals(LocalDate(2026, 11, 28), summary.date)
        assertEquals(listOf("sink" to 2, "towels" to 0), summary.tasks.map { it.title to it.overdueDays })
        assertEquals("BATH", summary.tasks.first().listName)
    }

    @Test
    fun personalOverrideWinsOverSharedSetting() {
        val settings = NotificationSettings(listOverrides = mapOf(ListId("bath") to false, ListId("garden") to true))
        val summary = DueSummaries.build(lists, tasks, completions, settings, now, berlin)
        assertEquals(listOf("hedge"), summary.tasks.map { it.title })
    }

    @Test
    fun showOnlyAfterTheTimeAndUntilDismissedToday() {
        val summary = DueSummaries.build(lists, tasks, completions, NotificationSettings(), now, berlin)
        assertTrue(DueSummaries.shouldShow(summary, NotificationSettings(summaryTime = LocalTime(18, 0)), now, berlin))
        assertFalse(DueSummaries.shouldShow(summary, NotificationSettings(summaryTime = LocalTime(20, 0)), now, berlin))
        val dismissedToday = NotificationSettings(summaryDismissedOn = LocalDate(2026, 11, 28))
        assertFalse(DueSummaries.shouldShow(summary, dismissedToday, now, berlin))
        val dismissedYesterday = NotificationSettings(summaryDismissedOn = LocalDate(2026, 11, 27))
        assertTrue(DueSummaries.shouldShow(summary, dismissedYesterday, now, berlin))
        assertFalse(DueSummaries.shouldShow(summary.copy(tasks = emptyList()), NotificationSettings(), now, berlin))
    }

    @Test
    fun nextTriggerIsTodayOrTomorrowAndKeepsLocalTimeAcrossDaylightSaving() {
        val settings = NotificationSettings(summaryTime = LocalTime(18, 0))
        assertEquals(local("2026-11-28T18:00"), DueSummaries.nextTrigger(settings, local("2026-11-28T09:00"), berlin))
        assertEquals(local("2026-11-29T18:00"), DueSummaries.nextTrigger(settings, local("2026-11-28T18:00"), berlin))
        // Europe/Berlin switches to summer time on 2026-03-29: the next day is 23 hours long.
        val next = DueSummaries.nextTrigger(settings, local("2026-03-28T19:00"), berlin)
        assertEquals(local("2026-03-29T18:00"), next)
    }
}
