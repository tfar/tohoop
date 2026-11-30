package io.github.tfar.tohoop.feature.tasks

import io.github.tfar.tohoop.core.model.ListId
import io.github.tfar.tohoop.core.model.Scheduler
import io.github.tfar.tohoop.core.model.SubTasks
import io.github.tfar.tohoop.core.model.Task
import io.github.tfar.tohoop.core.model.TaskId
import io.github.tfar.tohoop.core.sync.RepositoryView
import kotlinx.datetime.TimeZone
import kotlin.time.Instant

/** What a check finished (ADR-0023 rule 3). */
public enum class Milestone {
    /** The last open task of the list. */
    LIST,

    /** The last open sub-task of a parent. */
    SUB_TASKS,
}

/** A burst to play once. [id] changes for each new one; [anchor] is the row it starts from. */
public data class CelebrationUi(
    val id: Int,
    val milestone: Milestone,
    val anchor: TaskId,
)

/** Finds milestones from the repository before and after a check. Pure, so tests call it directly. */
internal class Milestones(
    private val scope: Set<ListId>,
    private val now: Instant,
    private val timeZone: TimeZone,
) {
    /** The milestone that checking [task] reached, comparing [before] and [after]. Null if none. */
    fun reached(
        task: TaskId,
        before: RepositoryView,
        after: RepositoryView,
    ): Milestone? {
        val parent = after.tasks[task]?.parentId
        return when {
            hasOpen(before) && !hasOpen(after) -> Milestone.LIST

            parent != null && openSubTasks(
                parent,
                before,
            ) > 0 && openSubTasks(parent, after) == 0 -> Milestone.SUB_TASKS

            else -> null
        }
    }

    private fun hasOpen(view: RepositoryView): Boolean =
        view.tasks.values.any { it.listId in scope && isOpen(it, view) }

    private fun openSubTasks(
        parent: TaskId,
        view: RepositoryView,
    ): Int = SubTasks.childrenOf(parent, view.tasks.values).count { isOpen(it, view) }

    private fun isOpen(
        task: Task,
        view: RepositoryView,
    ): Boolean = Scheduler.isOpen(task, view.completions, now, timeZone)
}
