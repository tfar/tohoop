package io.github.tfar.tohoop.core.sync

import io.github.tfar.tohoop.core.model.UserId
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive

/** One change of a task: new field values, a deletion, or a tag added or removed (ADR-0020). */
internal data class ChangeRecord(
    val hlc: Hlc,
    val author: UserId,
    val changes: Map<String, JsonElement>,
)

/**
 * The newest [MAX_PER_TASK] changes per task (ADR-0020). It keeps the top entries by HLC of
 * everything it has seen, so the result does not depend on the order of operations and
 * snapshots: merge stays commutative, associative and idempotent.
 */
internal class TaskHistory {
    private val byTask = mutableMapOf<String, MutableMap<Hlc, ChangeRecord>>()

    fun record(op: Op) {
        val change =
            when (op) {
                is Op.SetFields -> op.fields
                is Op.Delete -> mapOf(Fields.DELETED to JsonPrimitive(true))
                is Op.AddToSet -> mapOf(TAG_ADDED to JsonPrimitive(op.element))
                is Op.RemoveFromSet -> mapOf(TAG_REMOVED to JsonPrimitive(op.element))
                is Op.Complete, is Op.Revoke -> return
            }
        val entity = entityOf(op) ?: return
        if (entity.type == EntityType.TASK) add(entity.id, ChangeRecord(op.hlc, op.author, change))
    }

    fun add(
        task: String,
        change: ChangeRecord,
    ) {
        byTask.getOrPut(task) { mutableMapOf() }[change.hlc] = change
    }

    /**
     * Replaces the records of [old] operations with those of [new] ones: the writer of an
     * upload keeps the same history as the devices that read the merged segment (ADR-0028).
     */
    fun replace(
        old: List<Op>,
        new: List<Op>,
    ) {
        old.forEach { op -> entityOf(op)?.let { byTask[it.id]?.remove(op.hlc) } }
        new.forEach(::record)
    }

    /** Drops changes older than [horizonMillis], like tombstones (ADR-0003). */
    fun prune(horizonMillis: Long) {
        byTask.values.forEach { changes -> changes.keys.removeAll { it.wallMillis < horizonMillis } }
        byTask.values.removeAll { it.isEmpty() }
    }

    /**
     * The newest [MAX_PER_TASK] changes per task id, newest first. The limit applies here, not
     * when adding: removing a record (ADR-0028) must not bring back one that was cut off.
     */
    fun all(): Map<String, List<ChangeRecord>> =
        byTask.mapValues { (_, changes) -> changes.values.sortedByDescending { it.hlc }.take(MAX_PER_TASK) }

    private fun entityOf(op: Op): EntityRef? =
        when (op) {
            is Op.SetFields -> op.entity
            is Op.Delete -> op.entity
            is Op.AddToSet -> op.entity.takeIf { op.field == Fields.TAGS }
            is Op.RemoveFromSet -> op.entity.takeIf { op.field == Fields.TAGS }
            is Op.Complete, is Op.Revoke -> null
        }

    companion object {
        const val MAX_PER_TASK = 50

        /** Keys of tag changes. They cannot clash with field names, which have no sign. */
        const val TAG_ADDED = "+tag"
        const val TAG_REMOVED = "-tag"
    }
}
