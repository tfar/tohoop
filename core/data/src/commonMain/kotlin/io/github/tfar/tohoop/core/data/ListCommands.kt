package io.github.tfar.tohoop.core.data

import io.github.tfar.tohoop.core.model.ColorToken
import io.github.tfar.tohoop.core.model.ListId
import io.github.tfar.tohoop.core.model.ListKind
import io.github.tfar.tohoop.core.model.SortKeys
import io.github.tfar.tohoop.core.model.SortMode
import io.github.tfar.tohoop.core.model.TaskList
import io.github.tfar.tohoop.core.model.UserId
import io.github.tfar.tohoop.core.sync.EntityRef
import io.github.tfar.tohoop.core.sync.EntityType
import io.github.tfar.tohoop.core.sync.FeatureValues
import io.github.tfar.tohoop.core.sync.FieldValues
import io.github.tfar.tohoop.core.sync.Fields
import io.github.tfar.tohoop.core.sync.materialize
import kotlinx.serialization.json.JsonElement

/** Editable properties of a list. */
public data class ListDraft(
    val name: String,
    val emoji: String? = null,
    val color: ColorToken? = null,
    val kind: ListKind = ListKind.PLAIN,
)

public enum class MoveResult {
    MOVED,

    /** The target is the list itself or one of its sub-lists. */
    WOULD_CREATE_CYCLE,
    NOT_FOUND,
}

/** Typed changes to lists (design §4). */
public class ListCommands internal constructor(
    private val coordinator: SyncCoordinator,
    private val ids: IdGenerator,
) {
    /** Creates a list under [parent] (null: top level) and returns its id. */
    public suspend fun create(
        draft: ListDraft,
        parent: ListId? = null,
    ): ListId {
        val id = ListId(ids.next())
        coordinator.change {
            val lists = state.materialize().lists.values
            val siblings = lists.filter { it.parentId == parent }
            // A list made during a household pause pauses too (ADR-0047).
            val pause = lists.firstNotNullOfOrNull { it.pause }
            val defaultSort =
                when (draft.kind) {
                    ListKind.SHOPPING -> SortMode.TAG

                    // ADR-0011 rule 4: household lists show the most overdue task first.
                    ListKind.HOUSEHOLD -> SortMode.MOST_OVERDUE

                    ListKind.PLAIN -> SortMode.MANUAL
                }
            setFields(
                ref(id),
                draft.fields() +
                    mapOf(
                        Fields.PARENT_ID to FieldValues.string(parent?.value),
                        Fields.SORT_KEY to FieldValues.string(SortKeys.afterAll(siblings.map { it.sortKey })),
                        Fields.DEFAULT_SORT to FieldValues.sortMode(defaultSort),
                    ) + (pause?.let { FeatureValues.pause(it) } ?: emptyMap()),
            )
        }
        return id
    }

    public suspend fun update(
        id: ListId,
        draft: ListDraft,
    ): Unit = coordinator.change { setFields(ref(id), draft.fields()) }

    /** Moves [id] under [parent]. Refuses moves that would put a list inside itself. */
    public suspend fun move(
        id: ListId,
        parent: ListId?,
    ): MoveResult {
        var result = MoveResult.MOVED
        coordinator.change {
            val lists = state.materialize().lists
            result =
                when {
                    id !in lists || (parent != null && parent !in lists) -> {
                        MoveResult.NOT_FOUND
                    }

                    parent != null && isSelfOrDescendant(lists, ancestor = id, candidate = parent) -> {
                        MoveResult.WOULD_CREATE_CYCLE
                    }

                    else -> {
                        val siblings = lists.values.filter { it.parentId == parent && it.id != id }
                        setFields(
                            ref(id),
                            mapOf(
                                Fields.PARENT_ID to FieldValues.string(parent?.value),
                                Fields.SORT_KEY to FieldValues.string(SortKeys.afterAll(siblings.map { it.sortKey })),
                            ),
                        )
                        MoveResult.MOVED
                    }
                }
        }
        return result
    }

    /** Deletes [id], its sub-lists and all their tasks. */
    public suspend fun delete(id: ListId): Unit =
        coordinator.deleteLater {
            val view = state.materialize()
            val doomed = subtree(view.lists, id)
            view.tasks.values
                .filter { it.listId in doomed }
                .map { EntityRef(EntityType.TASK, it.id.value) } + doomed.map { ref(it) }
        }

    /** The shared default order of the list (ADR-0011 rule 4). */
    public suspend fun setDefaultSort(
        id: ListId,
        mode: SortMode,
    ): Unit = coordinator.change { setFields(ref(id), mapOf(Fields.DEFAULT_SORT to FieldValues.sortMode(mode))) }

    /** Shared: the sort order runs the other way inside each section (ADR-0039). */
    public suspend fun setSortReversed(
        id: ListId,
        reversed: Boolean,
    ): Unit = coordinator.change { setFields(ref(id), mapOf(Fields.SORT_REVERSED to FieldValues.bool(reversed))) }

    /** The shared default of the flat view. Each device can override it (ViewPreferences). */
    public suspend fun setShowFlat(
        id: ListId,
        flat: Boolean,
    ): Unit = coordinator.change { setFields(ref(id), mapOf(Fields.SHOW_FLAT to FieldValues.bool(flat))) }

    /** Shared: hide done tasks in this list. Repeating tasks reappear when due (ADR-0021). */
    public suspend fun setHideDone(
        id: ListId,
        hide: Boolean,
    ): Unit = coordinator.change { setFields(ref(id), mapOf(Fields.HIDE_DONE to FieldValues.bool(hide))) }

    public suspend fun setFavorite(
        user: UserId,
        id: ListId,
        favorite: Boolean,
    ): Unit =
        coordinator.change {
            val userRef = EntityRef(EntityType.USER, user.value)
            if (favorite) {
                addToSet(
                    userRef,
                    Fields.FAVORITES,
                    id.value,
                )
            } else {
                removeFromSet(userRef, Fields.FAVORITES, id.value)
            }
        }

    private fun ref(id: ListId) = EntityRef(EntityType.LIST, id.value)

    private fun ListDraft.fields(): Map<String, JsonElement> =
        mapOf(
            Fields.NAME to FieldValues.string(name.trim()),
            Fields.EMOJI to FieldValues.string(emoji?.trim()?.takeIf { it.isNotEmpty() }),
            Fields.COLOR to FieldValues.string(color?.key),
            Fields.KIND to FieldValues.listKind(kind),
        )
}

/** The list [root] and all lists below it. */
internal fun subtree(
    lists: Map<ListId, TaskList>,
    root: ListId,
): Set<ListId> {
    val result = mutableSetOf(root)
    var added = true
    while (added) {
        added =
            lists.values
                .filter { it.parentId in result && it.id !in result }
                .map { result.add(it.id) }
                .any { it }
    }
    return result
}

private fun isSelfOrDescendant(
    lists: Map<ListId, TaskList>,
    ancestor: ListId,
    candidate: ListId,
): Boolean = candidate in subtree(lists, ancestor)

/** Creates ids for new entities. Tests inject fixed ids. */
public fun interface IdGenerator {
    public fun next(): String
}
