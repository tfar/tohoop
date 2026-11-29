package io.github.tfar.tohoop.core.data

import io.github.tfar.tohoop.core.model.ListId
import io.github.tfar.tohoop.core.model.SortKeys
import io.github.tfar.tohoop.core.model.SubTasks
import io.github.tfar.tohoop.core.model.Task
import io.github.tfar.tohoop.core.model.TaskId
import io.github.tfar.tohoop.core.sync.EntityRef
import io.github.tfar.tohoop.core.sync.EntityType
import io.github.tfar.tohoop.core.sync.FieldValues
import io.github.tfar.tohoop.core.sync.Fields
import io.github.tfar.tohoop.core.sync.Replica
import io.github.tfar.tohoop.core.sync.RepositoryView
import io.github.tfar.tohoop.core.sync.materialize
import kotlinx.serialization.json.JsonElement

/** Result of a change to the place of a task (ADR-0022). */
public enum class PlaceResult {
    DONE,

    /** The rules of ADR-0022 do not allow it, for example a second level. */
    NOT_ALLOWED,

    /** The task, the parent or the list does not exist (any more). */
    NOT_FOUND,
}

/** Sub-tasks and moves between lists (ADR-0022). Every change can be undone (ADR-0019). */
public class TaskTreeCommands internal constructor(
    private val coordinator: SyncCoordinator,
    private val ids: IdGenerator,
) {
    /** Adds a sub-task at the end of [parent]'s sub-tasks. Returns null if [parent] is a sub-task. */
    public suspend fun addSubTask(
        parent: TaskId,
        draft: TaskDraft,
    ): TaskId? {
        val id = TaskId(ids.next())
        var added = false
        coordinator.change {
            val tasks = state.materialize().tasks
            val owner = tasks[parent]?.takeIf { it.parentId == null } ?: return@change
            val keys = SubTasks.childrenOf(parent, tasks.values).map { it.sortKey }
            setFields(
                ref(id),
                draft.fields() +
                    mapOf(
                        Fields.LIST_ID to FieldValues.string(owner.listId.value),
                        Fields.PARENT_ID to FieldValues.string(parent.value),
                        Fields.SORT_KEY to FieldValues.string(SortKeys.afterAll(keys)),
                        Fields.DONE to FieldValues.bool(false),
                    ),
            )
            added = true
        }
        return id.takeIf { added }
    }

    /** Makes [id] the last sub-task of [parent]. */
    public suspend fun nest(
        id: TaskId,
        parent: TaskId,
    ): PlaceResult =
        place { view ->
            val task = view.tasks[id]
            val owner = view.tasks[parent]
            when {
                task == null || owner == null -> {
                    PlaceResult.NOT_FOUND
                }

                !SubTasks.canNest(task, owner, view.tasks.values) -> {
                    PlaceResult.NOT_ALLOWED
                }

                else -> {
                    val keys = SubTasks.childrenOf(parent, view.tasks.values).map { it.sortKey }
                    setFields(
                        ref(id),
                        mapOf(
                            Fields.PARENT_ID to FieldValues.string(parent.value),
                            Fields.SORT_KEY to FieldValues.string(SortKeys.afterAll(keys)),
                        ),
                    )
                    PlaceResult.DONE
                }
            }
        }

    /** Moves the sub-task [id] to top level, directly after its parent. */
    public suspend fun unnest(id: TaskId): PlaceResult =
        place { view ->
            val task = view.tasks[id]
            val parent = task?.parentId?.let(view.tasks::get)
            if (task == null || parent == null) {
                PlaceResult.NOT_FOUND
            } else {
                setFields(
                    ref(id),
                    mapOf(
                        Fields.PARENT_ID to FieldValues.string(null),
                        Fields.SORT_KEY to FieldValues.string(keyAfter(parent, view.tasks.values)),
                    ),
                )
                PlaceResult.DONE
            }
        }

    /**
     * Moves [id] to the end of [list]. Its sub-tasks move with it. A sub-task becomes a
     * top-level task in [list].
     */
    public suspend fun moveToList(
        id: TaskId,
        list: ListId,
    ): PlaceResult =
        place { view ->
            val task = view.tasks[id]
            when {
                task == null || list !in view.lists -> {
                    PlaceResult.NOT_FOUND
                }

                task.listId == list && task.parentId == null -> {
                    PlaceResult.DONE
                }

                else -> {
                    val keys =
                        view.tasks.values
                            .filter { it.listId == list && it.parentId == null }
                            .map { it.sortKey }
                    val fields =
                        mutableMapOf<String, JsonElement>(
                            Fields.LIST_ID to FieldValues.string(list.value),
                            Fields.SORT_KEY to FieldValues.string(SortKeys.afterAll(keys)),
                        )
                    if (task.parentId != null) fields[Fields.PARENT_ID] = FieldValues.string(null)
                    setFields(ref(id), fields)
                    SubTasks.childrenOf(id, view.tasks.values).forEach { child ->
                        setFields(ref(child.id), mapOf(Fields.LIST_ID to FieldValues.string(list.value)))
                    }
                    PlaceResult.DONE
                }
            }
        }

    private suspend fun place(block: Replica.(RepositoryView) -> PlaceResult): PlaceResult {
        var result = PlaceResult.NOT_FOUND
        coordinator.change { result = block(state.materialize()) }
        return result
    }

    private fun ref(id: TaskId) = EntityRef(EntityType.TASK, id.value)
}

/** A sort key directly after [parent] among the top-level tasks of its list. */
private fun keyAfter(
    parent: Task,
    tasks: Collection<Task>,
): String {
    val top =
        tasks
            .filter { it.listId == parent.listId && it.parentId == null }
            .sortedWith(compareBy({ it.sortKey }, { it.id.value }))
    val next = top.getOrNull(top.indexOf(parent) + 1)
    return SortKeys.between(parent.sortKey, next?.sortKey) ?: SortKeys.afterAll(top.map { it.sortKey })
}
