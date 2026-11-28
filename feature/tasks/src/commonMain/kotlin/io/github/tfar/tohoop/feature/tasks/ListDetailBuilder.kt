package io.github.tfar.tohoop.feature.tasks

import io.github.tfar.tohoop.core.data.TaskDraft
import io.github.tfar.tohoop.core.model.ListId
import io.github.tfar.tohoop.core.model.SortMode
import io.github.tfar.tohoop.core.model.Tag
import io.github.tfar.tohoop.core.model.TagKind
import io.github.tfar.tohoop.core.model.Task
import io.github.tfar.tohoop.core.model.TaskList
import io.github.tfar.tohoop.core.model.TaskOrdering
import io.github.tfar.tohoop.core.sync.RepositoryView

/** Builds [ListDetailUiState] from the repository view. Pure, so tests can call it directly. */
internal class ListDetailBuilder(
    private val view: RepositoryView,
    private val listId: ListId,
    private val flatOverride: Boolean?,
    private val local: LocalState,
) {
    private val list: TaskList? = view.lists[listId]
    private val tagNames = view.tags.mapValues { it.value.name }

    fun build(): ListDetailUiState {
        val list = list ?: return ListDetailUiState(missing = true)
        val flat = flatOverride ?: list.showFlat
        val inScope = if (flat) subtreeOf(view, listId) else setOf(listId)
        val scopeTasks = view.tasks.values.filter { it.listId in inScope }
        val visible = scopeTasks.filter { task -> local.tagFilter == null || local.tagFilter in task.tags }
        val (done, open) = visible.partition { it.done && it.recurrence == null }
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
            doneCount = done.size,
            newTaskTitle = local.newTaskTitle,
            editor = editor(),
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
        val sorted = TaskOrdering.sort(open, mode, tagNames = tagNames)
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
        return TaskEditor(task.id, draft, tags, local.newTagName, local.newTagKind)
    }

    private fun Task.toRow() =
        TaskRow(
            id = id,
            title = title,
            quantity = quantity,
            done = done,
            tags = tags.mapNotNull { view.tags[it]?.toChip() }.sortedBy { it.name.lowercase() },
            listName = view.lists[listId]?.takeIf { listId != this@ListDetailBuilder.listId }?.name,
        )

    private fun Tag.toChip() = TagChip(id, name, kind)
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
