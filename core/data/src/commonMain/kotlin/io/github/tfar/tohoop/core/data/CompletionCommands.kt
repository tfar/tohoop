package io.github.tfar.tohoop.core.data

import io.github.tfar.tohoop.core.model.CompletionId
import io.github.tfar.tohoop.core.model.Postponement
import io.github.tfar.tohoop.core.model.Recurrence
import io.github.tfar.tohoop.core.model.Scheduler
import io.github.tfar.tohoop.core.model.SubTasks
import io.github.tfar.tohoop.core.model.TaskId
import io.github.tfar.tohoop.core.sync.EntityRef
import io.github.tfar.tohoop.core.sync.EntityType
import io.github.tfar.tohoop.core.sync.FieldValues
import io.github.tfar.tohoop.core.sync.Fields
import io.github.tfar.tohoop.core.sync.materialize
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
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

    /**
     * Skips or postpones the occurrence of [id] that ADR-0011 dates [occurrence] (ADR-0040).
     * Null clears it. Skips and postponements are no completions: they count for nobody.
     */
    public suspend fun postpone(
        id: TaskId,
        occurrence: LocalDate,
        value: Postponement?,
    ): Unit =
        coordinator.change(if (value == Postponement.Skip) UndoKind.SKIP else UndoKind.POSTPONE) {
            setFields(
                EntityRef(EntityType.TASK, id.value),
                mapOf(Fields.postpone(occurrence) to FieldValues.postponement(value)),
            )
        }

    /**
     * Skips the open occurrence of the repeating task [id] at [now], and every later one that
     * is due before today, so the task is due next from today on (ADR-0040, ADR-0043). One
     * change: one undo brings all of them back.
     */
    public suspend fun skip(
        id: TaskId,
        now: Instant,
        zone: TimeZone,
    ) {
        val view = coordinator.view.value
        val task = view.tasks[id]?.takeIf { it.recurrence != null } ?: return
        val today = now.toLocalDateTime(zone).date
        val skipped = mutableMapOf<LocalDate, Postponement>()
        do {
            val schedule =
                Scheduler.schedule(
                    task.copy(postponed = task.postponed + skipped),
                    view.completions,
                    now,
                    zone,
                )
            val occurrence = schedule.occurrence ?: break
            skipped[occurrence] = Postponement.Skip
            val next = Scheduler.schedule(task.copy(postponed = task.postponed + skipped), view.completions, now, zone)
            val pastDue =
                next.due
                    ?.toLocalDateTime(zone)
                    ?.date
                    ?.let { it < today } == true
        } while (pastDue && skipped.size < MAX_SKIPS)
        if (skipped.isEmpty()) return
        coordinator.change(UndoKind.SKIP) {
            setFields(
                EntityRef(EntityType.TASK, id.value),
                skipped.map { (day, value) -> Fields.postpone(day) to FieldValues.postponement(value) }.toMap(),
            )
        }
    }

    /** Moves the open occurrence of the repeating task [id] at [now] to [date] (ADR-0040). */
    public suspend fun postponeTo(
        id: TaskId,
        date: LocalDate,
        now: Instant,
        zone: TimeZone,
    ) {
        openOccurrence(id, now, zone)?.let { postpone(id, it, Postponement.To(date)) }
    }

    private fun openOccurrence(
        id: TaskId,
        now: Instant,
        zone: TimeZone,
    ): LocalDate? {
        val view = coordinator.view.value
        val task = view.tasks[id] ?: return null
        return Scheduler.schedule(task, view.completions, now, zone).occurrence
    }

    private companion object {
        /** Ends the loop after a very long break (ADR-0043). */
        const val MAX_SKIPS = 1000
    }

    /** Undoes a completion, for example a tap by mistake. */
    public suspend fun revoke(completion: CompletionId): Unit = coordinator.change { revoke(completion) }
}
