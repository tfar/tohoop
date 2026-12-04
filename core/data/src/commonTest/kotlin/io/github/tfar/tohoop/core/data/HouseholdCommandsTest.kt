package io.github.tfar.tohoop.core.data

import io.github.tfar.tohoop.core.model.GrocerySection
import io.github.tfar.tohoop.core.model.ListKind
import io.github.tfar.tohoop.core.model.Pause
import io.github.tfar.tohoop.core.model.QuickAdd
import io.github.tfar.tohoop.core.model.Recurrence
import io.github.tfar.tohoop.core.model.Reminder
import io.github.tfar.tohoop.core.testing.FakeClock
import io.github.tfar.tohoop.core.testing.FakeRemoteStore
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/** Pause, sections, prices and reminders (ADR-0044, 0045, 0047, 0052). */
class HouseholdCommandsTest {
    private val clock = FakeClock()
    private var nextId = 0

    private fun TestScope.session() =
        inMemorySession(
            FakeRemoteStore.withRepository(),
            clock,
            StandardTestDispatcher(testScheduler),
            { "id${++nextId}" },
        )

    private fun SessionState.Connected.view() = coordinator.view.value

    @Test
    fun aPauseGoesOnEveryListAndNewListsTakeItOver() =
        runTest {
            val session = session()
            val home = session.commands.lists.create(ListDraft("Home"))
            val shop = session.commands.lists.create(ListDraft("Shop"))
            val pause = Pause(LocalDate(2026, 12, 20), LocalDate(2027, 1, 6))
            session.commands.household.setPause(pause)
            assertEquals(
                listOf(pause, pause),
                listOf(home, shop).map {
                    session
                        .view()
                        .lists
                        .getValue(it)
                        .pause
                },
            )
            val garden = session.commands.lists.create(ListDraft("Garden"))
            assertEquals(
                pause,
                session
                    .view()
                    .lists
                    .getValue(garden)
                    .pause,
            )
            val chore = session.commands.tasks.create(home, TaskDraft("Dishes"))
            assertEquals(
                pause,
                session
                    .view()
                    .tasks
                    .getValue(chore)
                    .pause,
                "tasks see their list's pause",
            )
            assertTrue(session.coordinator.undo(), "one undo")
            session.commands.household.setPause(null)
            assertEquals(
                null,
                session
                    .view()
                    .lists
                    .getValue(home)
                    .pause,
            )
        }

    @Test
    fun quickAddFindsPricesAndLearnsSections() =
        runTest {
            val session = session()
            val shop = session.commands.lists.create(ListDraft("Shop", kind = ListKind.SHOPPING))

            fun add(text: String) = QuickAdd.parse(text, quantities = true)
            val milk =
                session.commands.quickAdd
                    .add(shop, listOf(add("Hafermilch 1,29 €")))
                    .single()
            val task = session.view().tasks.getValue(milk)
            assertEquals("Hafermilch" to 129L, task.title to task.price)
            assertEquals(GrocerySection.DAIRY, task.section, "guessed")
            session.commands.household.setSection(milk, GrocerySection.DRINKS)
            clock.now += 1.hours
            val again =
                session.commands.quickAdd
                    .add(shop, listOf(add("Hafermilch")))
                    .single()
            assertEquals(
                GrocerySection.DRINKS,
                session
                    .view()
                    .tasks
                    .getValue(again)
                    .section,
                "the correction is learned",
            )
        }

    @Test
    fun aReminderShowsOnceAndAgainAfterSnooze() =
        runTest {
            val session = session()
            val home = session.commands.lists.create(ListDraft("Home"))
            val dishes = session.commands.tasks.create(home, TaskDraft("Dishes"))
            session.commands.completions.setRecurrence(dishes, Recurrence.Floating(1))
            val shown = mutableListOf<DueReminder>()
            var planned: Instant? = null
            val controller =
                ReminderController(
                    { listOf(session) },
                    object : ReminderNotifier {
                        override suspend fun show(reminder: DueReminder): Boolean {
                            shown += reminder
                            return true
                        }
                    },
                    ReminderLog.InMemory(),
                    { planned = it },
                    clock,
                    { TimeZone.UTC },
                )
            // The fake clock starts at 10:00 UTC; remind at 18:00 on the due day.
            session.commands.household.setReminder(dishes, Reminder.OnDueDate(LocalTime(18, 0)))
            controller.refresh()
            assertEquals(emptyList(), shown)
            assertEquals(clock.now() + 8.hours, planned)
            clock.now += 8.hours
            controller.refresh()
            controller.refresh()
            assertEquals(listOf("Dishes"), shown.map { it.title }, "once per occurrence")
            controller.snooze(shown.single().key)
            clock.now += 61.minutes
            controller.refresh()
            assertEquals(2, shown.size, "again after the snooze")
            controller.done(session.account.localId, dishes)
            assertEquals(1, session.view().completions.size)
        }
}
