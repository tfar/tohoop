package io.github.tfar.tohoop.core.data

import io.github.tfar.tohoop.core.model.Recurrence
import io.github.tfar.tohoop.core.testing.FakeClock
import io.github.tfar.tohoop.core.testing.FakeRemoteStore
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Shared folder facts (ADR-0034, issue #21). */
class FolderFactsTest {
    private val dispatcher = StandardTestDispatcher()
    private val clock = FakeClock()
    private var nextId = 0

    @Test
    fun factsCountListsTasksOpenDonePeopleAndDevices() =
        runTest(dispatcher) {
            val session = inMemorySession(FakeRemoteStore.withRepository(), clock, dispatcher, { "f${++nextId}" })
            val home = session.commands.lists.create(ListDraft("Home"))
            session.commands.lists.create(ListDraft("Bath"), parent = home)
            val tasks = session.commands.tasks
            tasks.create(home, TaskDraft("Milk"))
            tasks.setDone(tasks.create(home, TaskDraft("Bread")), true)
            val vacuum = tasks.create(home, TaskDraft("Vacuum"))
            session.commands.completions.setRecurrence(vacuum, Recurrence.Floating(7))
            session.commands.completions.complete(vacuum, clock.now())
            val view = session.coordinator.view.value

            val facts = folderFacts(view, clock.now(), TimeZone.UTC)

            // Open: only Milk; Vacuum is done today and repeats in a week. Done: Bread and one completion.
            assertEquals(FolderFacts(2, 3, 1, 2, view.users.size, view.devices.size), facts)
        }

    @Test
    fun serverFilesAreCountedAndSummedOverAllFolderLevels() =
        runTest {
            val remote =
                FakeRemoteStore().apply {
                    put("tohoop.json", ByteArray(10))
                    put("ops/dev-a/0000000001.jsonl.zst", ByteArray(200))
                    put("ops/dev-b/0000000001.jsonl.zst", ByteArray(300))
                    put("snapshots/s1.json.zst", ByteArray(1000))
                }
            assertEquals(FolderFileStats(files = 4, bytes = 1510), RemoteFolderFiles(remote).stats())
        }

    @Test
    fun anUnreachableServerGivesUnknownNumbers() =
        runTest {
            val remote =
                FakeRemoteStore.withRepository().apply {
                    unavailable += "ops"
                    put("ops/dev-a/1.zst", ByteArray(1))
                }
            assertNull(RemoteFolderFiles(remote).stats())
        }
}
