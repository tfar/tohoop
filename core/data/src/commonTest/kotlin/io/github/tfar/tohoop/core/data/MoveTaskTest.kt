package io.github.tfar.tohoop.core.data

import io.github.tfar.tohoop.core.model.ListId
import io.github.tfar.tohoop.core.sync.EntityRef
import io.github.tfar.tohoop.core.sync.EntityType
import io.github.tfar.tohoop.core.sync.FieldValues
import io.github.tfar.tohoop.core.sync.Fields
import io.github.tfar.tohoop.core.testing.FakeClock
import io.github.tfar.tohoop.core.testing.FakeRemoteStore
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class MoveTaskTest {
    private val clock = FakeClock()
    private var nextId = 0

    private fun SessionState.Connected.order(list: ListId): List<String> =
        coordinator.view.value.tasks.values
            .filter { it.listId == list }
            .sortedWith(compareBy({ it.sortKey }, { it.id.value }))
            .map { it.title }

    @Test
    fun movesBetweenToTheStartAndToTheEnd() =
        runTest {
            val session =
                inMemorySession(
                    FakeRemoteStore.withRepository(),
                    clock,
                    StandardTestDispatcher(testScheduler),
                    { "id${++nextId}" },
                )
            val c = session.commands
            val list = c.lists.create(ListDraft("Shop"))
            val (a, b, d) = listOf("A", "B", "D").map { c.tasks.create(list, TaskDraft(it)) }
            c.tasks.move(d, previous = a, next = b)
            assertEquals(listOf("A", "D", "B"), session.order(list))
            c.tasks.move(b, previous = null, next = a)
            assertEquals(listOf("B", "A", "D"), session.order(list))
            c.tasks.move(b, previous = d, next = null)
            assertEquals(listOf("A", "D", "B"), session.order(list))
            session.coordinator.undo()
            assertEquals(listOf("B", "A", "D"), session.order(list), "a move can be undone")
        }

    @Test
    fun equalKeysGetNewKeysInTheNewOrder() =
        runTest {
            val session =
                inMemorySession(
                    FakeRemoteStore.withRepository(),
                    clock,
                    StandardTestDispatcher(testScheduler),
                    { "id${++nextId}" },
                )
            val c = session.commands
            val list = c.lists.create(ListDraft("Shop"))
            val tasks = listOf("A", "B", "C").map { c.tasks.create(list, TaskDraft(it)) }
            // Two devices appended at the same time: same key, so no key fits between them.
            session.coordinator.change {
                tasks.forEach {
                    setFields(
                        EntityRef(EntityType.TASK, it.value),
                        mapOf(
                            Fields.SORT_KEY to FieldValues.string("n"),
                        ),
                    )
                }
            }
            c.tasks.move(tasks[2], previous = tasks[0], next = tasks[1])
            assertEquals(listOf("A", "C", "B"), session.order(list))
            assertEquals(
                3,
                session.coordinator.view.value.tasks.values
                    .map { it.sortKey }
                    .toSet()
                    .size,
            )
        }
}
