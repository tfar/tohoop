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
    ) {
        db.transaction {
            queries.markOldestUploaded(count.toLong())
            queries.putMeta(KEY_NEXT_SEQUENCE, (sequence + 1).toString())
        }
    }

    override fun onRepositoryTag(tag: String) {
        queries.putMeta(KEY_REPOSITORY_TAG, tag)
    }

    private companion object {
        const val KEY_NEXT_SEQUENCE = "next_sequence"
        const val KEY_REPOSITORY_TAG = "repository_tag"
    }
}
