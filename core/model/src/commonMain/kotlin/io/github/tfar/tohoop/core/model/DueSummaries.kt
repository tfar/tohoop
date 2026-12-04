package io.github.tfar.tohoop.core.model

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

/** A task in the daily summary. [overdueDays] is 0 when the task is due today. */
public data class DueTask(
    val id: TaskId,
    val title: String,
    val listName: String,
    val overdueDays: Int,
)

/** The daily summary of one user for one local date (ADR-0013). */
public data class DueSummary(
    val date: LocalDate,
    val tasks: List<DueTask>,
    /** "You're behind this week": less than 70 % of an even share of tracked time (ADR-0053 rule 5). */
    val behind: Boolean = false,
)

/** Builds the daily summary and its timing (ADR-0013). Pure: callers pass time and data. */
public object DueSummaries {
    /**
     * Repeating tasks and dated one-time tasks (ADR-0041) that are due today or overdue, in
     * lists where notifications are on for this user: the user's override, else the list's
     * shared setting. Most overdue first.
     */
    public fun build(
        lists: Map<ListId, TaskList>,
        tasks: Collection<Task>,
        completions: Collection<Completion>,
        settings: NotificationSettings,
        now: Instant,
        timeZone: TimeZone,
        /** The user, for the "behind" line; null leaves it out. */
        me: UserId? = null,
    ): DueSummary {
        val today = now.toLocalDateTime(timeZone).date
        val byTask = completions.groupBy { it.taskId }
        val due =
            tasks
                .filter { it.recurrence != null || it.due != null }
                .mapNotNull { task ->
                    val list = lists[task.listId] ?: return@mapNotNull null
                    if (!(settings.listOverrides[list.id] ?: list.notify)) return@mapNotNull null
                    val dueAt =
                        Scheduler.schedule(task, byTask[task.id].orEmpty(), now, timeZone).due ?: return@mapNotNull null
                    val overdue = dueAt.toLocalDateTime(timeZone).date.daysUntil(today)
                    if (overdue < 0) null else DueTask(task.id, task.title, list.name, overdue)
                }.sortedWith(compareByDescending<DueTask> { it.overdueDays }.thenBy { it.title.lowercase() })
        val behind =
            me != null &&
                settings.behindReminder &&
                lists.values.any { it.compareTime } &&
                TimeTracking.behind(tasks, me, now, timeZone)
        return DueSummary(today, due, behind)
    }

    /** True if the summary should be visible now: time reached, tasks due, not dismissed today. */
    public fun shouldShow(
        summary: DueSummary,
        settings: NotificationSettings,
        now: Instant,
        timeZone: TimeZone,
    ): Boolean {
        val local = now.toLocalDateTime(timeZone)
        val dismissed = settings.summaryDismissedOn?.let { it >= summary.date } == true
        return (summary.tasks.isNotEmpty() || summary.behind) && !dismissed && local.time >= settings.summaryTime
    }

    /** The next moment the summary time is reached, after [now]. Handles daylight saving changes. */
    public fun nextTrigger(
        settings: NotificationSettings,
        now: Instant,
        timeZone: TimeZone,
    ): Instant {
        val today = now.toLocalDateTime(timeZone).date
        val todayAt = today.atTime(settings.summaryTime).toInstant(timeZone)
        return if (todayAt >
            now
        ) {
            todayAt
        } else {
            today.plus(1, DateTimeUnit.DAY).atTime(settings.summaryTime).toInstant(timeZone)
        }
    }
}
