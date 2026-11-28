package io.github.tfar.tohoop.core.data

import io.github.tfar.tohoop.core.model.ColorToken
import io.github.tfar.tohoop.core.model.DeviceId
import io.github.tfar.tohoop.core.model.ListId
import io.github.tfar.tohoop.core.model.ListKind
import io.github.tfar.tohoop.core.model.Recurrence
import io.github.tfar.tohoop.core.model.SortMode
import io.github.tfar.tohoop.core.model.TagKind
import io.github.tfar.tohoop.core.model.UserId
import io.github.tfar.tohoop.core.sync.Compressor
import io.github.tfar.tohoop.core.sync.Replica
import io.github.tfar.tohoop.core.sync.SyncEngine
import io.github.tfar.tohoop.core.testing.FakeClock
import io.github.tfar.tohoop.core.testing.FakeRemoteStore
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class RepositoryCommandsTest {
    private val anna = UserId("anna")
    private var nextId = 0

    private fun TestScope.setUp(): Pair<SyncCoordinator, RepositoryCommands> {
        val clock = FakeClock()
        val coordinator =
            SyncCoordinator(
                Replica(DeviceId("dev-a"), anna, clock),
                SyncEngine(FakeRemoteStore.withRepository(), Compressor.None),
                StandardTestDispatcher(testScheduler),
                PowerState { false },
                clock,
            )
        return coordinator to RepositoryCommands(coordinator, { "id${++nextId}" }, anna)
    }

    @Test
    fun createListWithDefaults() =
        runTest {
            val (coordinator, commands) = setUp()
            val shopping = commands.lists.create(ListDraft(" Einkauf ", "🛒", ColorToken("teal"), ListKind.SHOPPING))
            val household = commands.lists.create(ListDraft("Haushalt", kind = ListKind.HOUSEHOLD))
            val lists = coordinator.view.value.lists
            val list = lists.getValue(shopping)
            assertEquals("Einkauf", list.name)
            assertEquals("🛒", list.emoji)
            assertEquals(SortMode.TAG, list.defaultSort) // shopping lists group by shop
            assertEquals(SortMode.MOST_OVERDUE, lists.getValue(household).defaultSort)
            assertTrue(list.sortKey < lists.getValue(household).sortKey, "new lists go last")
        }

    @Test
    fun moveRefusesCycles() =
        runTest {
            val (coordinator, commands) = setUp()
            val home = commands.lists.create(ListDraft("Home"))
            val kitchen = commands.lists.create(ListDraft("Kitchen"), parent = home)
            val sink = commands.lists.create(ListDraft("Sink"), parent = kitchen)
            assertEquals(MoveResult.WOULD_CREATE_CYCLE, commands.lists.move(home, sink))
            assertEquals(MoveResult.WOULD_CREATE_CYCLE, commands.lists.move(home, home))
            assertEquals(MoveResult.NOT_FOUND, commands.lists.move(home, ListId("missing")))
            assertEquals(MoveResult.MOVED, commands.lists.move(sink, null))
            assertNull(
                coordinator.view.value.lists
                    .getValue(sink)
                    .parentId,
            )
            assertEquals(
                home,
                coordinator.view.value.lists
                    .getValue(kitchen)
                    .parentId,
            )
        }

    @Test
    fun deleteRemovesSubtreeAndTasks() =
        runTest {
            val (coordinator, commands) = setUp()
            val home = commands.lists.create(ListDraft("Home"))
            val kitchen = commands.lists.create(ListDraft("Kitchen"), parent = home)
            val other = commands.lists.create(ListDraft("Other"))
            commands.tasks.create(kitchen, TaskDraft("Clean sink"))
            val kept = commands.tasks.create(other, TaskDraft("Keep me"))
            commands.lists.delete(home)
            val view = coordinator.view.value
            assertEquals(setOf(other), view.lists.keys)
            assertEquals(setOf(kept), view.tasks.keys)
        }

    @Test
    fun favoritesAreOnAndOffPerUser() =
        runTest {
            val (coordinator, commands) = setUp()
            val list = commands.lists.create(ListDraft("Groceries"))
            commands.lists.setFavorite(anna, list, true)
            assertEquals(setOf(list), coordinator.view.value.favorites[anna])
            commands.lists.setFavorite(anna, list, false)
            assertNull(coordinator.view.value.favorites[anna])
        }

    @Test
    fun tasksKeepOrderDoneStateAndTags() =
        runTest {
            val (coordinator, commands) = setUp()
            val list = commands.lists.create(ListDraft("Groceries", kind = ListKind.SHOPPING))
            val milk = commands.tasks.create(list, TaskDraft("Milk", quantity = " 2 l "))
            val bread = commands.tasks.create(list, TaskDraft("Bread"))
            val shop = commands.tags.create(TagDraft("Bakery", TagKind.SHOP))
            commands.tasks.setTagged(bread, shop, true)
            commands.tasks.setDone(milk, true)

            val tasks = coordinator.view.value.tasks
            assertTrue(tasks.getValue(milk).sortKey < tasks.getValue(bread).sortKey)
            assertEquals("2 l", tasks.getValue(milk).quantity)
            assertTrue(tasks.getValue(milk).done)
            assertEquals(setOf(shop), tasks.getValue(bread).tags)

            commands.tasks.deleteDone(setOf(list))
            assertEquals(setOf(bread), coordinator.view.value.tasks.keys)
            commands.tags.delete(shop)
            assertEquals(
                emptySet(),
                coordinator.view.value.tasks
                    .getValue(bread)
                    .tags,
            )
        }

    @Test
    fun completionsRecordWhoAndWhenAndCanBeRevoked() =
        runTest {
            val (coordinator, commands) = setUp()
            val list = commands.lists.create(ListDraft("Bath", kind = ListKind.HOUSEHOLD))
            val task = commands.tasks.create(list, TaskDraft("Clean sink"))
            commands.completions.setRecurrence(task, Recurrence.Floating(3))
            val at = Instant.parse("2026-11-27T18:00:00Z")
            val first = commands.completions.complete(task, at)
            commands.completions.complete(task)

            val view = coordinator.view.value
            assertEquals(Recurrence.Floating(3), view.tasks.getValue(task).recurrence)
            assertEquals(2, view.completions.size)
            assertEquals(anna, view.completions.first().userId)
            assertEquals(at, view.completions.first { it.id == first }.at)

            commands.completions.revoke(first)
            assertEquals(1, coordinator.view.value.completions.size)
            commands.completions.setRecurrence(task, null)
            assertNull(
                coordinator.view.value.tasks
                    .getValue(task)
                    .recurrence,
            )
        }
}
