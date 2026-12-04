package io.github.tfar.tohoop.feature.tasks

import io.github.tfar.tohoop.core.model.GrocerySection
import io.github.tfar.tohoop.core.model.SortMode
import io.github.tfar.tohoop.core.model.SubTasks
import io.github.tfar.tohoop.core.model.TagId
import io.github.tfar.tohoop.core.model.Task
import io.github.tfar.tohoop.core.model.TaskId
import io.github.tfar.tohoop.core.model.TaskOrdering
import io.github.tfar.tohoop.core.model.TaskSchedule

/** The task sections of a list, with sub-tasks under their parent (ADR-0021, ADR-0022). Pure. */
internal class TaskSections(
    private val rows: TaskRowMapper,
    private val tagNames: Map<TagId, String>,
    private val collapsed: Set<TaskId>,
    /** Just checked: they stay in place for a moment, so the check is seen (ADR-0023). */
    private val lingering: Set<TaskId>,
    /** A repeating task that waits for its due date (ADR-0021). */
    private val resting: (Task) -> Boolean,
    private val schedule: (Task) -> TaskSchedule,
) {
    data class Result(
        val sections: List<TaskSection>,
        /** Tasks that "hide done" hides, sub-tasks included. */
        val hidden: Int,
    )

    /** [scope]: the tasks of the list (and its sub-lists in the flat view). */
    fun build(
        scope: List<Task>,
        filter: TagId?,
        hideDone: Boolean,
        mode: SortMode,
        /** The order runs the other way inside each section; sections stay in place (ADR-0039). */
        reversed: Boolean = false,
    ): Result {
        val order = Order(mode, reversed)
        return if (filter == null) tree(scope, hideDone, order) else filtered(scope, filter, hideDone, order)
    }

    /** The sort mode and its direction. */
    private data class Order(
        val mode: SortMode,
        val reversed: Boolean,
    )

    /** Top-level tasks in sections; each followed by its sub-tasks in manual order. */
    private fun tree(
        scope: List<Task>,
        hideDone: Boolean,
        order: Order,
    ): Result {
        val byId = scope.associateBy { it.id }
        val children =
            scope
                .filter { it.parentId in byId }
                .groupBy { requireNotNull(it.parentId) }
                .mapValues { (parent, _) -> SubTasks.childrenOf(parent, scope) }
        val tops = scope.filter { it.parentId !in byId }
        val (doneTops, openTops) = tops.partition { it.isDoneOnce() && it.id !in lingering }
        // A done parent stays visible while it has open sub-tasks (ADR-0022).
        val shownDone =
            if (hideDone) {
                doneTops.filter { top ->
                    children[top.id].orEmpty().any { !it.isDoneOnce() }
                }
            } else {
                doneTops
            }
        val shownOpen = if (hideDone) openTops.filterNot { resting(it) && it.id !in lingering } else openTops
        val expand = Expander(children, hideDone, scope)
        val sections =
            (openSections(shownOpen, order) + listOfNotNull(doneSection(shownDone)))
                .map { TaskSection(it.title, expand.rows(it.tasks)) }
                .filter { it.tasks.isNotEmpty() }
        return Result(sections, hidden = scope.size - expand.shown)
    }

    /** With a tag filter: matching tasks without hierarchy; sub-tasks name their parent. */
    private fun filtered(
        scope: List<Task>,
        filter: TagId,
        hideDone: Boolean,
        order: Order,
    ): Result {
        val byId = scope.associateBy { it.id }
        val matching = scope.filter { filter in it.tags }
        val (done, open) = matching.partition { it.isDoneOnce() && it.id !in lingering }
        val shownDone = if (hideDone) emptyList() else done
        val shownOpen = if (hideDone) open.filterNot { resting(it) && it.id !in lingering } else open

        fun TaskRow.withParent() = copy(parentTitle = parentId?.let(byId::get)?.title)
        val sections =
            (openSections(shownOpen, order) + listOfNotNull(doneSection(shownDone)))
                .map { s -> TaskSection(s.title, s.tasks.map { it.row.withParent() }) }
                .filter { it.tasks.isNotEmpty() }
        return Result(sections, hidden = matching.size - shownDone.size - shownOpen.size)
    }

    private fun openSections(
        open: List<Task>,
        order: Order,
    ): List<Section> {
        val mode = order.mode

        fun List<Task>.inOrder(): List<Task> = if (order.reversed) asReversed() else this
        // "Most overdue" includes one-time tasks with a due date (ADR-0041 rule 4).
        val schedules = open.filter { it.recurrence != null || it.due != null }.associate { it.id to schedule(it) }
        val sorted = TaskOrdering.sort(open, mode, schedules, tagNames)
        if (mode != SortMode.TAG) {
            return if (mode == SortMode.SECTION) {
                bySection(sorted) { it.inOrder() }
            } else {
                listOf(Section(SectionTitle.None, sorted.inOrder().map(::Entry)))
            }
        }
        // Group by the first tag name, the same key the sort uses. Untagged tasks go last.
        return sorted
            .groupBy { task -> task.tags.mapNotNull { tagNames[it] }.minWithOrNull(String.CASE_INSENSITIVE_ORDER) }
            .map { (name, tasks) ->
                // The section header already names the tag, so rows leave it out.
                Section(
                    name?.let { SectionTitle.Tag(it) } ?: SectionTitle.NoTag,
                    tasks.inOrder().map { Entry(it, name) },
                )
            }
    }

    /** Store sections in walking order (ADR-0045); items without one go under "Other". */
    private fun bySection(
        sorted: List<Task>,
        inOrder: (List<Task>) -> List<Task>,
    ): List<Section> =
        sorted
            .groupBy { it.section ?: GrocerySection.OTHER }
            .entries
            .sortedBy { it.key.ordinal }
            .map { (section, tasks) -> Section(SectionTitle.Grocery(section), inOrder(tasks).map(::Entry)) }

    private fun doneSection(done: List<Task>): Section? =
        done
            .sortedWith(compareBy({ it.title.lowercase() }, { it.id.value }))
            .takeIf { it.isNotEmpty() }
            ?.let { tasks -> Section(SectionTitle.Done, tasks.map(::Entry)) }

    /** A task in a section, before sub-tasks are added. [sectionTag] is left out of the row's tags. */
    private inner class Entry(
        val task: Task,
        val sectionTag: String? = null,
    ) {
        val row: TaskRow
            get() = rows.row(task).let { r -> r.copy(tags = r.tags.filterNot { it.name == sectionTag }) }
    }

    private data class Section(
        val title: SectionTitle,
        val tasks: List<Entry>,
    )

    /** Adds sub-task rows, progress, collapse state and the "make sub-task" target. */
    private inner class Expander(
        private val children: Map<TaskId, List<Task>>,
        private val hideDone: Boolean,
        private val scope: List<Task>,
    ) {
        /** Rows shown or folded away by collapse; the rest is hidden by "hide done". */
        var shown = 0
            private set

        fun rows(entries: List<Entry>): List<TaskRow> {
            var above: Task? = null
            return entries.flatMap { entry ->
                val task = entry.task
                val subs = children[task.id].orEmpty()
                val visibleSubs = subs.filter { !hideDone || !it.isDoneOnce() || it.id in lingering }
                shown += 1 + visibleSubs.size
                val target = above?.takeIf { SubTasks.canNest(task, it, scope) }?.id
                above = task
                // A parent hidden by a pending delete leaves its sub-task at top level here.
                val row =
                    entry.row.copy(
                        parentId = null,
                        subTasks =
                            subs.takeIf { it.isNotEmpty() }?.let { s ->
                                SubTaskProgress(s.count { it.isDoneOnce() }, s.size)
                            },
                        collapsed = task.id in collapsed,
                        nestTarget = target,
                    )
                listOf(row) + if (task.id in collapsed) emptyList() else visibleSubs.map(rows::row)
            }
        }
    }
}

private fun Task.isDoneOnce(): Boolean = done && recurrence == null
