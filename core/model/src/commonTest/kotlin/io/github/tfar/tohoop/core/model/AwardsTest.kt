package io.github.tfar.tohoop.core.model

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.YearMonth
import kotlinx.datetime.toInstant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant

/** Household and personal awards from the history (ADR-0038 rule 3, issue #53). */
class AwardsTest {
    private val zone = TimeZone.of("Europe/Berlin")

    private fun local(text: String): Instant = LocalDateTime.parse(text).toInstant(zone)

    private fun task(
        id: String,
        recurrence: Recurrence? = Recurrence.Floating(7),
    ) = Task(
        id = TaskId(id),
        listId = ListId("home"),
        title = id,
        notes = "",
        quantity = null,
        sortKey = "",
        recurrence = recurrence,
        done = false,
        tags = emptySet(),
        createdAt = local("2026-11-02T08:00"),
    )

    private fun done(
        task: String,
        at: String,
        user: String = "anna",
    ) = Completion(CompletionId("$task@$at@$user"), TaskId(task), UserId(user), DeviceId("d"), local(at))

    private fun awards(list: List<EarnedAward>) = list.associate { it.award to it.on }

    @Test
    fun countsIncludeFoldedMonthsAndNameTheDayTheyWereReached() {
        val folded = listOf(FoldedCount(TaskId("bath"), UserId("anna"), YearMonth(2026, 7), 99))
        val input = StatsInput(listOf(done("bath", "2026-11-03T10:00")), folded)
        val earned = awards(Awards.household(listOf(task("bath")), input, LocalDate(2026, 11, 4), zone))
        assertEquals(LocalDate(2026, 7, 1), earned[Award.FIRST_TOGETHER])
        assertEquals(LocalDate(2026, 11, 3), earned[Award.COMPLETIONS_100], "the 100th occurrence")
        assertTrue(Award.COMPLETIONS_500 !in earned)
    }

    @Test
    fun aPerfectWeekNeedsEveryDueChoreOnTimeAndTheWeekToBeOver() {
        // Week of Mon 2026-11-02: both chores due and done that day. Week of 11-09: bath done late.
        val completions =
            listOf(
                done("bath", "2026-11-02T10:00"),
                done("dishes", "2026-11-02T11:00"),
                done("bath", "2026-11-12T10:00"),
                done("dishes", "2026-11-09T11:00"),
            )
        val tasks = listOf(task("bath"), task("dishes"))
        val duringTheWeek =
            awards(Awards.household(tasks, StatsInput(completions, emptyList()), LocalDate(2026, 11, 6), zone))
        assertTrue(Award.PERFECT_WEEK !in duringTheWeek, "the week is not over")
        val after = awards(Awards.household(tasks, StatsInput(completions, emptyList()), LocalDate(2026, 11, 20), zone))
        assertEquals(LocalDate(2026, 11, 8), after[Award.PERFECT_WEEK], "Sunday of the first perfect week")
    }

    @Test
    fun aStreakOfTenOnAnyChoreEarnsTheStreakAward() {
        val weekly =
            (0 until 10).map { week ->
                val day = LocalDate(2026, 11, 2).toEpochDays() + week * 7
                done("bath", LocalDate.fromEpochDays(day.toInt()).toString() + "T10:00")
            }
        val earned =
            awards(Awards.household(listOf(task("bath")), StatsInput(weekly, emptyList()), LocalDate(2027, 2, 1), zone))
        assertEquals(LocalDate(2027, 1, 4), earned[Award.STREAK_10], "the 10th weekly completion on time")
    }

    @Test
    fun personalAwardsCountOnlyTheirOwner() {
        val completions =
            (1..7).map { day -> done("bath", "2026-11-0${day}T07:30", "anna") } +
                done("bath", "2026-11-10T09:00", "ben")
        val anna = awards(Awards.personal(UserId("anna"), StatsInput(completions, emptyList()), zone))
        assertEquals(LocalDate(2026, 11, 1), anna[Award.FIRST_COMPLETION])
        assertEquals(LocalDate(2026, 11, 7), anna[Award.SEVEN_DAYS])
        assertTrue(Award.EARLY_BIRD !in anna, "7 early completions, not 10")
        val ben = awards(Awards.personal(UserId("ben"), StatsInput(completions, emptyList()), zone))
        assertEquals(setOf(Award.FIRST_COMPLETION), ben.keys)
    }
}
