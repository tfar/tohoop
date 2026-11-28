package io.github.tfar.tohoop.core.sync

import io.github.tfar.tohoop.core.model.CompletionId
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive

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

    /** Applies [op]. Applying the same operation again has no effect. */
    public fun apply(op: Op) {
        when (op) {
            is Op.SetFields ->
                record(op.entity, op.hlc).apply {
                    op.fields.forEach { (name, value) ->
                        setField(name, value, op.hlc)
                    }
                }
            is Op.Delete -> record(op.entity, op.hlc).setField(Fields.DELETED, JsonPrimitive(true), op.hlc)
            is Op.AddToSet -> record(op.entity, op.hlc).set(op.field).add(op.element, op.hlc)
            is Op.RemoveFromSet -> record(op.entity, op.hlc).set(op.field).remove(op.observed)
            is Op.Complete -> completions.getOrPut(op.completionId) { op }
            is Op.Revoke -> revoked += op.completion
        }
    }

    internal fun entities(type: EntityType): Map<String, EntityRecord> =
        entities
            .filterKeys {
                it.type == type
            }.mapKeys { it.key.id }

    internal fun entity(ref: EntityRef): EntityRecord? = entities[ref]

    /** Completions that are not revoked. */
    internal fun activeCompletions(): Collection<Op.Complete> =
        completions.values.filter { it.completionId !in revoked }

    /** A canonical text form of the full state, including clocks. Tests compare it. */
    internal fun canonicalDump(): String =
        buildString {
            entities.entries.sortedWith(compareBy({ it.key.type }, { it.key.id })).forEach { (ref, record) ->
                appendLine("${ref.type.wireName}/${ref.id} first=${record.firstSeen}")
                record.fields.entries.sortedBy { it.key }.forEach { (name, register) ->
                    appendLine("  $name=${register.value} @${register.hlc}")
                }
                record.sets.entries.sortedBy { it.key }.forEach { (name, set) ->
                    val adds =
                        set.adds.entries
                            .sortedBy { it.key }
                            .joinToString { "${it.key}=${it.value.sorted()}" }
                    appendLine("  $name:set adds=[$adds] removed=${set.removed.sorted()}")
                }
            }
            completions.keys
                .map { it.value }
                .sorted()
                .forEach { appendLine("completion $it") }
            revoked.map { it.value }.sorted().forEach { appendLine("revoked $it") }
        }

    private fun record(
        ref: EntityRef,
        hlc: Hlc,
    ): EntityRecord = entities.getOrPut(ref) { EntityRecord(hlc) }.also { it.observe(hlc) }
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
