package io.github.tfar.tohoop.core.model

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant

/** On-time streaks and per-task statistics of repeating tasks (ADR-0038, issues #51, #52). */
class TaskHistoryTest {
    private val zone = TimeZone.of("Europe/Berlin")

    private fun local(text: String): Instant = LocalDateTime.parse(text).toInstant(zone)

    private fun weekly(createdAt: Instant = local("2026-11-02T08:00")) =
        Task(
            id = TaskId("bath"),
            listId = ListId("home"),
            title = "Bath",
            notes = "",
            quantity = null,
            sortKey = "",
            recurrence = Recurrence.Floating(7),
            done = false,
            tags = emptySet(),
            createdAt = createdAt,
        )

    private fun done(
        at: String,
        user: String = "anna",
    ) = Completion(CompletionId(at), TaskId("bath"), UserId(user), DeviceId("d"), local(at))

    @Test
    fun eachOccurrenceIsDueAfterThePreviousOne() {
        val history =
            TaskHistory.occurrences(
                weekly(),
                listOf(done("2026-11-02T10:00"), done("2026-11-09T09:00"), done("2026-11-20T09:00")),
                zone,
            )
        assertEquals(
            listOf(LocalDate(2026, 11, 2), LocalDate(2026, 11, 9), LocalDate(2026, 11, 16)),
            history.map { it.due },
        )
        assertEquals(listOf(true, true, false), history.map { it.onTime(zone) }, "the third was 4 days late")
    }

    @Test
    fun aLateOccurrenceResetsTheStreakAndTheBestRunStays() {
        val completions =
            listOf(
                "2026-11-02T10:00",
                "2026-11-09T09:00",
                "2026-11-16T09:00",
                // Due 11-23, done 11-25: late.
                "2026-11-25T09:00",
                "2026-12-01T09:00",
            ).map { done(it) }
        val streak = TaskHistory.streak(TaskHistory.occurrences(weekly(), completions, zone), zone)
        assertEquals(Streak(current = 1, best = 3), streak)
    }

    @Test
    fun twoPeopleAtOnceAreOneOccurrenceWithCreditForBoth() {
        val stats =
            TaskHistory.stats(
                weekly(),
                StatsInput(listOf(done("2026-11-02T10:00", "anna"), done("2026-11-02T10:10", "ben")), emptyList()),
                LocalDate(2026, 11, 3),
                zone,
            )
        assertEquals(1, stats?.total)
        assertEquals(mapOf(UserId("anna") to 1, UserId("ben") to 1), stats?.byUser)
    }

    @Test
    fun statsShowRateAverageAndPlan() {
        val completions = listOf("2026-11-02T10:00", "2026-11-09T10:00", "2026-11-20T10:00").map { done(it) }
        val stats = TaskHistory.stats(weekly(), StatsInput(completions, emptyList()), LocalDate(2026, 11, 21), zone)
        requireNotNull(stats)
        assertEquals(3, stats.total)
        assertEquals(2 to 3, stats.recentOnTime to stats.recentDue, "2 of 3 on time")
        assertEquals(9.0, stats.averageDays, "18 days for two intervals")
        assertEquals(7.0, stats.plannedDays)
        assertEquals(Streak(current = 0, best = 2), stats.streak)
        assertEquals(3, stats.heatMap.sumOf { it.count })
    }

    @Test
    fun aOneTimeTaskHasNoStats() {
        assertNull(
            TaskHistory.stats(
                weekly().copy(recurrence = null),
                StatsInput(emptyList(), emptyList()),
                LocalDate(2026, 11, 3),
                zone,
            ),
        )
    }

    @Test
    fun aPostponedDueDateCountsForOnTime() {
        val completions = listOf(done("2026-11-02T10:00"), done("2026-11-11T10:00"))
        val task = weekly().copy(postponed = mapOf(LocalDate(2026, 11, 9) to Postponement.To(LocalDate(2026, 11, 12))))
        val postponed = TaskHistory.occurrences(task, completions, zone)
        assertEquals(listOf(true, true), postponed.map { it.onTime(zone) })
    }

    @Test
    fun aSkipNeitherCountsNorBreaksTheStreak() {
        // Due 11-09 skipped, so the next one is due 11-16; done 11-15 is on time.
        val completions = listOf(done("2026-11-02T10:00"), done("2026-11-15T10:00"))
        val task = weekly().copy(postponed = mapOf(LocalDate(2026, 11, 9) to Postponement.Skip))
        val history = TaskHistory.occurrences(task, completions, zone)
        assertEquals(listOf(LocalDate(2026, 11, 2), LocalDate(2026, 11, 16)), history.map { it.due })
        assertEquals(Streak(current = 2, best = 2), TaskHistory.streak(history, zone))
    }
}
