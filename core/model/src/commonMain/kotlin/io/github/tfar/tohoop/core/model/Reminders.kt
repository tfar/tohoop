package io.github.tfar.tohoop.core.model

import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

/** A personal reminder of one task (ADR-0044). */
public sealed interface Reminder {
    /** At [time] on the task's due date: each occurrence of a repeating task, or a one-time due date. */
    public data class OnDueDate(
        val time: LocalTime,
    ) : Reminder

    /** Once at [at], local time, for a task without a due date. */
    public data class Once(
        val at: LocalDateTime,
    ) : Reminder
}

/** When a reminder fires: the task, the moment, and a key that names this occurrence. */
public data class ReminderAlert(
    val task: TaskId,
    val at: Instant,
    /** "taskId@instant": a device shows each key once (ADR-0044 rule 4). */
    val key: String,
)

/** The reminders of one person (ADR-0044). Pure. */
public object Reminders {
    /**
     * The next alert of each reminder of an open task. A reminder on the due date of an overdue
     * occurrence keeps its past moment, so a device that has not shown it yet shows it now.
     */
    public fun alerts(
        reminders: Map<TaskId, Reminder>,
        tasks: Map<TaskId, Task>,
        completions: Collection<Completion>,
        now: Instant,
        zone: TimeZone,
    ): List<ReminderAlert> =
        reminders
            .mapNotNull { (id, reminder) ->
                val task = tasks[id]?.takeIf { it.recurrence != null || !it.done } ?: return@mapNotNull null
                val at =
                    when (reminder) {
                        is Reminder.Once -> {
                            reminder.at.toInstant(zone)
                        }

                        is Reminder.OnDueDate -> {
                            val due = Scheduler.schedule(task, completions, now, zone).due ?: return@mapNotNull null
                            due
                                .toLocalDateTime(zone)
                                .date
                                .atTime(reminder.time)
                                .toInstant(zone)
                        }
                    }
                ReminderAlert(id, at, "${id.value}@$at")
            }.sortedBy { it.at }
}
