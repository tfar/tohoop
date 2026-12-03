package io.github.tfar.tohoop.core.data

import io.github.tfar.tohoop.core.model.DeviceId
import io.github.tfar.tohoop.core.model.ListKind
import io.github.tfar.tohoop.core.model.QuickAdd
import io.github.tfar.tohoop.core.model.QuickAddResult
import io.github.tfar.tohoop.core.model.Recurrence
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
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours

/** ADR-0030: quick add writes title, quantity, tags and repeat in one undoable change. */
class QuickAddCommandsTest {
    private val anna = UserId("anna")
    private var nextId = 0
    private val clock = FakeClock()

    private fun TestScope.setUp(): Pair<SyncCoordinator, RepositoryCommands> {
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
    fun knownTagsAreReusedAndNewOnesBecomeShops() =
        runTest {
            val (coordinator, commands) = setUp()
            val shop = commands.lists.create(ListDraft("Einkauf", kind = ListKind.SHOPPING))
            val rewe = commands.tags.create(TagDraft("Rewe", TagKind.SHOP))
            val items = listOf(QuickAdd.parse("2 l Milch #rewe #Aldi", quantities = true), QuickAddResult("Brot"))

            val ids = commands.quickAdd.add(shop, items)

            val view = coordinator.view.value
            val milk = view.tasks.getValue(ids[0])
            assertEquals("Milch", milk.title)
            assertEquals("2 l", milk.quantity)
            val aldi = view.tags.values.single { it.name == "Aldi" }
            assertEquals(TagKind.SHOP, aldi.kind)
            assertEquals(setOf(rewe, aldi.id), milk.tags)
            assertEquals(2, view.tags.size, "#rewe matched Rewe without case")
            assertTrue(milk.sortKey < view.tasks.getValue(ids[1]).sortKey, "items keep their order at the end")
        }

    @Test
    fun repeatAndExtraTagAndOneUndo() =
        runTest {
            val (coordinator, commands) = setUp()
            val home = commands.lists.create(ListDraft("Haushalt", kind = ListKind.HOUSEHOLD))
            val filter = commands.tags.create(TagDraft("Bad", TagKind.GENERAL))
            val id =
                commands.quickAdd
                    .add(
                        home,
                        listOf(QuickAdd.parse("Waschbecken #Putzen alle 3 Tage", quantities = false)),
                        filter,
                    ).single()

            val task =
                coordinator.view.value.tasks
                    .getValue(id)
            assertEquals(Recurrence.Floating(3), task.recurrence)
            assertEquals(null, task.quantity)
            val putzen =
                coordinator.view.value.tags.values
                    .single { it.name == "Putzen" }
            assertEquals(TagKind.GENERAL, putzen.kind, "a general tag outside shopping lists")
            assertEquals(setOf(filter, putzen.id), task.tags)

            assertTrue(coordinator.undo())
            assertEquals(null, coordinator.view.value.tasks[id], "one undo removes the item")
            assertTrue(
                coordinator.view.value.tags.values
                    .none { it.name == "Putzen" },
                "and its new tag",
            )
        }

    @Test
    fun widgetItemsAreOpenTopLevelItemsInOrder() =
        runTest {
            val (coordinator, commands) = setUp()
            val home = commands.lists.create(ListDraft("Haushalt", kind = ListKind.HOUSEHOLD))
            val (a, b, c) = commands.quickAdd.add(home, listOf("Fenster", "Bad", "Müll").map(::QuickAddResult))
            commands.taskTree.addSubTask(a, TaskDraft("Küche"))
            commands.tasks.setDone(b, true)
            commands.completions.setRecurrence(c, Recurrence.Floating(7))
            commands.completions.complete(c)
            val zone = TimeZone.UTC

            fun titles() = widgetItems(coordinator.view.value, home, clock.now, zone).map { it.title }

            assertEquals(listOf("Fenster"), titles(), "no sub-task, no done item, no repeating item before it is due")
            clock.now += 8.days
            assertEquals(listOf("Fenster", "Müll"), titles(), "the repeating item is due again")
        }

    @Test
    fun aShoppingItemWithoutTagsGoesToItsLastShop() =
        runTest {
            val (coordinator, commands) = setUp()
            val shop = commands.lists.create(ListDraft("Einkauf", kind = ListKind.SHOPPING))
            val milk = commands.quickAdd.add(shop, listOf(QuickAdd.parse("Milch #Rewe", quantities = true))).single()
            commands.tasks.setDone(milk, true)
            clock.now += 1.hours
            val again = commands.quickAdd.add(shop, listOf(QuickAdd.parse("2 l milch", quantities = true))).single()
            val view = coordinator.view.value
            assertEquals(view.tasks.getValue(milk).tags, view.tasks.getValue(again).tags, "the shop is remembered")
            val bread = commands.quickAdd.add(shop, listOf(QuickAdd.parse("Brot", quantities = true))).single()
            assertEquals(
                emptySet(),
                coordinator.view.value.tasks
                    .getValue(bread)
                    .tags,
                "nothing to remember",
            )
        }
}
