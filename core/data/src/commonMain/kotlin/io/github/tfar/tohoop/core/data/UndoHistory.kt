package io.github.tfar.tohoop.core.data

import io.github.tfar.tohoop.core.sync.EntityRef
import io.github.tfar.tohoop.core.sync.EntityType
import io.github.tfar.tohoop.core.sync.InverseStep
import io.github.tfar.tohoop.core.sync.RepositoryView

/** What a change did, so the UI can name it in the undo snackbar (ADR-0019). */
public enum class UndoKind {
    CHANGE,
    DONE,
    DELETE,

    /** A repeating task's occurrence was skipped (ADR-0040). */
    SKIP,

    /** A repeating task's occurrence was postponed (ADR-0040). */
    POSTPONE,
}

/**
 * The newest change that [SyncCoordinator.undo] would reverse. [serial] grows with each new
 * change, so the UI can tell a new change from the same one.
 */
public data class UndoInfo(
    val kind: UndoKind,
    val serial: Long,
)

/**
 * The user's own changes of this session, newest last, and the undone changes that redo can
 * apply again (ADR-0036). Not thread-safe.
 */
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

    /** An undone change that redo applies again (ADR-0036). */
    sealed interface Redo {
        data class Steps(
            val kind: UndoKind,
            val steps: List<InverseStep>,
        ) : Redo

        /** An undone pending delete: redo hides the entities again. */
        data class Delete(
            val refs: List<EntityRef>,
        ) : Redo
    }

    private val entries = ArrayDeque<Entry>()
    private val redos = ArrayDeque<Redo>()
    private var serial = 0L

    val pending: Set<EntityRef>
        get() = entries.filterIsInstance<Entry.PendingDelete>().flatMapTo(mutableSetOf()) { it.refs }

    val latest: UndoInfo? get() = entries.lastOrNull()?.let { UndoInfo(it.kind, it.serial) }

    val canRedo: Boolean get() = redos.isNotEmpty()

    /** Records a change. A new change clears the redo history, a redo ([fromRedo]) does not. */
    fun pushSteps(
        kind: UndoKind,
        steps: List<InverseStep>,
        fromRedo: Boolean = false,
    ) {
        if (!fromRedo) redos.clear()
        if (steps.isNotEmpty()) push(Entry.Steps(kind, ++serial, steps))
    }

    fun pushDelete(
        refs: List<EntityRef>,
        fromRedo: Boolean = false,
    ) {
        if (!fromRedo) redos.clear()
        if (refs.isNotEmpty()) push(Entry.PendingDelete(++serial, refs))
    }

    fun pop(): Entry? = entries.removeLastOrNull()

    /**
     * Records what redo applies after an undo. Null means the undo cannot be redone, for
     * example the undo of a creation: then older redo steps can depend on it, and all go.
     */
    fun pushRedo(redo: Redo?) {
        if (redo == null) {
            redos.clear()
            return
        }
        redos.addLast(redo)
        while (redos.size > MAX_ENTRIES) redos.removeFirst()
    }

    fun popRedo(): Redo? = redos.removeLastOrNull()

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
