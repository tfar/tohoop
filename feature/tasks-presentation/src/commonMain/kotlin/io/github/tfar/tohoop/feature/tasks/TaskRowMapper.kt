package io.github.tfar.tohoop.feature.tasks

import io.github.tfar.tohoop.core.model.AttachmentId
import io.github.tfar.tohoop.core.model.Completion
import io.github.tfar.tohoop.core.model.ListId
import io.github.tfar.tohoop.core.model.PersonLabel
import io.github.tfar.tohoop.core.model.Scheduler
import io.github.tfar.tohoop.core.model.StatsInput
import io.github.tfar.tohoop.core.model.Tag
import io.github.tfar.tohoop.core.model.Task
import io.github.tfar.tohoop.core.model.TaskHistory
import io.github.tfar.tohoop.core.model.TaskId
import io.github.tfar.tohoop.core.model.TaskSchedule
import io.github.tfar.tohoop.core.model.TimeTracking
import io.github.tfar.tohoop.core.model.Turns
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
    /** Loaded thumbnails, for the photo of a row (ADR-0052). */
    private val thumbnails: Map<AttachmentId, Thumbnail> = emptyMap(),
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
                streak = if (recurrence != null) streak(this) else 0,
                dueInDays = due?.takeIf { recurrence == null && !done }?.let { today.daysUntil(it) },
                dueFill = recurrence?.let { fill(this) },
                turn = Turns.of(this, completions(id), now, timeZone)?.let(::person),
                effort = effort,
                price = price,
                photo = attachments.firstOrNull { it.hasThumbnail }?.let { thumbnails[it.id] },
                timeable = !done && TimeTracking.canTime(this, view.lists),
                timing = timeLog.any { it.user == me && it.end == null },
            )
        }

    /** 0 just after a completion, 1 from the due moment on (ADR-0046). */
    private fun fill(task: Task): Float? = schedule(task).overdueRatio?.let { (1 + it).toFloat().coerceIn(0f, 1f) }

    /** The current on-time streak of a repeating task (ADR-0038 rule 2). */
    private fun streak(task: Task): Int =
        TaskHistory.streak(TaskHistory.occurrences(task, completions(task.id), timeZone), timeZone).current

    /** Statistics of a repeating task, with people named; null for a one-time task (ADR-0038). */
    fun stats(task: Task): TaskStatsUi? =
        TaskHistory
            .stats(
                task,
                StatsInput(
                    completions(task.id),
                    view.folded.filter {
                        it.taskId == task.id
                    },
                ),
                today,
                timeZone,
            )?.let {
                TaskStatsUi(
                    total = it.total,
                    currentStreak = it.streak.current,
                    bestStreak = it.streak.best,
                    recentOnTime = it.recentOnTime,
                    recentDue = it.recentDue,
                    averageDays = it.averageDays,
                    plannedDays = it.plannedDays,
                    people =
                        it.byUser
                            .map { (user, count) -> PersonCount(person(user), count) }
                            .sortedWith(
                                compareByDescending<PersonCount> { c ->
                                    c.count
                                }.thenBy { c -> c.person.text.lowercase() },
                            ),
                    heatMap = it.heatMap,
                )
            }

    fun chip(tag: Tag): TagChip = TagChip(tag.id, tag.name, tag.kind)

    private companion object {
        const val HISTORY_SIZE = 10
    }
}
