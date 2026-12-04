package io.github.tfar.tohoop.core.data

import io.github.tfar.tohoop.core.model.SubTasks
import io.github.tfar.tohoop.core.model.TaskId
import io.github.tfar.tohoop.core.model.TimeEntry
import io.github.tfar.tohoop.core.model.UserId
import io.github.tfar.tohoop.core.sync.EntityRef
import io.github.tfar.tohoop.core.sync.EntityType
import io.github.tfar.tohoop.core.sync.FieldValues
import io.github.tfar.tohoop.core.sync.Fields
import io.github.tfar.tohoop.core.sync.Replica
import io.github.tfar.tohoop.core.sync.TimeEntryCodec
import io.github.tfar.tohoop.core.sync.materialize
import kotlin.time.Instant

/**
 * The chore time tracker (ADR-0053): start, pause, finish and fix timed stretches. Each person
 * has at most one running stretch; starting another stops the first.
 */
public class TimeCommands internal constructor(
    private val coordinator: SyncCoordinator,
    private val ids: IdGenerator,
    private val me: UserId,
) {
    /** Starts or resumes my timer on [task] at [now]. A timer running on another task stops first. */
    public suspend fun start(
        task: TaskId,
        now: Instant,
    ): Unit =
        coordinator.change {
            stopMine(now)
            val entry = TimeEntry(ids.next(), me, now, null)
            addToSet(ref(task), Fields.TIME_LOG, TimeEntryCodec.encode(entry))
        }

    /** Pauses my timer: the running stretch ends at [now]; Resume starts a new one. */
    public suspend fun pause(now: Instant): Unit = coordinator.change { stopMine(now) }

    /**
     * Finishes [task]: my timer stops and the task is done, as its check does — a completion for a
     * repeating task, "done" for a one-time task. One change, one undo.
     */
    public suspend fun finish(
        task: TaskId,
        now: Instant,
    ): Unit =
        coordinator.change(UndoKind.DONE) {
            stopMine(now)
            val tasks = state.materialize().tasks
            if (tasks[task]?.recurrence != null) {
                complete(task, now)
                // The sub-tasks of a repeating task are a checklist: they reset (ADR-0022).
                SubTasks.childrenOf(task, tasks.values).filter { it.done }.forEach { child ->
                    setFields(ref(child.id), mapOf(Fields.DONE to FieldValues.bool(false)))
                }
            } else {
                setFields(ref(task), mapOf(Fields.DONE to FieldValues.bool(true)))
            }
        }

    /** Fixes a stretch, for example one that someone forgot to stop (ADR-0053 rule 2). */
    public suspend fun fix(
        task: TaskId,
        entry: TimeEntry,
        start: Instant,
        end: Instant?,
    ): Unit =
        coordinator.change {
            removeFromSet(ref(task), Fields.TIME_LOG, entry.element)
            addToSet(ref(task), Fields.TIME_LOG, TimeEntryCodec.encode(entry.copy(start = start, end = end)))
        }

    public suspend fun delete(
        task: TaskId,
        entry: TimeEntry,
    ): Unit = coordinator.change { removeFromSet(ref(task), Fields.TIME_LOG, entry.element) }

    /** "Compare time" for the household: on every list, as the pause of ADR-0047. */
    public suspend fun setCompareTime(on: Boolean): Unit =
        coordinator.change {
            state.materialize().lists.keys.forEach {
                setFields(EntityRef(EntityType.LIST, it.value), mapOf(Fields.COMPARE_TIME to FieldValues.bool(on)))
            }
        }

    /** My "you're behind" reminder in the summary (ADR-0053 rule 5). */
    public suspend fun setBehindReminder(on: Boolean): Unit =
        coordinator.change {
            setFields(
                EntityRef(EntityType.USER, me.value),
                mapOf(Fields.BEHIND_REMINDER to FieldValues.string(if (on) null else "off")),
            )
        }

    /** Ends my running stretch, wherever it runs. */
    private fun Replica.stopMine(now: Instant) {
        state.materialize().tasks.values.forEach { task ->
            task.timeLog.filter { it.user == me && it.end == null }.forEach { running ->
                removeFromSet(ref(task.id), Fields.TIME_LOG, running.element)
                addToSet(
                    ref(task.id),
                    Fields.TIME_LOG,
                    TimeEntryCodec.encode(running.copy(end = maxOf(now, running.start))),
                )
            }
        }
    }

    private fun ref(task: TaskId) = EntityRef(EntityType.TASK, task.value)
}
