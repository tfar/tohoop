package io.github.tfar.tohoop.core.model

/** Rules for sub-tasks: one level, in the same list as the parent (ADR-0022). */
public object SubTasks {
    /**
     * Applies the read-time rules of ADR-0022 to the stored parents in [tasks]:
     * - The parent must be another task in [tasks] in the same list.
     * - The parent's own stored parent must not be valid. So a chain or a cycle from
     *   concurrent edits shows its upper tasks at top level.
     *
     * Every device gets the same result, because the rules use only the stored state.
     */
    public fun resolve(tasks: Map<TaskId, Task>): Map<TaskId, Task> {
        val nested = tasks.values.filter { hasValidParent(it, tasks) }.mapTo(mutableSetOf()) { it.id }
        return tasks.mapValues { (id, task) ->
            val keep = id in nested && task.parentId !in nested
            if (keep || task.parentId == null) task else task.copy(parentId = null)
        }
    }

    /** True if [task] may become a sub-task of [parent]. Uses resolved tasks. */
    public fun canNest(
        task: Task,
        parent: Task,
        tasks: Collection<Task>,
    ): Boolean =
        task.id != parent.id &&
            task.listId == parent.listId &&
            parent.parentId == null &&
            task.recurrence == null &&
            tasks.none { it.parentId == task.id }

    /** The sub-tasks of [parent] in [tasks], in manual order. */
    public fun childrenOf(
        parent: TaskId,
        tasks: Collection<Task>,
    ): List<Task> = tasks.filter { it.parentId == parent }.sortedWith(compareBy({ it.sortKey }, { it.id.value }))

    private fun hasValidParent(
        task: Task,
        tasks: Map<TaskId, Task>,
    ): Boolean {
        val parent = task.parentId?.let(tasks::get) ?: return false
        return parent.id != task.id && parent.listId == task.listId
    }
}
