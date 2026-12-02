package io.github.tfar.tohoop.apple

import io.github.tfar.tohoop.feature.lists.AllTaskRow
import io.github.tfar.tohoop.feature.tasks.ListHeader
import io.github.tfar.tohoop.feature.tasks.SubListRow
import io.github.tfar.tohoop.feature.tasks.TaskRow
import io.github.tfar.tohoop.feature.tasks.TaskSection

// Helpers for the list detail of the SwiftUI app: value classes reach Swift as opaque objects
// (ADR-0033: hand-written wrappers).

public fun SubListRow.idText(): String = id.value

public fun SubListRow.colorName(): String? = color?.key

/** A key that is unique in one list: the task id. */
public fun TaskRow.key(): String = id.value

public fun ListHeader.colorName(): String? = color?.key

/** The title of the task this row can become a sub-task of, for "Make sub-task of …" (ADR-0022). */
public fun TaskRow.nestTitle(section: TaskSection): String? =
    nestTarget?.let { target -> section.tasks.firstOrNull { it.id == target }?.title }

/** The title of the parent task, for "Move out of …" (ADR-0022). */
public fun TaskRow.parentTitleIn(section: TaskSection): String? =
    parentTitle ?: parentId?.let { parent -> section.tasks.firstOrNull { it.id == parent }?.title }

/** The list of a task in "All tasks", to open it (ADR-0035). */
public fun AllTaskRow.listIdText(): String = listId.value

/** A key that is unique across folders: folder and task id. */
public fun AllTaskRow.key(): String = "$folder/${id.value}"
