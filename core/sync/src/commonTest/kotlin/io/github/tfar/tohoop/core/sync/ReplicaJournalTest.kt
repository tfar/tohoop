package io.github.tfar.tohoop.core.sync

import io.github.tfar.tohoop.core.model.DeviceId
import io.github.tfar.tohoop.core.model.ListId
import io.github.tfar.tohoop.core.testing.FakeClock
import io.github.tfar.tohoop.core.testing.FakeRemoteStore
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ReplicaJournalTest {
    /** Keeps what a local store would persist, and builds the snapshot it would load. */
    private class RecordingJournal : ReplicaJournal {
        val applied = mutableListOf<Op>()
        val pending = mutableListOf<Op>()
        val cursors = mutableMapOf<DeviceId, Long>()
        var nextSequence = 1L
        var tag: String? = null

        override fun onLocalOp(op: Op) {
            pending += op
        }

        override fun onRemoteSegment(
            device: DeviceId,
            sequence: Long,
            ops: List<Op>,
        ) {
            applied += ops
            cursors[device] = sequence
        }

        override fun onUploaded(
            sequence: Long,
            count: Int,
            uploaded: List<Op>,
        ) {
            applied += uploaded
            repeat(count) { pending.removeAt(0) }
            nextSequence = sequence + 1
        }

        override fun onRepositoryTag(tag: String) {
            this.tag = tag
        }

        var base: String? = null

        override fun onSnapshot(
            encoded: String,
            cursors: Map<DeviceId, Long>,
        ) {
            base = encoded
            this.cursors.putAll(cursors)
        }

        fun snapshot() = ReplicaSnapshot(applied.toList(), pending.toList(), cursors.toMap(), nextSequence, tag, base)
    }

    @Test
    fun restoredReplicaHasTheSameStateAndContinuesTheLog() =
        runTest {
            val clock = FakeClock()
            val remote = FakeRemoteStore.withRepository()
            val bob = Replica(device("dev_b"), user("bob"), clock)
            bob.setFields(listRef("from-bob"), mapOf(Fields.NAME to JsonPrimitive("Bob's")))
            SyncEngine(remote, Compressor.None).sync(bob)

            val journal = RecordingJournal()
            val alice = Replica(device("dev_a"), user("alice"), clock, journal = journal)
            alice.setFields(listRef("uploaded"), mapOf(Fields.NAME to JsonPrimitive("A")))
            assertIs<SyncResult.Success>(SyncEngine(remote, Compressor.None).sync(alice))
            alice.setFields(listRef("pending"), mapOf(Fields.NAME to JsonPrimitive("B")))

            val restored = Replica(device("dev_a"), user("alice"), clock, journal.snapshot())
            assertEquals(alice.state.canonicalDump(), restored.state.canonicalDump())
            assertEquals(alice.pendingOps, restored.pendingOps)
            assertEquals(1L, restored.cursor(device("dev_b")))
            assertEquals(2L, restored.nextSequence)
            assertEquals(alice.lastRepositoryTag, restored.lastRepositoryTag)

            // The clock moved past restored operations, even if the wall clock did not.
            val next = restored.setFields(listRef("after"), mapOf(Fields.NAME to JsonPrimitive("C")))
            assertTrue(alice.pendingOps.all { it.hlc < next.hlc })
            assertEquals(
                setOf("from-bob", "uploaded", "pending", "after"),
                restored.state
                    .materialize()
                    .lists.keys
                    .map(ListId::value)
                    .toSet(),
            )
        }

    @Test
    fun restoredReplicaKeepsAMergedSnapshot() =
        runTest {
            val clock = FakeClock()
            val remote = FakeRemoteStore.withRepository()
            val bob = Replica(device("dev_b"), user("bob"), clock)
            bob.setFields(listRef("from-bob"), mapOf(Fields.NAME to JsonPrimitive("Bob's")))
            SyncEngine(remote, Compressor.None).sync(bob)
            assertIs<CompactionResult.Compacted>(
                Compactor(remote, Compressor.None, clock).compact(bob, cleanup = false),
            )

            val journal = RecordingJournal()
            val alice = Replica(device("dev_a"), user("alice"), clock, journal = journal)
            assertIs<SyncResult.Success>(SyncEngine(remote, Compressor.None).sync(alice))
            assertEquals(1L, alice.cursor(device("dev_b")))

            val restored = Replica(device("dev_a"), user("alice"), clock, journal.snapshot())
            assertEquals(alice.state.canonicalDump(), restored.state.canonicalDump())
            assertEquals(alice.state.snapshotId, restored.state.snapshotId)
            assertEquals(1L, restored.cursor(device("dev_b")))
        }

    /** ADR-0028: the merged segment, the writer, its restored copy and a reader agree. */
    @Test
    fun mergedUploadKeepsWriterReaderAndRestoredCopyEqual() =
        runTest {
            val clock = FakeClock()
            val remote = FakeRemoteStore.withRepository()
            val journal = RecordingJournal()
            val alice = Replica(device("dev_a"), user("alice"), clock, journal = journal)
            val task = taskRef("t")
            alice.setFields(listRef("l"), mapOf(Fields.NAME to JsonPrimitive("Home")))
            alice.setFields(task, mapOf(Fields.LIST_ID to JsonPrimitive("l"), Fields.TITLE to JsonPrimitive("Milk")))
            listOf("a", "b", "c", "d").forEach { key ->
                clock.now += kotlin.time.Duration.parse("1s")
                alice.setFields(task, mapOf(Fields.SORT_KEY to JsonPrimitive(key)))
            }
            assertIs<SyncResult.Success>(SyncEngine(remote, Compressor.None).sync(alice))
            assertEquals(3, journal.applied.size, "list, task creation and the last sortKey write")

            val bob = Replica(device("dev_b"), user("bob"), clock)
            assertIs<SyncResult.Success>(SyncEngine(remote, Compressor.None).sync(bob))
            val restored = Replica(device("dev_a"), user("alice"), clock, journal.snapshot())
            assertEquals(alice.state.canonicalDump(), bob.state.canonicalDump())
            assertEquals(alice.state.canonicalDump(), restored.state.canonicalDump())
        }
}
