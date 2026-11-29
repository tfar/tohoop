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

class UndoTest {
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
    fun undoReversesMyChangesNewestFirst() =
        runTest {
            val session = session()
            val list = session.commands.lists.create(ListDraft("Shop"))
            val milk = session.commands.tasks.create(list, TaskDraft("Milk"))
            session.commands.tasks.setDone(milk, true)
            assertEquals(
                UndoKind.DONE,
                session.coordinator.undoable.value
                    ?.kind,
            )

            assertTrue(session.coordinator.undo())
            assertFalse(
                session
                    .view()
                    .tasks
                    .getValue(milk)
                    .done,
            )
            assertTrue(session.coordinator.undo())
            assertNull(session.view().tasks[milk], "undo of a creation removes the task")
            assertTrue(session.coordinator.undo())
            assertNull(session.view().lists[list])
            assertFalse(session.coordinator.undo(), "nothing left")
            assertNull(session.coordinator.undoable.value)
        }

    @Test
    fun registrationOfThisDeviceCannotBeUndone() =
        runTest {
            val session = session()
            session.commands.members.register(
                session.account.userId,
                session.account.deviceId,
                Profile("Anna", "🌻"),
                "Android",
            )
            assertNull(session.coordinator.undoable.value, "undo must never remove the own registration")
        }

    @Test
    fun aDeleteWaitsAndUndoCancelsIt() =
        runTest {
            val session = session()
            val list = session.commands.lists.create(ListDraft("Shop"))
            val milk = session.commands.tasks.create(list, TaskDraft("Milk"))
            session.commands.tasks.delete(milk)
            assertNull(session.view().tasks[milk], "hidden at once")
            assertEquals(
                UndoKind.DELETE,
                session.coordinator.undoable.value
                    ?.kind,
            )
            assertTrue(session.coordinator.replicaDeletes().isEmpty(), "no delete written yet")

            session.coordinator.undo()
            assertEquals(
                "Milk",
                session
                    .view()
                    .tasks
                    .getValue(milk)
                    .title,
            )
            assertTrue(session.coordinator.replicaDeletes().isEmpty())
        }

    @Test
    fun aRepeatedDeleteOfTheSameTaskStaysUndoable() =
        runTest {
            val session = session()
            val list = session.commands.lists.create(ListDraft("Shop"))
            val milk = session.commands.tasks.create(list, TaskDraft("Milk"))
            session.commands.tasks.delete(milk)
            session.commands.tasks.delete(milk) // for example a swipe that reports twice
            assertTrue(session.coordinator.replicaDeletes().isEmpty(), "nothing final yet")
            session.coordinator.undo()
            assertEquals(
                "Milk",
                session
                    .view()
                    .tasks
                    .getValue(milk)
                    .title,
            )
        }

    @Test
    fun aDeleteIsWrittenWhenTheSnackbarClosesOrWithTheNextChange() =
        runTest {
            val session = session()
            val list = session.commands.lists.create(ListDraft("Shop"))
            val milk = session.commands.tasks.create(list, TaskDraft("Milk"))
            val eggs = session.commands.tasks.create(list, TaskDraft("Eggs"))
            session.commands.tasks.delete(milk)
            session.coordinator.commitPendingDeletes()
            assertEquals(1, session.coordinator.replicaDeletes().size)

            session.commands.tasks.delete(eggs)
            session.commands.lists.update(list, ListDraft("Groceries"))
            assertEquals(2, session.coordinator.replicaDeletes().size, "another change ends the undo time")
            session.coordinator.undo() // reverses the rename, not the final delete
            assertEquals(
                "Shop",
                session
                    .view()
                    .lists
                    .getValue(list)
                    .name,
            )
            assertNull(session.view().tasks[eggs])
        }

    @Test
    fun deletingAListHidesItsTasksAndSubLists() =
        runTest {
            val session = session()
            val home = session.commands.lists.create(ListDraft("Home"))
            val kitchen = session.commands.lists.create(ListDraft("Kitchen"), parent = home)
            session.commands.tasks.create(kitchen, TaskDraft("Sink"))
            session.commands.lists.delete(home)
            assertEquals(emptySet<ListId>(), session.view().lists.keys)
            assertTrue(session.view().tasks.isEmpty())
            session.coordinator.undo()
            assertEquals(setOf(home, kitchen), session.view().lists.keys)
        }

    private fun SessionState.Connected.view() = coordinator.view.value

    private fun SyncCoordinator.replicaDeletes(): List<Op> = pendingOps.filterIsInstance<Op.Delete>()
}
