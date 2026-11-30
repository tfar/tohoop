package io.github.tfar.tohoop.core.sync

/**
 * Drops field writes that a newer `SetFields` operation in the same upload overwrites
 * (ADR-0028). With last-writer-wins registers only the newest write of a field matters to
 * other devices, so the result merges to the same state. Other operation kinds stay as they
 * are. Deterministic: the same operations give the same result.
 */
internal object OutboxMerge {
    fun merge(ops: List<Op>): List<Op> {
        // The first operation of an entity stays whole: it sets the entity's creation time.
        val firsts =
            ops
                .groupBy { entityOf(it) }
                .mapNotNull { (entity, list) ->
                    list.first().takeIf { entity != null }
                }.toSet()
        val written = mutableSetOf<Pair<EntityRef, String>>()
        val kept = ArrayDeque<Op>()
        // Newest first: a field seen once is overwritten for every older operation.
        for (op in ops.asReversed()) {
            if (op !is Op.SetFields || op in firsts) {
                if (op is Op.SetFields) op.fields.keys.forEach { written += op.entity to it }
                kept.addFirst(op)
                continue
            }
            val fields = op.fields.filterKeys { (op.entity to it) !in written }
            op.fields.keys.forEach { written += op.entity to it }
            if (fields.isNotEmpty()) kept.addFirst(if (fields.size == op.fields.size) op else op.copy(fields = fields))
        }
        return kept.toList()
    }

    private fun entityOf(op: Op): EntityRef? =
        when (op) {
            is Op.SetFields -> op.entity
            is Op.Delete -> op.entity
            is Op.AddToSet -> op.entity
            is Op.RemoveFromSet -> op.entity
            is Op.Complete -> EntityRef(EntityType.TASK, op.task.value)
            is Op.Revoke -> null
        }
}
