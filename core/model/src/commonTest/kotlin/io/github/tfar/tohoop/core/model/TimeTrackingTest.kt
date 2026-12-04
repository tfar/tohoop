package io.github.tfar.tohoop.core.model

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/** High scores, the "behind" rule, periods and time awards (ADR-0053). */
class TimeTrackingTest {
    private val zone = TimeZone.UTC
    private val anna = UserId("anna")
    private val ben = UserId("ben")
    private val list = ListId("home")

    // Thursday, 2026-12-03.
    private val now = Instant.parse("2026-12-03T18:00:00Z")

    private fun entry(
        user: UserId,
        start: String,
        minutes: Int,
    ): TimeEntry {
        val from = Instant.parse(start)
        return TimeEntry("$user-$start", user, from, from + minutes.minutes)
    }

    private fun task(vararg entries: TimeEntry) =
        Task(
            id = TaskId("t${entries.size}"),
            listId = list,
            title = "Clean",
            notes = "",
            quantity = null,
            sortKey = "",
            recurrence = null,
            done = false,
            tags = emptySet(),
            createdAt = Instant.parse("2026-11-01T00:00:00Z"),
            timeLog = entries.toList(),
        )

    @Test
    fun periodsStartOnMondayTheFirstAndTheQuarter() {
        val day = LocalDate(2026, 12, 3)
        assertEquals(LocalDate(2026, 11, 30), TimePeriods.start(TimePeriod.WEEK, day))
        assertEquals(LocalDate(2026, 12, 1), TimePeriods.start(TimePeriod.MONTH, day))
        assertEquals(LocalDate(2026, 10, 1), TimePeriods.start(TimePeriod.QUARTER, day))
        assertEquals(LocalDate(2027, 1, 1), TimePeriods.end(TimePeriod.QUARTER, LocalDate(2026, 10, 1)))
    }

    @Test
    fun highscoresCountOnlyTheTimeInsideThePeriod() {
        // Ben's stretch starts on Sunday night and runs one hour into Monday.
        val tasks =
            listOf(
                task(entry(anna, "2026-12-01T10:00:00Z", 90)),
                task(entry(ben, "2026-11-29T23:00:00Z", 120), entry(ben, "2026-12-02T10:00:00Z", 30)),
            )
        val week = TimeTracking.highscores(tasks, TimePeriod.WEEK, now, zone)
        assertEquals(listOf(anna to 90.minutes, ben to 90.minutes), week)
        val day = TimeTracking.highscores(tasks, TimePeriod.DAY, now, zone)
        assertTrue(day.isEmpty())
    }

    @Test
    fun someoneBelowSeventyPercentOfAnEvenShareIsBehind() {
        val tasks = listOf(task(entry(anna, "2026-12-01T10:00:00Z", 120), entry(ben, "2026-12-02T10:00:00Z", 60)))
        // Even share: 180 / 2 = 90 min; 70 % is 63 min.
        assertTrue(TimeTracking.behind(tasks, ben, now, zone))
        assertFalse(TimeTracking.behind(tasks, anna, now, zone))
        val alone = listOf(task(entry(anna, "2026-12-01T10:00:00Z", 120)))
        assertFalse(TimeTracking.behind(alone, anna, now, zone), "one person is never behind")
        assertTrue(TimeTracking.behind(alone, ben, now, zone), "no time at all is behind")
    }

    @Test
    fun timeAwardsCountHoursAndTheTopOfAFinishedWeek() {
        val tasks =
            listOf(
                task(
                    entry(anna, "2026-11-23T10:00:00Z", 600),
                    entry(ben, "2026-11-24T10:00:00Z", 60),
                ),
            )
        val input = StatsInput(emptyList(), emptyList())
        val mine =
            Awards
                .personal(
                    anna,
                    input,
                    zone,
                    tasks,
                    LocalDate(2026, 12, 3),
                    compareTime = true,
                ).map { it.award }
        assertTrue(Award.FIRST_TIMED in mine)
        assertTrue(Award.OWN_HOURS_10 in mine)
        assertTrue(Award.TOP_WEEK in mine)
        val off =
            Awards
                .personal(
                    anna,
                    input,
                    zone,
                    tasks,
                    LocalDate(2026, 12, 3),
                    compareTime = false,
                ).map { it.award }
        assertFalse(Award.TOP_WEEK in off, "no ranking award without Compare time")
        val household = Awards.household(tasks, input, LocalDate(2026, 12, 3), zone).map { it.award }
        assertTrue(Award.HOURS_10 in household)
        assertFalse(Award.HOURS_50 in household)
    }

    @Test
    fun shoppingItemsAreNotTimed() {
        val lists =
            mapOf(
                list to TaskList(list, "Home", null, null, null, "a", SortMode.MANUAL, false, ListKind.HOUSEHOLD),
                ListId("shop") to
                    TaskList(ListId("shop"), "Shop", null, null, null, "b", SortMode.MANUAL, false, ListKind.SHOPPING),
            )
        assertTrue(TimeTracking.canTime(task(), lists))
        assertFalse(TimeTracking.canTime(task().copy(listId = ListId("shop")), lists))
    }
}
