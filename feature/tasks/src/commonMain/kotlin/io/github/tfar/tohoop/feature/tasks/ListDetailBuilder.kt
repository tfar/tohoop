package io.github.tfar.tohoop.feature.tasks

import io.github.tfar.tohoop.core.data.TaskDraft
import io.github.tfar.tohoop.core.model.Completion
import io.github.tfar.tohoop.core.model.ListId
import io.github.tfar.tohoop.core.model.NotificationSettings
import io.github.tfar.tohoop.core.model.PersonLabel
import io.github.tfar.tohoop.core.model.Recurrence
import io.github.tfar.tohoop.core.model.Scheduler
import io.github.tfar.tohoop.core.model.SortMode
import io.github.tfar.tohoop.core.model.Tag
import io.github.tfar.tohoop.core.model.TagKind
import io.github.tfar.tohoop.core.model.Task
import io.github.tfar.tohoop.core.model.TaskList
import io.github.tfar.tohoop.core.model.TaskOrdering
import io.github.tfar.tohoop.core.model.TaskSchedule
import io.github.tfar.tohoop.core.model.TitleSuggestions
import io.github.tfar.tohoop.core.model.UserId
import io.github.tfar.tohoop.core.sync.RepositoryView
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

/** Builds [ListDetailUiState] from the repository view. Pure, so tests can call it directly. */
internal class ListDetailBuilder(
    private val view: RepositoryView,
    private val listId: ListId,
    private val flatOverride: Boolean?,
    private val local: LocalState,
    private val now: Instant,
    private val timeZone: TimeZone,
    private val me: UserId,
) {
    private val list: TaskList? = view.lists[listId]
    private val tagNames = view.tags.mapValues { it.value.name }
    private val today = now.toLocalDateTime(timeZone).date
    private val completionsByTask = view.completions.groupBy { it.taskId }
    private val activity = TaskActivityMapper(view, timeZone, today)

    fun build(): ListDetailUiState {
        val list = list ?: return ListDetailUiState(missing = true)
        val flat = flatOverride ?: list.showFlat
        val inScope = if (flat) subtreeOf(view, listId) else setOf(listId)
        val scopeTasks = view.tasks.values.filter { it.listId in inScope }
        val filtered = scopeTasks.filter { task -> local.tagFilter == null || local.tagFilter in task.tags }
        val (allDone, allOpen) = filtered.partition { it.done && it.recurrence == null }
        // ADR-0021: with hideDone, done items leave the list, and a repeating task waits for its due date.
        val done = if (list.hideDone) emptyList() else allDone
        val open =
            if (list.hideDone) {
                allOpen.filterNot { isResting(it, completionsByTask[it.id].orEmpty(), schedule(it), today, timeZone) }
            } else {
                allOpen
            }
        val hidden = (allDone.size - done.size) + (allOpen.size - open.size)
        val mode = list.defaultSort.takeIf { it in OFFERED_SORT_MODES } ?: SortMode.MANUAL
        return ListDetailUiState(
            header = ListHeader(list.id, list.name, list.emoji, list.color, list.kind),
            subLists = if (flat) emptyList() else subLists(),
            sections = openSections(open, mode) + listOfNotNull(doneSection(done)),
            flat = flat,
            sharedFlat = list.showFlat,
            sortMode = mode,
            filterTags =
                scopeTasks
                    .flatMap {
                        it.tags
                    }.distinct()
                    .mapNotNull { view.tags[it]?.toChip() }
                    .sortedBy { it.name.lowercase() },
            tagFilter = local.tagFilter,
            doneCount = allDone.size,
            hideDone = list.hideDone,
            hiddenCount = hidden,
            newTaskTitle = local.newTaskTitle,
            suggestions = suggestions(view, list, local.newTaskTitle, allOpen),
            editor = editor(),
            notifications = notificationDialog(view, list, local, me),
        )
    }

    private fun subLists(): List<SubListRow> {
        val open =
            view.tasks.values
                .filter { !it.done }
                .groupingBy { it.listId }
                .eachCount()
        return view.lists.values
            .filter { it.parentId == listId }
            .sortedWith(compareBy({ it.sortKey }, { it.name.lowercase() }))
            .map { SubListRow(it.id, it.name, it.emoji, it.color, open[it.id] ?: 0) }
    }

    private fun openSections(
        open: List<Task>,
        mode: SortMode,
    ): List<TaskSection> {
        val schedules = open.filter { it.recurrence != null }.associate { it.id to schedule(it) }
        val sorted = TaskOrdering.sort(open, mode, schedules, tagNames)
        if (mode !=
            SortMode.TAG
        ) {
            return listOf(
                TaskSection(SectionTitle.None, sorted.map { it.toRow() }),
            ).filter { it.tasks.isNotEmpty() }
        }
        // Group by the first tag name, the same key the sort uses. Untagged tasks go last.
        return sorted
            .groupBy { task -> task.tags.mapNotNull { tagNames[it] }.minWithOrNull(String.CASE_INSENSITIVE_ORDER) }
            // The section header already names the tag, so rows leave it out.
            .map { (name, tasks) ->
                val rows =
                    tasks.map { task ->
                        task.toRow().let { row ->
                            row.copy(
                                tags =
                                    row.tags.filterNot {
                                        it.name ==
                                            name
                                    },
                            )
                        }
                    }
                TaskSection(name?.let { SectionTitle.Tag(it) } ?: SectionTitle.NoTag, rows)
            }
    }

    private fun doneSection(done: List<Task>): TaskSection? =
        done
            .sortedWith(compareBy({ it.title.lowercase() }, { it.id.value }))
            .takeIf { it.isNotEmpty() }
            ?.let { TaskSection(SectionTitle.Done, it.map { task -> task.toRow() }) }

    private fun editor(): TaskEditor? {
        val task = local.editing?.let { view.tasks[it] } ?: return null
        val tags =
            view.tags.values
                .sortedWith(compareBy({ it.kind != TagKind.SHOP }, { it.name.lowercase() }))
                .map { TagChoice(it.toChip(), it.id in task.tags) }
        val draft = local.editorDraft ?: TaskDraft(task.title, task.notes, task.quantity)
        val recurrence = local.recurrenceDraft ?: task.recurrence.toDraft()
        return TaskEditor(
            task.id,
            draft,
            tags,
            local.newTagName,
            local.newTagKind,
            recurrence,
            history(task),
            activity.details(task.id),
            activity.changes(task.id),
        )
    }

    private fun schedule(task: Task): TaskSchedule =
        Scheduler.schedule(task, completionsByTask[task.id].orEmpty(), now, timeZone)

    private fun scheduleInfo(task: Task): ScheduleInfo? {
        val due = schedule(task).due ?: return null
        val last = completionsByTask[task.id]?.maxByOrNull { it.at }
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
    private fun history(task: Task): List<HistoryEntry> {
        val newestFirst =
            completionsByTask[task.id].orEmpty().sortedWith(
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

    private fun Task.toRow() =
        TaskRow(
            id = id,
            title = title,
            quantity = quantity,
            done = done,
            tags = tags.mapNotNull { view.tags[it]?.toChip() }.sortedBy { it.name.lowercase() },
            listName = view.lists[listId]?.takeIf { listId != this@ListDetailBuilder.listId }?.name,
            schedule = recurrence?.let { scheduleInfo(this) },
            doneStamp = if (done && recurrence == null) activity.doneStamp(id) else null,
        )

    private fun Tag.toChip() = TagChip(id, name, kind)

    private companion object {
        const val HISTORY_SIZE = 10
    }
}

/** The editor form of a stored recurrence. */
internal fun Recurrence?.toDraft(): RecurrenceDraft =
    when (this) {
        null -> RecurrenceDraft()
        is Recurrence.Floating -> RecurrenceDraft(RepeatKind.AFTER_DONE, days.toString())
        is Recurrence.EveryNDays -> RecurrenceDraft(RepeatKind.EVERY_N_DAYS, days.toString())
        is Recurrence.Weekdays -> RecurrenceDraft(RepeatKind.WEEKDAYS, weekdays = days)
    }

/** The list [root] and all lists below it. */
internal fun subtreeOf(
    view: RepositoryView,
    root: ListId,
): Set<ListId> {
    val result = mutableSetOf(root)
    var grew = true
    while (grew) {
        grew =
            view.lists.values
                .filter { it.parentId in result && it.id !in result }
                .map { result.add(it.id) }
                .any { it }
    }
    return result
}

/** The notification dialog for [list], or null if it is closed (ADR-0013). */
internal fun notificationDialog(
    view: RepositoryView,
    list: TaskList,
    local: LocalState,
    me: UserId,
): NotificationDialog? {
    if (!local.notificationsOpen) return null
    val settings = view.notificationSettings[me] ?: NotificationSettings()
    return NotificationDialog(list.notify, settings.listOverrides[list.id], settings.summaryTime)
}

/** A repeating task that was done and is not due yet. Hidden with hideDone (ADR-0021). */
internal fun isResting(
    task: Task,
    completions: List<Completion>,
    schedule: TaskSchedule,
    today: LocalDate,
    timeZone: TimeZone,
): Boolean {
    val due = schedule.due?.toLocalDateTime(timeZone)?.date
    return task.recurrence != null && completions.isNotEmpty() && due != null && today.daysUntil(due) > 0
}

/** Earlier titles from lists of the same kind, without the open tasks (input suggestions). */
internal fun suggestions(
    view: RepositoryView,
    list: TaskList,
    input: String,
    open: List<Task>,
): List<String> =
    TitleSuggestions.suggest(
        input,
        view.pastTitles,
        lists =
            view.lists.values
                .filter { it.kind == list.kind }
                .mapTo(mutableSetOf()) { it.id },
        exclude = open.mapTo(mutableSetOf()) { it.title },
    )
