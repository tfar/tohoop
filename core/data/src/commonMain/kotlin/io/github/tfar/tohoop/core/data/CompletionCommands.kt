package io.github.tfar.tohoop.core.data

import io.github.tfar.tohoop.core.model.CompletionId
import io.github.tfar.tohoop.core.model.Recurrence
import io.github.tfar.tohoop.core.model.SubTasks
import io.github.tfar.tohoop.core.model.TaskId
import io.github.tfar.tohoop.core.sync.EntityRef
import io.github.tfar.tohoop.core.sync.EntityType
import io.github.tfar.tohoop.core.sync.FieldValues
import io.github.tfar.tohoop.core.sync.Fields
import io.github.tfar.tohoop.core.sync.materialize
import kotlin.time.Instant

/**
 * Household task changes (ADR-0011): recurrence and completion facts. A completion records
 * who did the task and when. It is a fact in the log, so two people completing at once never
 * conflict.
 */
public class CompletionCommands internal constructor(
    private val coordinator: SyncCoordinator,
) {
    /** Sets how [id] repeats. Null makes it a one-time task again. */
    public suspend fun setRecurrence(
        id: TaskId,
        recurrence: Recurrence?,
    ): Unit =
        coordinator.change {
            setFields(
                EntityRef(EntityType.TASK, id.value),
                mapOf(
                    Fields.RECURRENCE to FieldValues.recurrence(recurrence),
                ),
            )
        }

    /**
     * Records that the current user did [id] at [at] (default: now) and returns the completion id.
     * The sub-tasks of a repeating task are a checklist: they reset to open (ADR-0022).
     */
    public suspend fun complete(
        id: TaskId,
        at: Instant? = null,
    ): CompletionId {
        var completion: CompletionId? = null
        coordinator.change(UndoKind.DONE) {
            completion = complete(id, at).completionId
            val tasks = state.materialize().tasks
            if (tasks[id]?.recurrence != null) {
                SubTasks.childrenOf(id, tasks.values).filter { it.done }.forEach { child ->
                    setFields(EntityRef(EntityType.TASK, child.id.value), mapOf(Fields.DONE to FieldValues.bool(false)))
                }
            }
        }
        return checkNotNull(completion) { "The change block always records a completion" }
    }

    /** Undoes a completion, for example a tap by mistake. */
    public suspend fun revoke(completion: CompletionId): Unit = coordinator.change { revoke(completion) }
}
