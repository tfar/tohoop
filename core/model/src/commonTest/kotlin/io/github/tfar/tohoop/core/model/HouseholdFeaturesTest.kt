package io.github.tfar.tohoop.core.model

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant

/** Pause, turns, grocery sections and reminders (ADR-0044, 0045, 0047, 0048). */
class HouseholdFeaturesTest {
    private val zone = TimeZone.UTC

    private fun at(text: String): Instant = LocalDateTime.parse(text).toInstant(zone)

    private fun chore(recurrence: Recurrence? = Recurrence.Floating(1)) =
        Task(
            id = TaskId("dishes"),
            listId = ListId("home"),
            title = "Dishes",
            notes = "",
            quantity = null,
            sortKey = "",
            recurrence = recurrence,
            done = false,
            tags = emptySet(),
            createdAt = at("2026-12-01T08:00"),
        )

    private fun done(
        at: String,
        user: String,
    ) = Completion(CompletionId("$at$user"), TaskId("dishes"), UserId(user), DeviceId("d"), at(at))

    @Test
    fun occurrencesInAPauseAreSkippedAndDueAfterIt() {
        val paused = chore().copy(pause = Pause(LocalDate(2026, 12, 2), LocalDate(2026, 12, 10)))
        val schedule =
            Scheduler.schedule(
                paused,
                listOf(done("2026-12-01T09:00", "anna")),
                at("2026-12-05T09:00"),
                zone,
            )
        assertEquals(at("2026-12-10T09:00"), schedule.due, "due on the day the pause ends")
        val history =
            TaskHistory.occurrences(
                paused,
                listOf(done("2026-12-01T09:00", "anna"), done("2026-12-10T08:00", "anna")),
                zone,
            )
        assertEquals(Streak(2, 2), TaskHistory.streak(history, zone), "the pause neither counts nor breaks")
    }

    @Test
    fun theTurnPassesAfterEachCompletionOrEachWeek() {
        val people = listOf(UserId("anna"), UserId("ben"), UserId("cleo"))
        val after = chore().copy(rotation = Rotation(people))
        assertEquals(UserId("anna"), Turns.of(after, emptyList(), at("2026-12-01T10:00"), zone))
        assertEquals(
            UserId("cleo"),
            Turns.of(after, listOf(done("2026-12-01T10:00", "ben")), at("2026-12-01T11:00"), zone),
        )
        assertEquals(
            UserId("anna"),
            Turns.of(after, listOf(done("2026-12-01T10:00", "cleo")), at("2026-12-01T11:00"), zone),
        )
        val weekly = chore().copy(rotation = Rotation(people, RotationMode.WEEKLY, LocalDate(2026, 11, 30)))
        assertEquals(UserId("anna"), Turns.of(weekly, emptyList(), at("2026-12-06T10:00"), zone))
        assertEquals(UserId("ben"), Turns.of(weekly, emptyList(), at("2026-12-07T10:00"), zone), "a new week")
        assertNull(Turns.of(chore(), emptyList(), at("2026-12-01T10:00"), zone))
    }

    @Test
    fun sectionsAreGuessedFromWordsAndCompounds() {
        assertEquals(GrocerySection.DAIRY, GrocerySections.guess("Hafermilch"))
        assertEquals(GrocerySection.DAIRY, GrocerySections.guess("2 l Milch"))
        assertEquals(GrocerySection.BAKERY, GrocerySections.guess("Vollkornbrot"))
        assertEquals(GrocerySection.PRODUCE, GrocerySections.guess("Bananas"))
        assertEquals(GrocerySection.DRINKS, GrocerySections.guess("Mineralwasser"))
        assertNull(GrocerySections.guess("Geschenk für Oma"))
    }

    @Test
    fun remindersFireOnTheDueDateOrOnce() {
        val tasks = mapOf(TaskId("dishes") to chore())
        val onDue =
            Reminders.alerts(
                mapOf(TaskId("dishes") to Reminder.OnDueDate(LocalTime(18, 0))),
                tasks,
                emptyList(),
                at("2026-12-01T09:00"),
                zone,
            )
        assertEquals(at("2026-12-01T18:00"), onDue.single().at, "never done: due on the creation day")
        val once =
            Reminders.alerts(
                mapOf(TaskId("dishes") to Reminder.Once(LocalDateTime(2026, 12, 24, 9, 30))),
                tasks,
                emptyList(),
                at("2026-12-01T09:00"),
                zone,
            )
        assertEquals(at("2026-12-24T09:30"), once.single().at)
        val doneOnce = mapOf(TaskId("dishes") to chore(recurrence = null).copy(done = true))
        assertEquals(
            emptyList(),
            Reminders.alerts(
                mapOf(TaskId("dishes") to Reminder.Once(LocalDateTime(2026, 12, 24, 9, 30))),
                doneOnce,
                emptyList(),
                at("2026-12-01T09:00"),
                zone,
            ),
        )
    }
}
