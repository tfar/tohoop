package io.github.tfar.tohoop.feature.tasks

import io.github.tfar.tohoop.core.model.Completion
import io.github.tfar.tohoop.core.model.ListId
import io.github.tfar.tohoop.core.model.PersonLabel
import io.github.tfar.tohoop.core.model.Scheduler
import io.github.tfar.tohoop.core.model.Tag
import io.github.tfar.tohoop.core.model.Task
import io.github.tfar.tohoop.core.model.TaskId
import io.github.tfar.tohoop.core.model.TaskSchedule
import io.github.tfar.tohoop.core.model.UserId
import io.github.tfar.tohoop.core.sync.RepositoryView
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

/** Maps tasks of [listId] to rows: schedule, done stamp, tags and completion history. Pure. */
internal class TaskRowMapper(
    private val view: RepositoryView,
    private val listId: ListId,
    private val now: Instant,
    private val timeZone: TimeZone,
    private val me: UserId,
) {
    private val today = now.toLocalDateTime(timeZone).date
    private val completionsByTask = view.completions.groupBy { it.taskId }
    private val activity = TaskActivityMapper(view, timeZone, today)

    fun completions(task: TaskId): List<Completion> = completionsByTask[task].orEmpty()

    fun schedule(task: Task): TaskSchedule = Scheduler.schedule(task, completions(task.id), now, timeZone)

    private fun scheduleInfo(task: Task): ScheduleInfo? {
        val due = schedule(task).due ?: return null
        val last = completions(task.id).maxByOrNull { it.at }
        return ScheduleInfo(
            dueInDays = today.daysUntil(due.toLocalDateTime(timeZone).date),
            lastDoneDaysAgo =
                last?.let {
                    it.at
                        .toLocalDateTime(timeZone)
                        .date
                        .daysUntil(today)
                },
            lastDoneBy = last?.let { person(it.userId) },
        )
    }

    /** The newest completions first. Only the newest can be undone, and only by its author. */
    fun history(task: Task): List<HistoryEntry> {
        val newestFirst =
            completions(task.id).sortedWith(
                compareByDescending<Completion> {
                    it.at
                }.thenBy { it.id.value },
            )
        return newestFirst.take(HISTORY_SIZE).mapIndexed { index, completion ->
            HistoryEntry(
                id = completion.id,
                by = person(completion.userId),
                daysAgo =
                    completion.at
                        .toLocalDateTime(timeZone)
                        .date
                        .daysUntil(today),
                canUndo = index == 0 && completion.userId == me,
            )
        }
    }

    private fun person(user: UserId): PersonLabel = PersonLabel.of(user, view.users[user])

    fun row(task: Task): TaskRow =
        with(task) {
            TaskRow(
                id = id,
                title = title,
                quantity = quantity,
                done = done,
                tags = tags.mapNotNull { view.tags[it]?.let(::chip) }.sortedBy { it.name.lowercase() },
                listName = view.lists[listId]?.takeIf { listId != this@TaskRowMapper.listId }?.name,
                schedule = recurrence?.let { scheduleInfo(this) },
                doneStamp = if (done && recurrence == null) activity.doneStamp(id) else null,
                parentId = parentId,
                attachmentCount = attachments.size,
            )
        }

    fun chip(tag: Tag): TagChip = TagChip(tag.id, tag.name, tag.kind)

    private companion object {
        const val HISTORY_SIZE = 10
    }
}
