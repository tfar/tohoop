package io.github.tfar.tohoop.core.data

import io.github.tfar.tohoop.core.data.db.TohoopDatabase
import io.github.tfar.tohoop.core.model.DeviceId
import io.github.tfar.tohoop.core.sync.Op
import io.github.tfar.tohoop.core.sync.OpCodec
import io.github.tfar.tohoop.core.sync.ReplicaJournal
import io.github.tfar.tohoop.core.sync.ReplicaSnapshot

/**
 * Persists a replica in SQLite. Implements [ReplicaJournal], so every change is written when
 * it happens. Call it only from the replica's dispatcher.
 */
internal class SqlReplicaStore(
    private val db: TohoopDatabase,
) : ReplicaJournal {
    private val queries get() = db.replicaQueries

    fun load(): ReplicaSnapshot =
        ReplicaSnapshot(
            // Lines that do not decode come from a newer app version. They stay stored but unused.
            appliedOps = queries.selectApplied().executeAsList().mapNotNull(OpCodec::decodeLine),
            pendingOps = queries.selectPending().executeAsList().mapNotNull(OpCodec::decodeLine),
            cursors = queries.selectCursors().executeAsList().associate { DeviceId(it.device) to it.sequence },
            nextSequence = queries.getMeta(KEY_NEXT_SEQUENCE).executeAsOneOrNull()?.toLongOrNull() ?: 1,
            lastRepositoryTag = queries.getMeta(KEY_REPOSITORY_TAG).executeAsOneOrNull(),
            base = queries.getMeta(KEY_BASE_SNAPSHOT).executeAsOneOrNull(),
        )

    override fun onLocalOp(op: Op) {
        queries.insertOp(op.hlc.encode(), OpCodec.encodeLine(op), pending = 1)
    }

    override fun onRemoteSegment(
        device: DeviceId,
        sequence: Long,
        ops: List<Op>,
    ) {
        db.transaction {
            ops.forEach { queries.insertOp(it.hlc.encode(), OpCodec.encodeLine(it), pending = 0) }
            queries.upsertCursor(device.value, sequence)
        }
    }

    override fun onUploaded(
        sequence: Long,
        count: Int,
        uploaded: List<Op>,
    ) {
        db.transaction {
            // Store what the segment holds: the merged operations (ADR-0028).
            queries.deleteOldestPending(count.toLong())
            uploaded.forEach { queries.insertOp(it.hlc.encode(), OpCodec.encodeLine(it), pending = 0) }
            queries.putMeta(KEY_NEXT_SEQUENCE, (sequence + 1).toString())
        }
    }

    override fun onRepositoryTag(tag: String) {
        queries.putMeta(KEY_REPOSITORY_TAG, tag)
    }

    /** The merged snapshot replaces the old base. Operations stay: applying them again changes nothing. */
    override fun onSnapshot(
        encoded: String,
        cursors: Map<DeviceId, Long>,
    ) {
        db.transaction {
            queries.putMeta(KEY_BASE_SNAPSHOT, encoded)
            cursors.forEach { (device, sequence) -> queries.upsertCursor(device.value, sequence) }
        }
    }

    private companion object {
        const val KEY_NEXT_SEQUENCE = "next_sequence"
        const val KEY_REPOSITORY_TAG = "repository_tag"
        const val KEY_BASE_SNAPSHOT = "base_snapshot"
    }
}
