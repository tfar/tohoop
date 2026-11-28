package io.github.tfar.tohoop.feature.tasks

import io.github.tfar.tohoop.core.data.TaskDraft
import io.github.tfar.tohoop.core.model.ColorToken
import io.github.tfar.tohoop.core.model.ListId
import io.github.tfar.tohoop.core.model.ListKind
import io.github.tfar.tohoop.core.model.SortMode
import io.github.tfar.tohoop.core.model.TagId
import io.github.tfar.tohoop.core.model.TagKind
import io.github.tfar.tohoop.core.model.TaskId

public data class ListHeader(
    val id: ListId,
    val name: String,
    val emoji: String?,
    val color: ColorToken?,
    val kind: ListKind,
)

public data class TagChip(
    val id: TagId,
    val name: String,
    val kind: TagKind,
)

public data class TaskRow(
    val id: TaskId,
    val title: String,
    val quantity: String?,
    val done: Boolean,
    val tags: List<TagChip>,
    /** Name of the sub-list the task is in, shown in the flat view. Null for the open list. */
    val listName: String?,
)

public data class SubListRow(
    val id: ListId,
    val name: String,
    val emoji: String?,
    val color: ColorToken?,
    val openTasks: Int,
)

/** Title of a task section. */
public sealed interface SectionTitle {
    /** Manual or alphabetical order: one section without a title. */
    public data object None : SectionTitle

    /** Grouped by tag, for example the shop where to buy the items. */
    public data class Tag(
        val name: String,
    ) : SectionTitle

    public data object NoTag : SectionTitle

    public data object Done : SectionTitle
}

public data class TaskSection(
    val title: SectionTitle,
    val tasks: List<TaskRow>,
)

public data class TagChoice(
    val tag: TagChip,
    val selected: Boolean,
)

/** The open task editor. [id] is null for a new task (not used in M3: new tasks come from the input field). */
public data class TaskEditor(
    val id: TaskId,
    val draft: TaskDraft,
    val tags: List<TagChoice>,
    val newTagName: String = "",
    val newTagKind: TagKind = TagKind.SHOP,
)

/** Sort modes offered in M3. "Most overdue" follows with household tasks in M4. */
public val OFFERED_SORT_MODES: List<SortMode> = listOf(SortMode.MANUAL, SortMode.ALPHABETICAL, SortMode.TAG)

/** Immutable UI state of one list (AGENTS.md §4.2). */
public data class ListDetailUiState(
    val header: ListHeader? = null,
    /** True when the list was deleted, for example on another device. The screen should close. */
    val missing: Boolean = false,
    val subLists: List<SubListRow> = emptyList(),
    val sections: List<TaskSection> = emptyList(),
    val flat: Boolean = false,
    /** The shared default of the flat view; [flat] may differ by a local override. */
    val sharedFlat: Boolean = false,
    val sortMode: SortMode = SortMode.MANUAL,
    val filterTags: List<TagChip> = emptyList(),
    val tagFilter: TagId? = null,
    val doneCount: Int = 0,
    val newTaskTitle: String = "",
    val editor: TaskEditor? = null,
)
