package io.github.tfar.tohoop.core.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import io.github.tfar.tohoop.core.data.db.TohoopDatabase
import io.github.tfar.tohoop.core.model.DeviceId
import io.github.tfar.tohoop.core.model.UserId
import io.github.tfar.tohoop.core.sync.Compactor
import io.github.tfar.tohoop.core.sync.Compressor
import io.github.tfar.tohoop.core.sync.EntityRef
import io.github.tfar.tohoop.core.sync.EntityType
import io.github.tfar.tohoop.core.sync.FieldValues
import io.github.tfar.tohoop.core.sync.Fields
import io.github.tfar.tohoop.core.sync.Replica
import io.github.tfar.tohoop.core.sync.SyncEngine
import io.github.tfar.tohoop.core.sync.SyncResult
import io.github.tfar.tohoop.core.sync.materialize
import io.github.tfar.tohoop.core.testing.FakeClock
import io.github.tfar.tohoop.core.testing.FakeRemoteStore
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class SqlReplicaStoreTest {
    private fun database() =
        TohoopDatabase(
            JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also {
                TohoopDatabase.Schema.create(it)
            },
        )

    private fun list(id: String) = EntityRef(EntityType.LIST, id)

    @Test
    fun replicaSurvivesARestart() =
        runTest {
            val clock = FakeClock()
            val remote = FakeRemoteStore.withRepository()
            val bob = Replica(DeviceId("dev-b"), UserId("bob"), clock)
            bob.setFields(list("from-bob"), mapOf(Fields.NAME to FieldValues.string("Bob")))
            SyncEngine(remote, Compressor.None).sync(bob)

            val db = database()
            val store = SqlReplicaStore(db)
            val alice = Replica(DeviceId("dev-a"), UserId("alice"), clock, store.load(), store)
            alice.setFields(list("uploaded"), mapOf(Fields.NAME to FieldValues.string("A")))
            assertIs<SyncResult.Success>(SyncEngine(remote, Compressor.None).sync(alice))
            alice.setFields(list("pending"), mapOf(Fields.NAME to FieldValues.string("B")))

            // "Restart": a new replica from the same database.
            val reopened = SqlReplicaStore(db).load()
            val restored = Replica(DeviceId("dev-a"), UserId("alice"), clock, reopened, SqlReplicaStore(db))
            assertEquals(alice.state.materialize(), restored.state.materialize())
            assertEquals(alice.pendingOps, restored.pendingOps)
            assertEquals(2L, restored.nextSequence)
            assertEquals(1L, restored.cursor(DeviceId("dev-b")))
            assertEquals(alice.lastRepositoryTag, restored.lastRepositoryTag)

            // The restored replica uploads its pending operation, and nothing twice.
            assertIs<SyncResult.Success>(SyncEngine(remote, Compressor.None).sync(restored))
            assertEquals(2, remote.paths().count { it.startsWith("ops/dev-a/") })
            assertEquals(emptyList(), SqlReplicaStore(db).load().pendingOps)
        }

    @Test
    fun undecodableRowsAreSkipped() {
        val db = database()
        db.replicaQueries.insertOp("0000000000000001-0000-dev-x", """{"op":"future"}""", 0)
        assertEquals(emptyList(), SqlReplicaStore(db).load().appliedOps)
    }

    @Test
    fun aMergedSnapshotSurvivesARestart() =
        runTest {
            val clock = FakeClock()
            val remote = FakeRemoteStore.withRepository()
            val bob = Replica(DeviceId("dev-b"), UserId("bob"), clock)
            bob.setFields(list("from-bob"), mapOf(Fields.NAME to FieldValues.string("Bob")))
            SyncEngine(remote, Compressor.None).sync(bob)
            Compactor(remote, Compressor.None, clock).compact(bob, cleanup = false)

            val db = database()
            val store = SqlReplicaStore(db)
            val alice = Replica(DeviceId("dev-a"), UserId("alice"), clock, store.load(), store)
            assertIs<SyncResult.Success>(SyncEngine(remote, Compressor.None).sync(alice))

            val restored = Replica(DeviceId("dev-a"), UserId("alice"), clock, SqlReplicaStore(db).load())
            assertEquals(alice.state.materialize(), restored.state.materialize())
            assertEquals(alice.state.snapshotId, restored.state.snapshotId)
            assertEquals(1L, restored.cursor(DeviceId("dev-b")))
        }
}
