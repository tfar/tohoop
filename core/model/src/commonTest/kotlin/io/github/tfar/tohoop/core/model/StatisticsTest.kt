package io.github.tfar.tohoop.core.model

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.YearMonth
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toInstant
import kotlin.test.Test
import kotlin.test.assertEquals

class StatisticsTest {
    private val zone = TimeZone.of("Europe/Berlin")
    private val anna = UserId("anna")
    private val ben = UserId("ben")
    private val dishes = TaskId("dishes")
    private val trash = TaskId("trash")
    private var nextId = 0

    private fun done(
        task: TaskId,
        user: UserId,
        at: LocalDateTime,
    ) = Completion(CompletionId("c${++nextId}"), task, user, DeviceId("d"), at.toInstant(zone))

    // Wednesday, 2026-11-25.
    private val today = LocalDate(2026, 11, 25)

    @Test
    fun periodStarts() {
        assertEquals(LocalDate(2026, 11, 23), Statistics.periodStart(StatsPeriod.WEEK, today))
        assertEquals(LocalDate(2026, 11, 22), Statistics.periodStart(StatsPeriod.WEEK, today, DayOfWeek.SUNDAY))
        assertEquals(LocalDate(2026, 11, 1), Statistics.periodStart(StatsPeriod.MONTH, today))
        assertEquals(LocalDate(2026, 1, 1), Statistics.periodStart(StatsPeriod.YEAR, today))
        // A Monday starts its own week.
        assertEquals(LocalDate(2026, 11, 23), Statistics.periodStart(StatsPeriod.WEEK, LocalDate(2026, 11, 23)))
    }

    @Test
    fun countsOccurrencesAndGivesSharedCredit() {
        val input =
            StatsInput(
                listOf(
                    // Anna and Ben do the dishes together: one occurrence, credit for both.
                    done(dishes, anna, LocalDateTime(2026, 11, 24, 19, 0)),
                    done(dishes, ben, LocalDateTime(2026, 11, 24, 19, 10)),
                    done(trash, anna, LocalDateTime(2026, 11, 25, 8, 0)),
                    // Last week: outside the WEEK period.
                    done(trash, ben, LocalDateTime(2026, 11, 20, 8, 0)),
                ),
                emptyList(),
            )
        val week = Statistics.periodStart(StatsPeriod.WEEK, today)
        assertEquals(mapOf(anna to 2, ben to 1), Statistics.countByUser(input, week, zone))
        val byTask = Statistics.countByTask(input, week, zone)
        assertEquals(listOf(dishes to 1, trash to 1), byTask.map { it.taskId to it.count })
        assertEquals(setOf(anna, ben), byTask.first().users)
        assertEquals(today, byTask.last().lastDone)
        val month = Statistics.periodStart(StatsPeriod.MONTH, today)
        assertEquals(mapOf(anna to 2, ben to 2), Statistics.countByUser(input, month, zone))
    }

    @Test
    fun yearAddsFoldedMonthsAndWeekIgnoresThem() {
        val input =
            StatsInput(
                listOf(done(trash, anna, LocalDateTime(2026, 11, 25, 8, 0))),
                listOf(
                    FoldedCount(trash, anna, YearMonth(2026, 3), 4),
                    FoldedCount(dishes, ben, YearMonth(2026, 4), 2),
                    // Last year: outside YEAR.
                    FoldedCount(dishes, ben, YearMonth(2025, 12), 9),
                ),
            )
        val year = Statistics.periodStart(StatsPeriod.YEAR, today)
        assertEquals(mapOf(anna to 5, ben to 2), Statistics.countByUser(input, year, zone))
        assertEquals(
            listOf(trash to 5, dishes to 2),
            Statistics.countByTask(input, year, zone).map {
                it.taskId to
                    it.count
            },
        )
        val week = Statistics.periodStart(StatsPeriod.WEEK, today)
        assertEquals(mapOf(anna to 1), Statistics.countByUser(input, week, zone))
    }

    @Test
    fun countByListLeavesOutDeletedTasks() {
        val input =
            StatsInput(
                listOf(
                    done(dishes, anna, LocalDateTime(2026, 11, 24, 8, 0)),
                    done(trash, anna, LocalDateTime(2026, 11, 24, 9, 0)),
                    done(TaskId("gone"), anna, LocalDateTime(2026, 11, 24, 10, 0)),
                ),
                emptyList(),
            )
        val kitchen = ListId("kitchen")
        val created = today.atStartOfDayIn(zone)
        val tasks =
            listOf(dishes, trash).associateWith {
                Task(it, kitchen, it.value, "", null, "a", null, false, emptySet(), created)
            }
        assertEquals(mapOf(kitchen to 2), Statistics.countByList(input, LocalDate(2026, 11, 1), zone, tasks))
    }

    @Test
    fun heatMapHasThirteenFullWeeksAndNoFuture() {
        val input =
            StatsInput(
                listOf(
                    done(dishes, anna, LocalDateTime(2026, 11, 24, 8, 0)),
                    done(trash, anna, LocalDateTime(2026, 11, 24, 23, 30)),
                    // Before the first shown week.
                    done(trash, anna, LocalDateTime(2026, 8, 1, 8, 0)),
                ),
                emptyList(),
            )
        val days = Statistics.heatMap(input, today, zone)
        assertEquals(Statistics.HEAT_MAP_WEEKS * 7, days.size)
        assertEquals(LocalDate(2026, 8, 31), days.first().date)
        assertEquals(DayOfWeek.MONDAY, days.first().date.dayOfWeek)
        assertEquals(LocalDate(2026, 11, 29), days.last().date)
        assertEquals(2, days.single { it.date == LocalDate(2026, 11, 24) }.count)
        assertEquals(2, days.sumOf { it.count })
    }
}
