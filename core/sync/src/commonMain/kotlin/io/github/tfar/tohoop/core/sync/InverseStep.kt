package io.github.tfar.tohoop.core.sync

import io.github.tfar.tohoop.core.model.CompletionId
import io.github.tfar.tohoop.core.model.TaskId
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlin.time.Instant

/**
 * One step that reverses a local operation (ADR-0019). Undo applies steps as new operations,
 * so they sync like any change.
 */
public sealed interface InverseStep {
    /** Writes the old values back. A field that had no value gets null. */
    public data class SetValues(
        val entity: EntityRef,
        val fields: Map<String, JsonElement>,
    ) : InverseStep

    /** Reverses the creation of an entity. */
    public data class DeleteEntity(
        val entity: EntityRef,
    ) : InverseStep

    public data class AddElement(
        val entity: EntityRef,
        val field: String,
        val element: String,
    ) : InverseStep

    /** Removes exactly the add of [tag], so a concurrent add by someone else survives. */
    public data class RemoveAdd(
        val entity: EntityRef,
        val field: String,
        val element: String,
        val tag: Hlc,
    ) : InverseStep

    public data class RevokeCompletion(
        val completion: CompletionId,
    ) : InverseStep

    /** Reverses a revocation with a new completion at the same time. */
    public data class CompleteAgain(
        val task: TaskId,
        val at: Instant,
    ) : InverseStep
}

/** The inverse of [op] in the current [state], before [op] is applied. Deletes have none (ADR-0019 rule 3). */
internal fun inverseOf(
    op: Op,
    state: CrdtState,
): InverseStep? =
    when (op) {
        is Op.SetFields -> {
            val record = state.entity(op.entity)
            if (record == null) {
                InverseStep.DeleteEntity(op.entity)
            } else {
                InverseStep.SetValues(op.entity, op.fields.keys.associateWith { record.fields[it]?.value ?: JsonNull })
            }
        }

        is Op.AddToSet -> {
            InverseStep.RemoveAdd(op.entity, op.field, op.element, op.hlc)
        }

        is Op.RemoveFromSet -> {
            InverseStep.AddElement(op.entity, op.field, op.element)
        }

        is Op.Complete -> {
            InverseStep.RevokeCompletion(op.completionId)
        }

        is Op.Revoke -> {
            state.allCompletions[op.completion]?.let { InverseStep.CompleteAgain(it.task, it.at) }
        }

        is Op.Delete -> {
            null
        }
    }
