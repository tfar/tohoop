package io.github.tfar.tohoop.core.sync

import io.github.tfar.tohoop.core.model.ListId
import io.github.tfar.tohoop.core.testing.FakeClock
import io.github.tfar.tohoop.core.testing.FakeRemoteStore
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class SyncEngineTest {
    private val clock = FakeClock()
    private val remote = FakeRemoteStore.withRepository()
    private val alice = Replica(device("dev_a"), user("alice"), clock)
    private val bob = Replica(device("dev_b"), user("bob"), clock)

    private fun Replica.nameList(
        id: String,
        name: String,
    ) = setFields(listRef(id), mapOf(Fields.NAME to JsonPrimitive(name)))

    private suspend fun SyncEngine.syncOk(replica: Replica): SyncReport {
        val result = sync(replica)
        assertIs<SyncResult.Success>(result, "sync failed: $result")
        return result.report
    }

    @Test
    fun changesTravelBetweenDevices() =
        runTest {
            alice.nameList("l1", "Einkauf")
            val aliceEngine = SyncEngine(remote, Compressor.None)
            assertEquals(1, aliceEngine.syncOk(alice).uploadedOps)
            assertEquals(setOf("tohoop.json", "ops/dev_a/0000000001.jsonl.zst"), remote.paths())

            val report = SyncEngine(remote, Compressor.None).syncOk(bob)
            assertEquals(1, report.appliedOps)
            assertEquals(
                "Einkauf",
                bob.state
                    .materialize()
                    .lists
                    .getValue(ListId("l1"))
                    .name,
            )
            assertEquals(1, bob.cursor(device("dev_a")))
        }

    @Test
    fun eachSyncWritesOneNewSegment() =
        runTest {
            val engine = SyncEngine(remote, Compressor.None)
            alice.nameList("l1", "A")
            alice.nameList("l2", "B")
            engine.syncOk(alice)
            alice.nameList("l3", "C")
            engine.syncOk(alice)
            assertEquals(
                listOf(1L, 2L),
                remote.paths().mapNotNull { RepositoryLayout.parseSegmentName(it.substringAfterLast('/')) }.sorted(),
            )
            assertEquals(3L, alice.nextSequence)
            assertTrue(alice.pendingOps.isEmpty())
        }

    @Test
    fun unchangedFolderTagSkipsReading() =
        runTest {
            val engine = SyncEngine(remote, Compressor.None)
            engine.syncOk(bob)
            val before = remote.requestCount
            val report = engine.syncOk(bob)
            assertTrue(report.remoteUnchanged)
            assertEquals(1, remote.requestCount - before) // only the folder tag request
        }

    @Test
    fun gapStopsReadingThatDevice() =
        runTest {
            alice.nameList("l1", "first")
            val aliceEngine = SyncEngine(remote, Compressor.None)
            aliceEngine.syncOk(alice)
            alice.nameList("l2", "second")
            aliceEngine.syncOk(alice)
            alice.nameList("l3", "third")
            aliceEngine.syncOk(alice)
            val second = RepositoryLayout.segmentPath(device("dev_a"), 2)
            val content = checkNotNull(remote.content(second))
            remote.delete(second) // for example an upload that is still in progress

            val bobEngine = SyncEngine(remote, Compressor.None)
            val report = bobEngine.syncOk(bob)
            assertEquals(mapOf(device("dev_a") to StallReason.MISSING_SEGMENT), report.stalledDevices)
            assertEquals(
                setOf(ListId("l1")),
                bob.state
                    .materialize()
                    .lists.keys,
            )

            remote.put(second, content)
            assertTrue(bobEngine.syncOk(bob).stalledDevices.isEmpty())
            assertEquals(
                setOf("l1", "l2", "l3"),
                bob.state
                    .materialize()
                    .lists.keys
                    .map { it.value }
                    .toSet(),
            )
        }

    @Test
    fun invalidSegmentStallsAndIsRetriedLater() =
        runTest {
            val path = RepositoryLayout.segmentPath(device("dev_a"), 1)
            remote.put(path, "{\"hlc\":".encodeToByteArray()) // partial upload
            val engine = SyncEngine(remote, Compressor.None)
            assertEquals(StallReason.INVALID_SEGMENT, engine.syncOk(bob).stalledDevices[device("dev_a")])

            alice.nameList("l1", "fixed")
            remote.put(path, OpCodec.encode(alice.pendingOps))
            assertEquals(1, engine.syncOk(bob).appliedOps)
        }

    @Test
    fun operationsOfAnotherDeviceInMyFolderAreRejected() =
        runTest {
            alice.nameList("l1", "spoofed")
            remote.put(RepositoryLayout.segmentPath(device("dev_x"), 1), OpCodec.encode(alice.pendingOps))
            val report = SyncEngine(remote, Compressor.None).syncOk(bob)
            assertEquals(StallReason.FOREIGN_OPERATION, report.stalledDevices[device("dev_x")])
            assertTrue(
                bob.state
                    .materialize()
                    .lists
                    .isEmpty(),
            )
        }

    @Test
    fun oversizedSegmentIsRejected() =
        runTest {
            remote.put(RepositoryLayout.segmentPath(device("dev_a"), 1), ByteArray(SyncEngine.MAX_SEGMENT_BYTES + 1))
            assertEquals(
                StallReason.SEGMENT_TOO_LARGE,
                SyncEngine(remote, Compressor.None).syncOk(bob).stalledDevices[device("dev_a")],
            )
        }

    @Test
    fun lostUploadResponseDoesNotDuplicateOrSkip() =
        runTest {
            val engine = SyncEngine(remote, Compressor.None)
            alice.nameList("l1", "A")
            remote.loseNextCreateResponse = true
            assertIs<SyncResult.Failure>(engine.sync(alice))
            assertEquals(1, alice.pendingOps.size) // still in the outbox

            engine.syncOk(alice) // finds its own identical file and accepts it
            assertTrue(alice.pendingOps.isEmpty())
            assertEquals(2L, alice.nextSequence)
            assertEquals(1, remote.paths().count { it.startsWith("ops/dev_a/") })
        }

    @Test
    fun foreignFileAtMySequenceMovesToNextFreeNumber() =
        runTest {
            remote.put(RepositoryLayout.segmentPath(device("dev_a"), 1), "other content\n".encodeToByteArray())
            alice.nameList("l1", "A")
            SyncEngine(remote, Compressor.None).syncOk(alice)
            assertTrue(RepositoryLayout.segmentPath(device("dev_a"), 2) in remote.paths())
            assertEquals(3L, alice.nextSequence)
        }

    @Test
    fun offlineKeepsOutbox() =
        runTest {
            alice.nameList("l1", "A")
            remote.unavailable += ""
            val result = SyncEngine(remote, Compressor.None).sync(alice)
            assertIs<SyncResult.Failure>(result)
            assertIs<SyncFailure.RemoteUnavailable>(result.failure)
            assertEquals(1, alice.pendingOps.size)
        }

    @Test
    fun folderWithoutMarkerIsNotARepository() =
        runTest {
            val result = SyncEngine(FakeRemoteStore(), Compressor.None).sync(alice)
            assertEquals(SyncResult.Failure(SyncFailure.NotARepository), result)
        }

    @Test
    fun newerFormatIsRefusedWithoutWriting() =
        runTest {
            val newer =
                FakeRemoteStore().apply {
                    put(
                        RepositoryLayout.MARKER,
                        """{"formatVersion":"2.0","repoId":"r"}""".encodeToByteArray(),
                    )
                }
            alice.nameList("l1", "A")
            assertEquals(
                SyncResult.Failure(SyncFailure.UnsupportedFormat("2.0")),
                SyncEngine(newer, Compressor.None).sync(alice),
            )
            assertEquals(setOf(RepositoryLayout.MARKER), newer.paths())
        }

    @Test
    fun segmentNamesParseStrictly() {
        assertEquals(42L, RepositoryLayout.parseSegmentName("0000000042.jsonl.zst"))
        listOf(
            "42.jsonl.zst",
            "0000000042.jsonl",
            "000000004x.jsonl.zst",
            "0000000000.jsonl.zst",
            "0000000042.jsonl.zst.part",
        ).forEach { assertEquals(null, RepositoryLayout.parseSegmentName(it), it) }
    }
}
