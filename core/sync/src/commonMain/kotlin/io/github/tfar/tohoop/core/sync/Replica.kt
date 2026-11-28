package io.github.tfar.tohoop.core.sync

import io.github.tfar.tohoop.core.model.CompletionId
import io.github.tfar.tohoop.core.model.DeviceId
import io.github.tfar.tohoop.core.model.TaskId
import io.github.tfar.tohoop.core.model.UserId
import kotlinx.serialization.json.JsonElement
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * Receives every change of a [Replica], so that a local store can persist it. Calls happen
 * on the replica's thread, after the change applied to the in-memory state.
 */
public interface ReplicaJournal {
    /** A local operation was recorded and waits in the outbox. */
    public fun onLocalOp(op: Op)

    /** Segment [sequence] of [device] was applied. Persist [ops] and the cursor together. */
    public fun onRemoteSegment(
        device: DeviceId,
        sequence: Long,
        ops: List<Op>,
    )

    /** The oldest [count] outbox operations were uploaded as segment [sequence]. */
    public fun onUploaded(
        sequence: Long,
        count: Int,
    )

    /** A read completed at repository folder tag [tag]. */
    public fun onRepositoryTag(tag: String)

    /** A journal that keeps nothing. For tests and previews. */
    public object None : ReplicaJournal {
        override fun onLocalOp(op: Op): Unit = Unit

        override fun onRemoteSegment(
            device: DeviceId,
            sequence: Long,
            ops: List<Op>,
        ): Unit = Unit

        override fun onUploaded(
            sequence: Long,
            count: Int,
        ): Unit = Unit

        override fun onRepositoryTag(tag: String): Unit = Unit
    }
}

/** Persisted content of a [Replica]. A local store loads it on start. */
public data class ReplicaSnapshot(
    /** All operations that are part of the state: uploaded local ones and remote ones. */
    val appliedOps: List<Op>,
    /** Local operations not uploaded yet, oldest first. They are part of the state too. */
    val pendingOps: List<Op>,
    val cursors: Map<DeviceId, Long>,
    val nextSequence: Long,
    val lastRepositoryTag: String?,
) {
    public companion object {
        public val EMPTY: ReplicaSnapshot = ReplicaSnapshot(emptyList(), emptyList(), emptyMap(), 1, null)
    }
}

/**
 * The local copy of a repository on one device: merged state, unsent local operations
 * (outbox) and the read position per remote device.
 *
 * Local changes apply to [state] at once and wait in the outbox until [SyncEngine] uploads
 * them. Every change also goes to [journal]. Not thread-safe: confine it to one coroutine or
 * thread.
 */
public class Replica(
    public val deviceId: DeviceId,
    public val userId: UserId,
    clock: Clock,
    snapshot: ReplicaSnapshot = ReplicaSnapshot.EMPTY,
    private val journal: ReplicaJournal = ReplicaJournal.None,
) {
    init {
        require(deviceId.isValid) { "Invalid device id: '${deviceId.value}'" }
    }

    private val hlcClock = HlcClock(deviceId, clock)
    private val outbox = snapshot.pendingOps.toMutableList()
    private val cursors = snapshot.cursors.toMutableMap()

    public val state: CrdtState = CrdtState()

    /** Sequence number of the next segment this device uploads. */
    public var nextSequence: Long = snapshot.nextSequence
        internal set

    /** Folder tag of the repository at the last completed read. */
    public var lastRepositoryTag: String? = snapshot.lastRepositoryTag
        private set

    init {
        // Rebuild the state, and move the clock past every known operation.
        (snapshot.appliedOps + snapshot.pendingOps).forEach {
            hlcClock.observe(it.hlc)
            state.apply(it)
        }
    }

    /** Operations recorded locally and not uploaded yet, oldest first. */
    public val pendingOps: List<Op> get() = outbox.toList()

    /** The last applied segment of [device], or 0 if none. */
    public fun cursor(device: DeviceId): Long = cursors[device] ?: 0

    public fun setFields(
        entity: EntityRef,
        fields: Map<String, JsonElement>,
    ): Op = record { Op.SetFields(it, userId, entity, fields) }

    public fun delete(entity: EntityRef): Op = record { Op.Delete(it, userId, entity) }

    public fun addToSet(
        entity: EntityRef,
        field: String,
        element: String,
    ): Op = record { Op.AddToSet(it, userId, entity, field, element) }

    /** Removes [element] from a set field. Returns null if the element is not in the set. */
    public fun removeFromSet(
        entity: EntityRef,
        field: String,
        element: String,
    ): Op? {
        val observed =
            state
                .entity(entity)
                ?.sets
                ?.get(field)
                ?.liveTags(element)
                .orEmpty()
        if (observed.isEmpty()) return null
        return record { Op.RemoveFromSet(it, userId, entity, field, element, observed) }
    }

    /** Records a completion of [task]. [at] defaults to the HLC wall time of the operation. */
    public fun complete(
        task: TaskId,
        at: Instant? = null,
    ): Op.Complete = record { Op.Complete(it, userId, task, at ?: Instant.fromEpochMilliseconds(it.wallMillis)) }

    public fun revoke(completion: CompletionId): Op = record { Op.Revoke(it, userId, completion) }

    /** Applies a segment read from another device and moves that device's cursor. */
    internal fun applyRemoteSegment(
        device: DeviceId,
        sequence: Long,
        ops: List<Op>,
    ) {
        ops.forEach {
            hlcClock.observe(it.hlc)
            state.apply(it)
        }
        cursors[device] = sequence
        journal.onRemoteSegment(device, sequence, ops)
    }

    internal fun markUploaded(count: Int) {
        repeat(count) { outbox.removeAt(0) }
        val sequence = nextSequence
        cursors[deviceId] = sequence
        nextSequence++
        journal.onUploaded(sequence, count)
    }

    internal fun completeRead(tag: String) {
        lastRepositoryTag = tag
        journal.onRepositoryTag(tag)
    }

    private fun <T : Op> record(build: (Hlc) -> T): T {
        val op = build(hlcClock.now())
        state.apply(op)
        outbox += op
        journal.onLocalOp(op)
        return op
    }
}
