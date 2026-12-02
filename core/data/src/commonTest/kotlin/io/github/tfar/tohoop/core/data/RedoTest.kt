package io.github.tfar.tohoop.core.data

import io.github.tfar.tohoop.core.model.ListId
import io.github.tfar.tohoop.core.sync.Op
import io.github.tfar.tohoop.core.testing.FakeClock
import io.github.tfar.tohoop.core.testing.FakeRemoteStore
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Redo applies an undone change again (ADR-0036). */
class RedoTest {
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
    fun redoAppliesAnUndoneChangeAgainAndIsUndoableItself() =
        runTest {
            val session = session()
            val list = session.commands.lists.create(ListDraft("Shop"))
            session.commands.lists.update(list, ListDraft("Groceries"))
            assertFalse(session.coordinator.redoable.value, "nothing undone yet")

            session.coordinator.undo()
            assertEquals("Shop", session.listName(list))
            assertTrue(session.coordinator.redoable.value)

            assertTrue(session.coordinator.redo())
            assertEquals("Groceries", session.listName(list))
            assertFalse(session.coordinator.redoable.value)

            session.coordinator.undo()
            assertEquals("Shop", session.listName(list), "a redo is undoable")
        }

    @Test
    fun undoAndRedoWalkTheHistoryStepByStep() =
        runTest {
            val session = session()
            val list = session.commands.lists.create(ListDraft("A"))
            session.commands.lists.update(list, ListDraft("B"))
            session.commands.lists.update(list, ListDraft("C"))

            session.coordinator.undo()
            session.coordinator.undo()
            assertEquals("A", session.listName(list))
            session.coordinator.redo()
            assertEquals("B", session.listName(list))
            session.coordinator.redo()
            assertEquals("C", session.listName(list))
            assertFalse(session.coordinator.redo(), "nothing left to redo")
        }

    @Test
    fun redoOfDoneMarksTheTaskDoneAgain() =
        runTest {
            val session = session()
            val list = session.commands.lists.create(ListDraft("Shop"))
            val milk = session.commands.tasks.create(list, TaskDraft("Milk"))
            session.commands.tasks.setDone(milk, true)
            session.coordinator.undo()
            assertFalse(
                session.coordinator.view.value.tasks
                    .getValue(milk)
                    .done,
            )

            session.coordinator.redo()
            assertTrue(
                session.coordinator.view.value.tasks
                    .getValue(milk)
                    .done,
            )
            assertEquals(
                UndoKind.DONE,
                session.coordinator.undoable.value
                    ?.kind,
                "the snackbar shows again",
            )
        }

    @Test
    fun aNewChangeClearsTheRedoHistory() =
        runTest {
            val session = session()
            val list = session.commands.lists.create(ListDraft("Shop"))
            session.commands.lists.update(list, ListDraft("Groceries"))
            session.coordinator.undo()
            assertTrue(session.coordinator.redoable.value)

            session.commands.tasks.create(list, TaskDraft("Milk"))
            assertFalse(session.coordinator.redoable.value)
            assertFalse(session.coordinator.redo())
            assertEquals("Shop", session.listName(list))
        }

    @Test
    fun undoOfACreationEndsRedo() =
        runTest {
            val session = session()
            val list = session.commands.lists.create(ListDraft("Shop"))
            session.commands.lists.update(list, ListDraft("Groceries"))
            session.coordinator.undo()
            assertTrue(session.coordinator.redoable.value)

            session.coordinator.undo()
            assertNull(session.coordinator.view.value.lists[list])
            assertFalse(session.coordinator.redoable.value, "the format cannot restore a deleted list")
        }

    @Test
    fun redoHidesAnUndoneDeleteAgainWithoutWritingIt() =
        runTest {
            val session = session()
            val list = session.commands.lists.create(ListDraft("Shop"))
            val milk = session.commands.tasks.create(list, TaskDraft("Milk"))
            session.commands.tasks.delete(milk)
            session.coordinator.undo()
            assertEquals(
                "Milk",
                session.coordinator.view.value.tasks
                    .getValue(milk)
                    .title,
            )

            session.coordinator.redo()
            assertNull(session.coordinator.view.value.tasks[milk], "hidden again")
            assertEquals(
                UndoKind.DELETE,
                session.coordinator.undoable.value
                    ?.kind,
            )
            assertTrue(session.coordinator.deletes().isEmpty(), "the delete still waits")

            session.coordinator.undo()
            assertEquals(
                "Milk",
                session.coordinator.view.value.tasks
                    .getValue(milk)
                    .title,
            )
        }

    private fun SessionState.Connected.listName(id: ListId) =
        coordinator.view.value.lists
            .getValue(id)
            .name

    private fun SyncCoordinator.deletes(): List<Op> = pendingOps.filterIsInstance<Op.Delete>()
}
