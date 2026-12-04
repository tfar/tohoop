package io.github.tfar.tohoop.core.data

import io.github.tfar.tohoop.core.model.ColorToken
import io.github.tfar.tohoop.core.model.ListId
import io.github.tfar.tohoop.core.model.SortKeys
import io.github.tfar.tohoop.core.model.SubTasks
import io.github.tfar.tohoop.core.model.TagId
import io.github.tfar.tohoop.core.model.TagKind
import io.github.tfar.tohoop.core.model.TaskId
import io.github.tfar.tohoop.core.model.UserId
import io.github.tfar.tohoop.core.sync.EntityRef
import io.github.tfar.tohoop.core.sync.EntityType
import io.github.tfar.tohoop.core.sync.FieldValues
import io.github.tfar.tohoop.core.sync.Fields
import io.github.tfar.tohoop.core.sync.materialize
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.JsonElement

/** Editable properties of a task or shopping item. */
public data class TaskDraft(
    val title: String,
    val notes: String = "",
    val quantity: String? = null,
)

/** Typed changes to tasks (design §4). Recurrence and completions: [CompletionCommands]. */
public class TaskCommands internal constructor(
    private val coordinator: SyncCoordinator,
    private val ids: IdGenerator,
) {
    /** Adds a task at the end of [list] and returns its id. */
    public suspend fun create(
        list: ListId,
        draft: TaskDraft,
    ): TaskId {
        val id = TaskId(ids.next())
        coordinator.change {
            val keys =
                state
                    .materialize()
                    .tasks.values
                    .filter { it.listId == list && it.parentId == null }
                    .map { it.sortKey }
            setFields(
                ref(id),
                draft.fields() +
                    mapOf(
                        Fields.LIST_ID to FieldValues.string(list.value),
                        Fields.SORT_KEY to FieldValues.string(SortKeys.afterAll(keys)),
                        Fields.DONE to FieldValues.bool(false),
                    ),
            )
        }
        return id
    }

    public suspend fun update(
        id: TaskId,
        draft: TaskDraft,
    ): Unit = coordinator.change { setFields(ref(id), draft.fields()) }

    public suspend fun setDone(
        id: TaskId,
        done: Boolean,
    ): Unit =
        coordinator.change(if (done) UndoKind.DONE else UndoKind.CHANGE) {
            setFields(ref(id), mapOf(Fields.DONE to FieldValues.bool(done)))
        }

    /**
     * Sets the due date of the one-time task [id]; null removes it (ADR-0041). [postponed]: it
     * comes from "Postpone", so the undo bar says so (ADR-0040 rule 6).
     */
    public suspend fun setDue(
        id: TaskId,
        due: LocalDate?,
        postponed: Boolean = false,
    ): Unit =
        coordinator.change(if (postponed) UndoKind.POSTPONE else UndoKind.CHANGE) {
            setFields(ref(id), mapOf(Fields.DUE to FieldValues.string(due?.toString())))
        }

    /**
     * Moves [id] between [previous] and [next] in the manual order (null: start or end). If no
     * key fits between them, the task and its siblings get new keys in the new order.
     */
    public suspend fun move(
        id: TaskId,
        previous: TaskId?,
        next: TaskId?,
    ): Unit =
        coordinator.change {
            val tasks = state.materialize().tasks
            val task = tasks[id] ?: return@change
            val key = SortKeys.between(previous?.let { tasks[it]?.sortKey }, next?.let { tasks[it]?.sortKey })
            if (key != null) {
                setFields(ref(id), mapOf(Fields.SORT_KEY to FieldValues.string(key)))
            } else {
                val others =
                    tasks.values
                        // Only siblings: sub-tasks keep their order under their parent (ADR-0022).
                        .filter { it.listId == task.listId && it.parentId == task.parentId && it.id != id }
                        .sortedWith(compareBy({ it.sortKey }, { it.id.value }))
                        .map { it.id }
                val at = previous?.let { others.indexOf(it) + 1 } ?: 0
                val order = others.take(at) + id + others.drop(at)
                order.zip(SortKeys.spread(order.size)).forEach { (task, sortKey) ->
                    setFields(ref(task), mapOf(Fields.SORT_KEY to FieldValues.string(sortKey)))
                }
            }
        }

    /** Hides the task at once; the delete is written when the undo time ends (ADR-0019). */
    public suspend fun delete(id: TaskId): Unit =
        coordinator.deleteLater {
            // A parent takes its sub-tasks along; one undo brings back all of them (ADR-0022).
            val children = SubTasks.childrenOf(id, state.materialize().tasks.values)
            listOf(ref(id)) + children.map { ref(it.id) }
        }

    /**
     * Deletes all done tasks in [lists], for example bought items of a shopping list. A done
     * parent stays while it has open sub-tasks (ADR-0022).
     */
    public suspend fun deleteDone(lists: Set<ListId>): Unit =
        coordinator.deleteLater {
            val tasks = state.materialize().tasks.values
            val openParents = tasks.filter { !it.done }.mapNotNullTo(mutableSetOf()) { it.parentId }
            tasks
                .filter { it.listId in lists && it.done && it.recurrence == null && it.id !in openParents }
                .map { ref(it.id) }
        }

    public suspend fun setTagged(
        id: TaskId,
        tag: TagId,
        tagged: Boolean,
    ): Unit =
        coordinator.change {
            if (tagged) addToSet(ref(id), Fields.TAGS, tag.value) else removeFromSet(ref(id), Fields.TAGS, tag.value)
        }

    private fun ref(id: TaskId) = EntityRef(EntityType.TASK, id.value)
}

/** The stored fields of a task draft. */
internal fun TaskDraft.fields(): Map<String, JsonElement> =
    mapOf(
        Fields.TITLE to FieldValues.string(title.trim()),
        Fields.NOTES to FieldValues.string(notes.trim()),
        Fields.QUANTITY to FieldValues.string(quantity?.trim()?.takeIf { it.isNotEmpty() }),
    )

/** Editable properties of a tag. */
public data class TagDraft(
    val name: String,
    val kind: TagKind = TagKind.GENERAL,
    val emoji: String? = null,
    val color: ColorToken? = null,
)

/** Typed changes to tags. Tags are independent of lists (design §1, G4). */
public class TagCommands internal constructor(
    private val coordinator: SyncCoordinator,
    private val ids: IdGenerator,
) {
    public suspend fun create(draft: TagDraft): TagId {
        val id = TagId(ids.next())
        coordinator.change { setFields(ref(id), draft.fields()) }
        return id
    }

    public suspend fun update(
        id: TagId,
        draft: TagDraft,
    ): Unit = coordinator.change { setFields(ref(id), draft.fields()) }

    /** Deletes the tag. Tasks keep the id in their set, but the materializer shows only live tags. */
    public suspend fun delete(id: TagId): Unit = coordinator.deleteLater { listOf(ref(id)) }

    private fun ref(id: TagId) = EntityRef(EntityType.TAG, id.value)

    private fun TagDraft.fields() =
        mapOf(
            Fields.NAME to FieldValues.string(name.trim()),
            Fields.KIND to FieldValues.tagKind(kind),
            Fields.EMOJI to FieldValues.string(emoji?.trim()?.takeIf { it.isNotEmpty() }),
            Fields.COLOR to FieldValues.string(color?.key),
        )
}

/** All typed command groups of a connected repository. */
public class RepositoryCommands internal constructor(
    coordinator: SyncCoordinator,
    ids: IdGenerator,
    me: UserId,
) {
    public val lists: ListCommands = ListCommands(coordinator, ids)
    public val tasks: TaskCommands = TaskCommands(coordinator, ids)

    /** Sub-tasks and moves between lists (ADR-0022). */
    public val taskTree: TaskTreeCommands = TaskTreeCommands(coordinator, ids)
    public val tags: TagCommands = TagCommands(coordinator, ids)

    /** Items in the quick add syntax (ADR-0030). */
    public val quickAdd: QuickAddCommands = QuickAddCommands(coordinator, ids)
    public val members: MemberCommands = MemberCommands(coordinator)
    public val completions: CompletionCommands = CompletionCommands(coordinator)
    public val notifications: NotificationCommands = NotificationCommands(coordinator, me)

    /** Reminders, sections, effort, prices, rotation and the pause (ADR-0044 to ADR-0052). */
    public val household: HouseholdCommands = HouseholdCommands(coordinator, me)

    /** The chore time tracker (ADR-0053). */
    public val time: TimeCommands = TimeCommands(coordinator, ids, me)
}
