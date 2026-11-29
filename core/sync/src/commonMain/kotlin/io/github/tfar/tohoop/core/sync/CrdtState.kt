package io.github.tfar.tohoop.core.sync

import io.github.tfar.tohoop.core.model.CompletionId
import io.github.tfar.tohoop.core.model.TaskId
import io.github.tfar.tohoop.core.model.UserId
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlin.time.Instant

/**
 * Merged state of all operations (ADR-0002). [apply] is commutative, associative and
 * idempotent: every order of the same operations gives the same state.
 *
 * Not thread-safe: confine it to one coroutine or thread.
 */
public class CrdtState {
    private val entities = mutableMapOf<EntityRef, EntityRecord>()
    private val completions = mutableMapOf<CompletionId, Op.Complete>()
    private val revoked = mutableSetOf<CompletionId>()

    /** Recent changes per task (ADR-0020). */
    internal val history = TaskHistory()

    /** Folded completions of the newest merged snapshot (ADR-0003 rule 3). */
    internal var fold: Fold = Fold.NONE
        private set

    /** Wall time in ms before which operations are ignored (ADR-0003 rules 6 and 7). */
    internal var gcHorizon: Long = 0
        private set

    /** All entity records, also deleted ones. [export] reads them. */
    internal val records: Map<EntityRef, EntityRecord> get() = entities

    /** All known completions, also revoked and folded ones. */
    internal val allCompletions: Map<CompletionId, Op.Complete> get() = completions

    internal val revokedCompletions: Set<CompletionId> get() = revoked

    /** HLC of the newest merged snapshot, or null. */
    public val snapshotId: Hlc? get() = fold.source

    /** Applies [op]. Applying the same operation again has no effect. */
    public fun apply(op: Op) {
        // A late operation older than the horizon could bring back a removed tombstone's entity.
        if (op.hlc.wallMillis < gcHorizon) return
        history.record(op)
        when (op) {
            is Op.SetFields -> {
                record(op.entity, op.hlc).apply {
                    op.fields.forEach { (name, value) ->
                        setField(name, value, op.hlc)
                    }
                }
            }

            is Op.Delete -> {
                record(op.entity, op.hlc).setField(Fields.DELETED, JsonPrimitive(true), op.hlc)
            }

            is Op.AddToSet -> {
                record(op.entity, op.hlc).set(op.field).add(op.element, op.hlc)
            }

            is Op.RemoveFromSet -> {
                record(op.entity, op.hlc).set(op.field).remove(op.observed)
            }

            is Op.Complete -> {
                completions.getOrPut(op.completionId) { op }
            }

            is Op.Revoke -> {
                revoked += op.completion
            }
        }
    }

    internal fun entities(type: EntityType): Map<String, EntityRecord> =
        entities
            .filterKeys {
                it.type == type
            }.mapKeys { it.key.id }

    internal fun entity(ref: EntityRef): EntityRecord? = entities[ref]

    /** Completions that are not revoked and not folded into [foldedCounts]. */
    internal fun activeCompletions(): Collection<Op.Complete> =
        completions.values.filter { it.completionId !in revoked && fold.isFact(it) }

    /** Occurrence credits of completions folded by compaction. */
    internal fun foldedCounts(): List<FoldedDto> = fold.counts

    /**
     * Merges a snapshot. This is a join like [apply]: the result does not depend on the order
     * of snapshots and operations. Fold data comes from the newest snapshot only, because each
     * snapshot already contains the folds of the one before it (see [Compactor]).
     */
    internal fun merge(snapshot: SnapshotDto) {
        gcHorizon = maxOf(gcHorizon, snapshot.gcHorizon ?: 0)
        snapshot.entities.forEach(::mergeEntity)
        snapshot.history.forEach { (task, changes) ->
            changes.forEach { history.add(task, ChangeRecord(hlc(it.h), UserId(it.a), it.c)) }
        }
        history.prune(gcHorizon)
        snapshot.completions.forEach { dto ->
            val op = Op.Complete(hlc(dto.h), UserId(dto.author), TaskId(dto.task), Instant.parse(dto.at))
            completions.getOrPut(op.completionId) { op }
        }
        revoked += snapshot.revoked.map(::CompletionId)
        val id = hlc(snapshot.id)
        if (fold.source == null || id > checkNotNull(fold.source)) {
            fold =
                Fold(
                    id,
                    snapshot.foldHorizon?.let(Instant::parse),
                    snapshot.kept.mapTo(mutableSetOf(), ::CompletionId),
                    snapshot.folded,
                )
        }
    }

    private fun mergeEntity(dto: EntityDto) {
        val ref = EntityRef(checkNotNull(EntityType.fromWireName(dto.type)) { "Validated snapshot" }, dto.id)
        val record = record(ref, hlc(dto.firstSeen))
        dto.fields.forEach { (name, register) -> record.setField(name, register.v, hlc(register.h)) }
        dto.sets.forEach { (name, set) ->
            val target = record.set(name)
            set.adds.forEach { (element, tags) -> tags.forEach { target.add(element, hlc(it)) } }
            target.remove(set.removed.mapTo(mutableSetOf(), ::hlc))
        }
    }

    private fun hlc(text: String): Hlc = checkNotNull(Hlc.parse(text)) { "Validated snapshot" }

    private fun record(
        ref: EntityRef,
        hlc: Hlc,
    ): EntityRecord = entities.getOrPut(ref) { EntityRecord(hlc) }.also { it.observe(hlc) }
}

/** Fold data of one snapshot. [isFact] says whether a completion still counts on its own. */
internal data class Fold(
    val source: Hlc?,
    val horizon: Instant?,
    val kept: Set<CompletionId>,
    val counts: List<FoldedDto>,
) {
    fun isFact(completion: Op.Complete): Boolean =
        horizon == null || completion.at >= horizon || completion.completionId in kept

    companion object {
        val NONE = Fold(null, null, emptySet(), emptyList())
    }
}

internal data class Register(
    val value: JsonElement,
    val hlc: Hlc,
)

internal class EntityRecord(
    firstSeen: Hlc,
) {
    /** The oldest operation on this entity. Its wall time is the creation time. */
    var firstSeen: Hlc = firstSeen
        private set
    val fields = mutableMapOf<String, Register>()
    val sets = mutableMapOf<String, ObservedRemoveSet>()

    val isDeleted: Boolean get() = (fields[Fields.DELETED]?.value as? JsonPrimitive)?.content == "true"

    fun observe(hlc: Hlc) {
        if (hlc < firstSeen) firstSeen = hlc
    }

    fun setField(
        name: String,
        value: JsonElement,
        hlc: Hlc,
    ) {
        val current = fields[name]
        if (current == null || hlc > current.hlc) fields[name] = Register(value, hlc)
    }

    fun set(name: String): ObservedRemoveSet = sets.getOrPut(name) { ObservedRemoveSet() }
}

/**
 * Add-wins observed-remove set. Each add has a unique tag (its HLC). A remove deletes only
 * the tags it observed, so a concurrent add survives.
 */
internal class ObservedRemoveSet {
    val adds = mutableMapOf<String, MutableSet<Hlc>>()

    // Kept even for adds not seen yet: a remove can arrive before its add.
    val removed = mutableSetOf<Hlc>()

    fun add(
        element: String,
        tag: Hlc,
    ) {
        adds.getOrPut(element) { mutableSetOf() } += tag
    }

    fun remove(tags: Set<Hlc>) {
        removed += tags
    }

    fun liveTags(element: String): Set<Hlc> = adds[element].orEmpty() - removed

    fun elements(): Set<String> = adds.keys.filter { liveTags(it).isNotEmpty() }.toSet()
}
