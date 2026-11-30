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
        /** What the segment holds: the [count] oldest outbox operations, merged (ADR-0028). Store these. */
        uploaded: List<Op>,
    )

    /** A read completed at repository folder tag [tag]. */
    public fun onRepositoryTag(tag: String)

    /**
     * A snapshot was merged (ADR-0003). Store [encoded] as the new base, replacing the old
     * one, together with the [cursors] it moved.
     */
    public fun onSnapshot(
        encoded: String,
        cursors: Map<DeviceId, Long>,
    )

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
            uploaded: List<Op>,
        ): Unit = Unit

        override fun onRepositoryTag(tag: String): Unit = Unit

        override fun onSnapshot(
            encoded: String,
            cursors: Map<DeviceId, Long>,
        ): Unit = Unit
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
    /** The last merged snapshot file as text (ADR-0003), or null. It applies before the operations. */
    val base: String? = null,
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
        // Rebuild the state, and move the clock past every known operation. A base that does
        // not decode (written by a newer app version) is skipped; the next sync reads it again.
        snapshot.base?.let(SnapshotCodec::decodeText)?.let { base ->
            hlcClock.observe(Hlc.parse(base.id) ?: return@let)
            state.merge(base)
        }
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

    /** Calls of [SyncEngine], [SnapshotReader] and [Compactor]. Kept apart from the local change API. */
    internal val sync: SyncSide = SyncSide()

    /** Inverse steps of the operations recorded while [captureInverse] runs, or null. */
    private var capture: MutableList<InverseStep>? = null

    /**
     * Runs [block] and returns its result with the steps that reverse its operations, in the
     * order to apply them (ADR-0019).
     */
    public fun <T> captureInverse(block: Replica.() -> T): Pair<T, List<InverseStep>> {
        val steps = mutableListOf<InverseStep>()
        capture = steps
        try {
            return block() to steps.asReversed().toList()
        } finally {
            capture = null
        }
    }

    /** Applies [steps] from [captureInverse] as new local operations. */
    public fun applyInverse(steps: List<InverseStep>) {
        steps.forEach { step ->
            when (step) {
                is InverseStep.SetValues -> setFields(step.entity, step.fields)
                is InverseStep.DeleteEntity -> delete(step.entity)
                is InverseStep.AddElement -> addToSet(step.entity, step.field, step.element)
                is InverseStep.RemoveAdd -> removeAdd(step)
                is InverseStep.RevokeCompletion -> revoke(step.completion)
                is InverseStep.CompleteAgain -> complete(step.task, step.at)
            }
        }
    }

    private fun removeAdd(step: InverseStep.RemoveAdd) {
        val live =
            state
                .entity(step.entity)
                ?.sets
                ?.get(step.field)
                ?.liveTags(step.element)
                .orEmpty()
        if (step.tag in live) {
            record { Op.RemoveFromSet(it, userId, step.entity, step.field, step.element, setOf(step.tag)) }
        }
    }

    private fun <T : Op> record(build: (Hlc) -> T): T {
        val op = build(hlcClock.now())
        capture?.let { steps -> inverseOf(op, state)?.let(steps::add) }
        state.apply(op)
        outbox += op
        journal.onLocalOp(op)
        return op
    }

    internal inner class SyncSide {
        /** Applies a segment read from another device and moves that device's cursor. */
        fun applyRemoteSegment(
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

        /** Merges a snapshot and moves every cursor to at least its frontier. */
        fun mergeSnapshot(snapshot: SnapshotDto) {
            Hlc.parse(snapshot.id)?.let(hlcClock::observe)
            state.merge(snapshot)
            snapshot.frontierByDevice().forEach { (device, sequence) ->
                if (sequence > cursor(device)) cursors[device] = sequence
            }
            // A frontier past this device's own segments means the folder was restored from
            // elsewhere. Never reuse a sequence number that a snapshot already covers.
            nextSequence = maxOf(nextSequence, cursor(deviceId) + 1)
            journal.onSnapshot(SnapshotCodec.encodeText(snapshot), cursors.toMap())
        }

        /** The current state as snapshot content. [Compactor] writes it. */
        fun exportSnapshot(
            foldBefore: Instant,
            gcBefore: Instant,
        ): SnapshotDto = state.export(hlcClock.now(), cursors.toMap(), foldBefore, gcBefore)

        fun markUploaded(count: Int) {
            val sent = outbox.take(count)
            val merged = OutboxMerge.merge(sent)
            repeat(count) { outbox.removeAt(0) }
            // Keep the same history as the devices that read the merged segment (ADR-0028).
            state.history.replace(sent, merged)
            val sequence = nextSequence
            cursors[deviceId] = sequence
            nextSequence++
            journal.onUploaded(sequence, count, merged)
        }

        fun completeRead(tag: String) {
            lastRepositoryTag = tag
            journal.onRepositoryTag(tag)
        }
    }
}
