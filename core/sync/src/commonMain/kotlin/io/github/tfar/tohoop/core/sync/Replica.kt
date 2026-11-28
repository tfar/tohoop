package io.github.tfar.tohoop.core.sync

import io.github.tfar.tohoop.core.model.CompletionId
import io.github.tfar.tohoop.core.model.DeviceId
import io.github.tfar.tohoop.core.model.TaskId
import io.github.tfar.tohoop.core.model.UserId
import kotlinx.serialization.json.JsonElement
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * The local copy of a repository on one device: merged state, unsent local operations
 * (outbox) and the read position per remote device.
 *
 * Local changes apply to [state] at once and wait in the outbox until [SyncEngine] uploads
 * them. Not thread-safe: confine it to one coroutine or thread.
 */
public class Replica(
    public val deviceId: DeviceId,
    public val userId: UserId,
    clock: Clock,
) {
    init {
        require(deviceId.isValid) { "Invalid device id: '${deviceId.value}'" }
    }

    private val hlcClock = HlcClock(deviceId, clock)
    private val outbox = mutableListOf<Op>()
    private val cursors = mutableMapOf<DeviceId, Long>()

    public val state: CrdtState = CrdtState()

    /** Sequence number of the next segment this device uploads. */
    public var nextSequence: Long = 1
        internal set

    /** Folder tag of the repository at the last completed read. */
    public var lastRepositoryTag: String? = null
        internal set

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

    /** Applies an operation read from another device. */
    internal fun applyRemote(op: Op) {
        hlcClock.observe(op.hlc)
        state.apply(op)
    }

    internal fun markUploaded(count: Int) {
        repeat(count) { outbox.removeAt(0) }
        cursors[deviceId] = nextSequence
        nextSequence++
    }

    internal fun advanceCursor(
        device: DeviceId,
        sequence: Long,
    ) {
        cursors[device] = sequence
    }

    private fun <T : Op> record(build: (Hlc) -> T): T {
        val op = build(hlcClock.now())
        state.apply(op)
        outbox += op
        return op
    }
}
