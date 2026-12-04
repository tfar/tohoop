package io.github.tfar.tohoop.feature.tasks

import io.github.tfar.tohoop.core.data.TaskDraft
import io.github.tfar.tohoop.core.model.Completion
import io.github.tfar.tohoop.core.model.ListId
import io.github.tfar.tohoop.core.model.ListKind
import io.github.tfar.tohoop.core.model.MoveTarget
import io.github.tfar.tohoop.core.model.NotificationSettings
import io.github.tfar.tohoop.core.model.PersonLabel
import io.github.tfar.tohoop.core.model.QuickAdd
import io.github.tfar.tohoop.core.model.QuickAddResult
import io.github.tfar.tohoop.core.model.Recurrence
import io.github.tfar.tohoop.core.model.SortMode
import io.github.tfar.tohoop.core.model.SubTasks
import io.github.tfar.tohoop.core.model.TagKind
import io.github.tfar.tohoop.core.model.Task
import io.github.tfar.tohoop.core.model.TaskList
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
    private val recentTargets: List<ListId>,
    private val now: Instant,
    private val timeZone: TimeZone,
    private val me: UserId,
) {
    private val list: TaskList? = view.lists[listId]
    private val tagNames = view.tags.mapValues { it.value.name }
    private val today = now.toLocalDateTime(timeZone).date
    private val rows = TaskRowMapper(view, listId, now, timeZone, me, local.thumbnails)
    private val activity = TaskActivityMapper(view, timeZone, today)

    fun build(): ListDetailUiState {
        val list = list ?: return ListDetailUiState(missing = true)
        val flat = flatOverride ?: list.showFlat
        val inScope = if (flat) subtreeOf(view, listId) else setOf(listId)
        val scopeTasks = view.tasks.values.filter { it.listId in inScope }
        val filtered = scopeTasks.filter { task -> local.tagFilter == null || local.tagFilter in task.tags }
        val allDone = filtered.filter { it.done && it.recurrence == null }
        val allOpen = filtered - allDone.toSet()
        val modes = if (list.kind == ListKind.SHOPPING) OFFERED_SORT_MODES + SortMode.SECTION else OFFERED_SORT_MODES
        val mode = list.defaultSort.takeIf { it in modes } ?: SortMode.MANUAL
        val sections =
            TaskSections(
                rows,
                tagNames,
                local.collapsed,
                local.lingering,
                resting = { isResting(it, rows.completions(it.id), rows.schedule(it), today, timeZone) },
                schedule = rows::schedule,
            ).build(scopeTasks, local.tagFilter, list.hideDone, mode, list.sortReversed)
        return ListDetailUiState(
            openTotal =
                scopeTasks
                    .filter { !it.done && it.price != null }
                    .takeIf { list.kind == ListKind.SHOPPING && it.isNotEmpty() }
                    ?.sumOf { checkNotNull(it.price) { "filtered above" } },
            header = ListHeader(list.id, list.name, list.emoji, list.color, list.kind),
            today = today,
            subLists = if (flat) emptyList() else subLists(),
            sections = sections.sections,
            flat = flat,
            sharedFlat = list.showFlat,
            sortMode = mode,
            sortModes = modes,
            sortReversed = list.sortReversed,
            filterTags =
                scopeTasks
                    .flatMap {
                        it.tags
                    }.distinct()
                    .mapNotNull { view.tags[it]?.let(rows::chip) }
                    .sortedBy { it.name.lowercase() },
            tagFilter = local.tagFilter,
            doneCount = allDone.size,
            hideDone = list.hideDone,
            hiddenCount = sections.hidden,
            newTaskTitle = local.newTaskTitle,
            suggestions = suggestions(view, list, local.newTaskTitle, allOpen),
            quickAdd = quickAdd(list, local, today).takeIf { it.found.isNotEmpty() },
            editor = editor(),
            notifications = notificationDialog(view, list, local, me),
            move = move(),
            celebration = local.celebration,
            openFile = local.openFile,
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

    private fun editor(): TaskEditor? {
        val task = local.editing?.let { view.tasks[it] } ?: return null
        val tags =
            view.tags.values
                .sortedWith(compareBy({ it.kind != TagKind.SHOP }, { it.name.lowercase() }))
                .map { TagChoice(rows.chip(it), it.id in task.tags) }
        val draft = local.editorDraft ?: TaskDraft(task.title, task.notes, task.quantity)
        val recurrence = local.recurrenceDraft ?: task.recurrence.toDraft()
        return TaskEditor(
            task.id,
            draft,
            tags,
            local.newTagName,
            local.newTagKind,
            recurrence,
            rows.history(task),
            activity.details(task.id),
            activity.changes(task.id),
            subTasks =
                if (task.parentId != null) {
                    null
                } else {
                    SubTasks.childrenOf(task.id, view.tasks.values).map { SubTaskLine(it.id, it.title, it.done) }
                },
            newSubTaskTitle = local.newSubTaskTitle,
            parentTitle = task.parentId?.let { view.tasks[it]?.title },
            attachments = task.attachments.map { AttachmentUi(it, local.thumbnails[it.id]) },
            attachmentNotice = local.attachmentNotice,
            stats = rows.stats(task),
            canPostpone = task.recurrence != null,
            canSetDue = task.recurrence == null,
            due = task.due,
            household =
                HouseholdUi(
                    reminder = view.reminders[me]?.get(task.id),
                    section = task.section,
                    shopping = view.lists[task.listId]?.kind == ListKind.SHOPPING,
                    effort = task.effort,
                    price = task.price,
                    rotation = task.rotation,
                    timeLog =
                        task.timeLog.reversed().map {
                            TimeEntryUi(it, PersonLabel.of(it.user, view.users[it.user]))
                        },
                    people =
                        view.users.keys
                            .map {
                                PersonLabel.of(
                                    it,
                                    view.users[it],
                                )
                            }.sortedBy { it.text.lowercase() },
                ),
        )
    }

    /** The members of the folder, by name: the people a rotation can include (ADR-0048). */
    private fun members(): List<PersonLabel> =
        view.users.keys
            .map { PersonLabel.of(it, view.users[it]) }
            .sortedBy { it.text.lowercase() }

    /** "Move to…" for a task: all lists in tree order; the task's list is the current place. */
    private fun move(): TaskMove? {
        val task = local.moving?.let { view.tasks[it] } ?: return null
        val targets = mutableListOf<MoveTarget>()

        fun visit(
            parent: ListId?,
            depth: Int,
        ) {
            view.lists.values
                .filter { it.parentId == parent }
                .sortedWith(compareBy({ it.sortKey }, { it.name.lowercase() }))
                .forEach {
                    // A sub-task may move to its own list: it becomes a top-level task there.
                    val current = it.id == task.listId && task.parentId == null
                    targets += MoveTarget(it.id, it.name, it.emoji, it.color, depth, current)
                    visit(it.id, depth + 1)
                }
        }
        visit(null, 0)
        return TaskMove(task.id, task.title, targets, recentTargets)
    }
}

/** The editor form of a stored recurrence. */
internal fun Recurrence?.toDraft(): RecurrenceDraft =
    when (this) {
        null -> {
            RecurrenceDraft()
        }

        is Recurrence.Floating -> {
            interval(RepeatKind.AFTER_DONE, days, months)
        }

        is Recurrence.EveryNDays -> {
            interval(RepeatKind.EVERY_N_DAYS, days, months).copy(anchor = anchor)
        }

        is Recurrence.Weekdays -> {
            RecurrenceDraft(
                RepeatKind.WEEKDAYS,
                weekdays = days,
                weeks = weeks.toString(),
                anchor = anchor,
            )
        }
    }

/** An interval in the largest unit that fits: months, whole weeks, else days (ADR-0042). */
private fun interval(
    kind: RepeatKind,
    days: Int,
    months: Int,
): RecurrenceDraft =
    when {
        months > 0 -> RecurrenceDraft(kind, months.toString(), unit = IntervalUnit.MONTHS)
        days % DAYS_PER_WEEK == 0 -> RecurrenceDraft(kind, (days / DAYS_PER_WEEK).toString(), unit = IntervalUnit.WEEKS)
        else -> RecurrenceDraft(kind, days.toString())
    }

private const val DAYS_PER_WEEK = 7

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

/**
 * The typed title in the quick add syntax; quantities only in shopping lists (ADR-0030), due
 * dates from [today] on (ADR-0041).
 */
internal fun quickAdd(
    list: TaskList,
    local: LocalState,
    today: LocalDate,
): QuickAddResult =
    QuickAdd.parse(
        local.newTaskTitle,
        quantities = list.kind == ListKind.SHOPPING,
        ignore = local.quickAddIgnored,
        today = today,
    )
