package io.github.tfar.tohoop.core.data

import io.github.tfar.tohoop.core.sync.EntityRef
import io.github.tfar.tohoop.core.sync.EntityType
import io.github.tfar.tohoop.core.sync.InverseStep
import io.github.tfar.tohoop.core.sync.RepositoryView

/** What a change did, so the UI can name it in the undo snackbar (ADR-0019). */
public enum class UndoKind { CHANGE, DONE, DELETE }

/**
 * The newest change that [SyncCoordinator.undo] would reverse. [serial] grows with each new
 * change, so the UI can tell a new change from the same one.
 */
public data class UndoInfo(
    val kind: UndoKind,
    val serial: Long,
)

/** The user's own changes of this session, newest last (ADR-0019). Not thread-safe. */
internal class UndoHistory {
    sealed interface Entry {
        val kind: UndoKind
        val serial: Long

        data class Steps(
            override val kind: UndoKind,
            override val serial: Long,
            val steps: List<InverseStep>,
        ) : Entry

        /** A delete that is not written yet. Undo cancels it (ADR-0019 rule 3). */
        data class PendingDelete(
            override val serial: Long,
            val refs: List<EntityRef>,
        ) : Entry {
            override val kind: UndoKind get() = UndoKind.DELETE
        }
    }

    private val entries = ArrayDeque<Entry>()
    private var serial = 0L

    val pending: Set<EntityRef>
        get() = entries.filterIsInstance<Entry.PendingDelete>().flatMapTo(mutableSetOf()) { it.refs }

    val latest: UndoInfo? get() = entries.lastOrNull()?.let { UndoInfo(it.kind, it.serial) }

    fun pushSteps(
        kind: UndoKind,
        steps: List<InverseStep>,
    ) {
        if (steps.isNotEmpty()) push(Entry.Steps(kind, ++serial, steps))
    }

    fun pushDelete(refs: List<EntityRef>) {
        if (refs.isNotEmpty()) push(Entry.PendingDelete(++serial, refs))
    }

    fun pop(): Entry? = entries.removeLastOrNull()

    /** Removes the pending deletes and returns their entities, which are now to be deleted. */
    fun takePending(): List<EntityRef> {
        val taken = entries.filterIsInstance<Entry.PendingDelete>()
        entries.removeAll(taken)
        return taken.flatMap { it.refs }
    }

    private fun push(entry: Entry) {
        entries.addLast(entry)
        while (entries.size > MAX_ENTRIES) entries.removeFirst()
    }

    private companion object {
        const val MAX_ENTRIES = 50
    }
}

/** The view without entities whose delete is pending: they disappear at once (ADR-0019). */
internal fun RepositoryView.without(pending: Set<EntityRef>): RepositoryView {
    if (pending.isEmpty()) return this

    fun ids(type: EntityType) = pending.filter { it.type == type }.mapTo(mutableSetOf()) { it.id }
    val hiddenLists = ids(EntityType.LIST)
    val hiddenTasks = ids(EntityType.TASK)
    val hiddenTags = ids(EntityType.TAG)
    val shownLists = lists.filterKeys { it.value !in hiddenLists }
    val shownTags = tags.filterKeys { it.value !in hiddenTags }
    val shownTasks =
        tasks
            .filterValues { it.id.value !in hiddenTasks && it.listId in shownLists }
            .mapValues { (_, task) -> task.copy(tags = task.tags.filterTo(mutableSetOf()) { it in shownTags }) }
    return copy(
        lists = shownLists,
        tasks = shownTasks,
        tags = shownTags,
        completions = completions.filter { it.taskId in shownTasks },
    )
}
