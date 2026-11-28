package io.github.tfar.tohoop.core.sync

import io.github.tfar.tohoop.core.model.Statistics
import io.github.tfar.tohoop.core.model.StatsInput
import io.github.tfar.tohoop.core.model.TaskId
import io.github.tfar.tohoop.core.testing.FakeClock
import io.github.tfar.tohoop.core.testing.FakeRemoteStore
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours

class CompactionTest {
    private val clock = FakeClock()
    private val remote = FakeRemoteStore.withRepository()

    private fun replica(name: String) = Replica(device("dev_$name"), user(name), clock)

    private suspend fun Replica.syncNow(): SyncReport =
        assertIs<SyncResult.Success>(SyncEngine(remote, Compressor.None).sync(this)).report

    private suspend fun Replica.compact(cleanup: Boolean = false) =
        Compactor(remote, Compressor.None, clock).compact(this, cleanup)

    private fun Replica.view() = state.materialize()

    private fun Replica.addList(
        id: String,
        name: String,
    ) = setFields(listRef(id), mapOf(Fields.NAME to JsonPrimitive(name)))

    private fun Replica.addTask(id: String) =
        setFields(taskRef(id), mapOf(Fields.LIST_ID to JsonPrimitive("home"), Fields.TITLE to JsonPrimitive(id)))

    private fun advance(by: Duration) = clock.advance(by)

    private fun allTimeTotal(view: RepositoryView): Int =
        Statistics
            .countByUser(
                StatsInput(view.completions, view.folded),
                LocalDate(2000, 1, 1),
                TimeZone.UTC,
            ).values
            .sum()

    @Test
    fun aNewDeviceReadsTheSnapshotInsteadOfOldSegments() =
        runTest {
            val anna = replica("anna")
            anna.addList("home", "Home")
            anna.syncNow()
            anna.addList("work", "Work")
            anna.syncNow()
            assertIs<CompactionResult.Compacted>(anna.compact())
            assertNotNull(remote.content(RepositoryLayout.HEAD))

            val ben = replica("ben")
            val report = ben.syncNow()
            assertEquals(0, report.appliedOps, "both segments are inside the snapshot")
            assertEquals(2L, ben.cursor(device("dev_anna")))
            assertEquals(anna.view(), ben.view())

            // Later segments still arrive normally.
            anna.addList("garden", "Garden")
            anna.syncNow()
            assertEquals(1, ben.syncNow().appliedOps)
            assertEquals(anna.view(), ben.view())
        }

    @Test
    fun mergingASnapshotIntoAReplicaWithTheSameOpsChangesNothing() =
        runTest {
            val anna = replica("anna")
            val ben = replica("ben")
            anna.addList("home", "Home")
            anna.syncNow()
            ben.syncNow()
            ben.setFields(listRef("home"), mapOf(Fields.NAME to JsonPrimitive("Zuhause")))
            ben.syncNow()
            anna.syncNow()
            val before = ben.state.canonicalDump()
            assertIs<CompactionResult.Compacted>(anna.compact())
            ben.syncNow()
            assertEquals(before, ben.state.canonicalDump())
            assertEquals(anna.view(), ben.view())
        }

    @Test
    fun oldCompletionsFoldButTotalsAndLastDoneStay() =
        runTest {
            val anna = replica("anna")
            anna.addList("home", "Home")
            anna.addTask("sink")
            anna.addTask("floor")
            val start = clock.now
            repeat(5) { anna.complete(TaskId("sink"), start - (100 + it * 10).days) }
            anna.complete(TaskId("floor"), start - 120.days)
            anna.complete(TaskId("floor"), start - 200.days)
            anna.complete(TaskId("sink"), start - 3.days)
            anna.syncNow()
            val totalBefore = allTimeTotal(anna.view())

            assertIs<CompactionResult.Compacted>(anna.compact())
            val view = anna.view()
            assertEquals(totalBefore, allTimeTotal(view))
            // sink has a recent fact, so its old ones fold. floor keeps its last one as a fact.
            assertEquals(
                listOf(start - 120.days to "floor", start - 3.days to "sink"),
                view.completions.map { it.at to it.taskId.value },
            )
            assertEquals(6, view.folded.sumOf { it.count })

            val ben = replica("ben")
            ben.syncNow()
            assertEquals(view.completions, ben.view().completions)
            assertEquals(view.folded, ben.view().folded)
        }

    @Test
    fun aRevocationBeyondTheReadersCursorReachesItThroughTheSnapshot() =
        runTest {
            val anna = replica("anna")
            val ben = replica("ben")
            anna.addList("home", "Home")
            anna.addTask("sink")
            val done = anna.complete(TaskId("sink"))
            anna.syncNow()
            ben.syncNow()
            assertEquals(1, ben.view().completions.size)
            anna.revoke(done.completionId)
            anna.syncNow()
            assertIs<CompactionResult.Compacted>(anna.compact())
            // Ben merges the snapshot first and then skips the segment with the revocation.
            ben.syncNow()
            assertEquals(emptyList(), ben.view().completions)
        }

    @Test
    fun compactsAtMostOncePerDayAndNeedsTheCurrentSnapshot() =
        runTest {
            val anna = replica("anna")
            val ben = replica("ben")
            anna.addList("home", "Home")
            anna.syncNow()
            assertIs<CompactionResult.Compacted>(anna.compact())
            advance(23.hours)
            assertIs<CompactionResult.Skipped>(anna.compact())
            advance(2.hours)
            // Ben has not merged the current snapshot yet, so he must not replace it.
            assertIs<CompactionResult.Skipped>(ben.compact())
            ben.syncNow()
            assertIs<CompactionResult.Compacted>(ben.compact())
            val head = assertNotNull(SnapshotCodec.decodeHead(assertNotNull(remote.content(RepositoryLayout.HEAD))))
            assertEquals(1, head.history.size)
        }

    @Test
    fun theSecondOfTwoCompactingDevicesLosesAndRemovesItsFile() =
        runTest {
            val anna = replica("anna")
            val ben = replica("ben")
            anna.addList("home", "Home")
            anna.syncNow()
            ben.syncNow()
            // Both read the same (missing) HEAD. Simulate the race with a head written in between.
            val fake =
                object : RemoteStore by remote {
                    override suspend fun replace(
                        path: String,
                        content: ByteArray,
                        ifMatch: String?,
                    ): RemoteResult<Unit> {
                        assertIs<CompactionResult.Compacted>(anna.compact())
                        return remote.replace(path, content, ifMatch)
                    }
                }
            advance(1.hours)
            val result = Compactor(fake, Compressor.None, clock).compact(ben, cleanup = false)
            assertEquals(CompactionResult.LostRace, result)
            val snapshots = remote.paths().filter { it.startsWith(RepositoryLayout.SNAPSHOTS) }
            assertEquals(1, snapshots.size)
            assertTrue(snapshots.single().endsWith("-dev_anna.json.zst"))
        }

    @Test
    fun aWriteThatPassedAStaleTagIsDetectedByReadingHeadBack() =
        runTest {
            val ben = replica("ben")
            ben.addList("home", "Home")
            ben.syncNow()
            // A server that accepts the write, then another device's head lands in the same second.
            val other =
                HeadDto(
                    1,
                    "0000000000000002-0000-dev_anna-dev_anna.json.zst",
                    "0000000000000002-0000-dev_anna",
                    emptyMap(),
                )
            val sloppy =
                object : RemoteStore by remote {
                    override suspend fun replace(
                        path: String,
                        content: ByteArray,
                        ifMatch: String?,
                    ): RemoteResult<Unit> {
                        remote.put(path, content)
                        remote.put(path, SnapshotCodec.encodeHead(other))
                        return RemoteResult.Ok(Unit)
                    }
                }
            assertEquals(
                CompactionResult.LostRace,
                Compactor(sloppy, Compressor.None, clock).compact(ben, cleanup = false),
            )
            assertTrue(remote.paths().none { it.endsWith("-dev_ben.json.zst") }, "the losing snapshot file is removed")
            assertNull(ben.state.snapshotId)
        }

    @Test
    fun oldTombstonesLeaveTheSnapshotAndOldOperationsAreIgnored() =
        runTest {
            val anna = replica("anna")
            anna.addList("old", "Old")
            anna.delete(listRef("old"))
            anna.addList("kept", "Kept")
            anna.syncNow()
            advance(401.days)
            anna.addList("new", "New")
            anna.syncNow()
            assertIs<CompactionResult.Compacted>(anna.compact())

            val ben = replica("ben")
            ben.syncNow()
            assertNull(ben.state.entity(listRef("old")))
            assertEquals(
                setOf("kept", "new"),
                ben
                    .view()
                    .lists.keys
                    .map { it.value }
                    .toSet(),
            )
            // A late operation from before the horizon cannot bring the list back.
            ben.state.apply(
                Op.SetFields(
                    hlc(1, 0, "dev_late"),
                    user("late"),
                    listRef("old"),
                    mapOf(
                        Fields.NAME to JsonPrimitive("Back"),
                    ),
                ),
            )
            assertNull(ben.state.entity(listRef("old")))
        }

    @Test
    fun cleanupIsOffByDefaultAndKeepsThirtyDaysOfGrace() =
        runTest {
            val anna = replica("anna")
            anna.addList("home", "Home")
            anna.syncNow()
            repeat(40) {
                anna.addList("l$it", "List $it")
                anna.syncNow()
                anna.compact()
                advance(1.days)
            }
            val segments = { remote.paths().count { it.startsWith(RepositoryLayout.deviceFolder(device("dev_anna"))) } }
            val snapshots = { remote.paths().count { it.startsWith(RepositoryLayout.SNAPSHOTS) } }
            assertEquals(41, segments())
            assertEquals(40, snapshots())

            anna.compact(cleanup = true)
            // The previous and the current snapshot of the head read before the run stay, and so
            // does the snapshot this run wrote. The next run trims to two.
            assertEquals(3, snapshots())
            // At day 40 the snapshot of day 10 is the newest one that is 30 days old. It includes
            // segments 1 and 2 (day 0) and one segment per day up to day 9: 12 segments.
            assertEquals(41 - 12, segments())

            // A new device still gets everything.
            val ben = replica("ben")
            ben.syncNow()
            assertEquals(anna.view(), ben.view())
        }

    @Test
    fun aDamagedHeadOrSnapshotIsIgnored() =
        runTest {
            val anna = replica("anna")
            anna.addList("home", "Home")
            anna.syncNow()
            remote.put(RepositoryLayout.HEAD, "{not json".encodeToByteArray())
            val ben = replica("ben")
            assertEquals(1, ben.syncNow().appliedOps)
            // An unknown head is never replaced.
            assertIs<CompactionResult.Skipped>(anna.compact())

            remote.put(
                RepositoryLayout.HEAD,
                """{"formatVersion":1,"snapshot":"0000000000000001-0000-dev_x-dev_x.json.zst","id":"0000000000000001-0000-dev_x","frontier":{}}"""
                    .encodeToByteArray(),
            )
            remote.put(
                "${RepositoryLayout.SNAPSHOTS}/0000000000000001-0000-dev_x-dev_x.json.zst",
                "garbage".encodeToByteArray(),
            )
            val carl = replica("carl")
            assertEquals(1, carl.syncNow().appliedOps)
            assertNull(carl.state.snapshotId)
        }
}
