package io.github.tfar.tohoop.core.data

import io.github.tfar.tohoop.core.model.Postponement
import io.github.tfar.tohoop.core.model.QuickAdd
import io.github.tfar.tohoop.core.model.Recurrence
import io.github.tfar.tohoop.core.testing.FakeClock
import io.github.tfar.tohoop.core.testing.FakeRemoteStore
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Skip and postpone are task fields and can be undone (ADR-0040). */
class PostponeTest {
    private val clock = FakeClock()
    private var nextId = 0

    private fun TestScope.session() =
        inMemorySession(
            FakeRemoteStore.withRepository(),
            clock,
            StandardTestDispatcher(testScheduler),
            { "id${++nextId}" },
        )

    @Test
    fun skipAndPostponeAreStoredPerOccurrenceAndUndoClearsThem() =
        runTest {
            val session = session()
            val list = session.commands.lists.create(ListDraft("Home"))
            val bath = session.commands.tasks.create(list, TaskDraft("Bath"))
            session.commands.completions.setRecurrence(bath, Recurrence.Floating(7))
            val first = LocalDate(2026, 11, 30)
            val second = LocalDate(2026, 12, 7)

            session.commands.completions.postpone(bath, first, Postponement.Skip)
            assertEquals(
                UndoKind.SKIP,
                session.coordinator.undoable.value
                    ?.kind,
            )
            session.commands.completions.postpone(bath, second, Postponement.To(LocalDate(2026, 12, 9)))
            assertEquals(
                UndoKind.POSTPONE,
                session.coordinator.undoable.value
                    ?.kind,
            )
            assertEquals(
                mapOf(first to Postponement.Skip, second to Postponement.To(LocalDate(2026, 12, 9))),
                session
                    .view()
                    .tasks
                    .getValue(bath)
                    .postponed,
            )

            assertTrue(session.coordinator.undo())
            assertEquals(
                mapOf(first to Postponement.Skip),
                session
                    .view()
                    .tasks
                    .getValue(bath)
                    .postponed,
            )
            assertEquals(0, session.view().completions.size, "a skip is no completion")
        }

    @Test
    fun skipNamesTheOpenOccurrence() =
        runTest {
            val session = session()
            val list = session.commands.lists.create(ListDraft("Home"))
            val bath = session.commands.tasks.create(list, TaskDraft("Bath"))
            session.commands.completions.setRecurrence(bath, Recurrence.Floating(7))
            val zone = TimeZone.UTC
            val created =
                session
                    .view()
                    .tasks
                    .getValue(bath)
                    .createdAt
                    .toLocalDateTime(zone)
                    .date
            session.commands.completions.skip(bath, clock.now(), zone)
            assertEquals(
                mapOf(created to Postponement.Skip),
                session
                    .view()
                    .tasks
                    .getValue(bath)
                    .postponed,
            )
            session.commands.completions.postponeTo(bath, LocalDate(2030, 1, 1), clock.now(), zone)
            assertEquals(
                Postponement.To(LocalDate(2030, 1, 1)),
                session
                    .view()
                    .tasks
                    .getValue(bath)
                    .postponed[created.plus(DatePeriod(days = 7))],
                "after the skip, the next occurrence is postponed",
            )
        }

    @Test
    fun aOneTimeTaskKeepsItsDueDateAndQuickAddSetsIt() =
        runTest {
            val session = session()
            val list = session.commands.lists.create(ListDraft("Home"))
            val today = LocalDate(2026, 12, 3)
            val items = listOf(QuickAdd.parse("Insurance by Friday", quantities = false, today = today))
            val insurance =
                session.commands.quickAdd
                    .add(list, items)
                    .single()
            assertEquals(
                LocalDate(2026, 12, 4),
                session
                    .view()
                    .tasks
                    .getValue(insurance)
                    .due,
            )
            session.commands.tasks.setDue(insurance, LocalDate(2026, 12, 11), postponed = true)
            assertEquals(
                UndoKind.POSTPONE,
                session.coordinator.undoable.value
                    ?.kind,
            )
            session.commands.tasks.setDue(insurance, null)
            assertEquals(
                null,
                session
                    .view()
                    .tasks
                    .getValue(insurance)
                    .due,
            )
            assertTrue(session.coordinator.undo())
            assertEquals(
                LocalDate(2026, 12, 11),
                session
                    .view()
                    .tasks
                    .getValue(insurance)
                    .due,
            )
        }

    private fun SessionState.Connected.view() = coordinator.view.value
}
