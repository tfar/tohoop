package io.github.tfar.tohoop.feature.lists

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tfar.tohoop.core.data.ListDraft
import io.github.tfar.tohoop.core.data.MoveResult
import io.github.tfar.tohoop.core.data.SessionState
import io.github.tfar.tohoop.core.data.SyncOutcome
import io.github.tfar.tohoop.core.data.SyncTrigger
import io.github.tfar.tohoop.core.data.ViewPreferences
import io.github.tfar.tohoop.core.model.ColorToken
import io.github.tfar.tohoop.core.model.ListId
import io.github.tfar.tohoop.core.model.ListKind
import io.github.tfar.tohoop.core.model.TaskList
import io.github.tfar.tohoop.core.sync.RepositoryView
import io.github.tfar.tohoop.core.sync.SyncResult
import io.github.tfar.tohoop.core.ui.MoveTarget
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Sync state shown in the top bar. */
public enum class SyncStatus { NEVER, RUNNING, UP_TO_DATE, FAILED, POWER_SAVE, ON_BATTERY, MANUAL_ONLY }

/** One visible row of the list tree. */
public data class ListRow(
    val id: ListId,
    val name: String,
    val emoji: String?,
    val color: ColorToken?,
    val kind: ListKind,
    val depth: Int,
    val hasChildren: Boolean,
    val expanded: Boolean,
    val favorite: Boolean,
    val openTasks: Int,
)

public sealed interface ListsDialog {
    /** Create a list under [parent], or edit list [editing]. */
    public data class Editor(
        val draft: ListDraft,
        val parent: ListId? = null,
        val editing: ListId? = null,
    ) : ListsDialog

    /** "Move to…": [targets] start with the top level (a null id, empty name). */
    public data class Move(
        val list: ListId,
        val name: String,
        val targets: List<MoveTarget>,
        val recent: List<ListId> = emptyList(),
    ) : ListsDialog

    public data class ConfirmDelete(
        val list: ListId,
        val name: String,
        val subLists: Int,
        val tasks: Int,
    ) : ListsDialog
}

/** Immutable UI state of the list overview (AGENTS.md §4.2). */
public data class ListsUiState(
    val favorites: List<ListRow> = emptyList(),
    val tree: List<ListRow> = emptyList(),
    val sync: SyncStatus = SyncStatus.NEVER,
    val dialog: ListsDialog? = null,
)

/** The list overview: favorites and the list tree. */
public class ListsViewModel(
    private val session: SessionState.Connected,
    private val preferences: ViewPreferences,
) : ViewModel() {
    private val collapsed = MutableStateFlow<Set<ListId>>(emptySet())
    private val dialog = MutableStateFlow<ListsDialog?>(null)
    private val syncing = MutableStateFlow(false)

    public val state: StateFlow<ListsUiState> =
        combine(session.coordinator.view, session.coordinator.lastOutcome, collapsed, dialog, syncing) {
            view,
            outcome,
            closed,
            openDialog,
            running,
            ->
            val favorites = view.favorites[session.account.userId].orEmpty()
            ListsUiState(
                favorites = favoriteRows(view, favorites),
                tree = treeRows(view, closed, favorites),
                sync = syncStatus(outcome, running),
                dialog = openDialog,
            )
        }.stateIn(viewModelScope, SharingStarted.Eagerly, ListsUiState())

    public val events: Events = Events()

    /** User actions, grouped to keep each class small. */
    public inner class Events internal constructor() {
        public fun onToggleExpanded(id: ListId) {
            collapsed.update { if (id in it) it - id else it + id }
        }

        public fun onToggleFavorite(row: ListRow) {
            viewModelScope.launch { session.commands.lists.setFavorite(session.account.userId, row.id, !row.favorite) }
        }

        public fun onSync() {
            viewModelScope.launch {
                syncing.value = true
                session.coordinator.sync(SyncTrigger.MANUAL)
                syncing.value = false
            }
        }

        public fun onCreate(parent: ListId? = null) {
            dialog.value = ListsDialog.Editor(ListDraft(""), parent = parent)
        }

        public fun onEdit(id: ListId) {
            val list = session.coordinator.view.value.lists[id] ?: return
            dialog.value = ListsDialog.Editor(ListDraft(list.name, list.emoji, list.color, list.kind), editing = id)
        }

        public fun onMove(id: ListId) {
            val lists = session.coordinator.view.value.lists
            val list = lists[id] ?: return
            viewModelScope.launch {
                val recent = preferences.recentMoveTargets.first()
                dialog.value = ListsDialog.Move(id, list.name, moveTargets(lists, id), recent)
            }
        }

        public fun onDelete(id: ListId) {
            val view = session.coordinator.view.value
            val list = view.lists[id] ?: return
            val subtree = subtreeOf(view.lists, id)
            dialog.value =
                ListsDialog.ConfirmDelete(
                    id,
                    list.name,
                    subtree.size - 1,
                    view.tasks.values.count {
                        it.listId in
                            subtree
                    },
                )
        }

        public fun onDismissDialog() {
            dialog.value = null
        }

        public fun onSave(draft: ListDraft) {
            val editor = dialog.value as? ListsDialog.Editor ?: return
            if (draft.name.isBlank()) return
            dialog.value = null
            viewModelScope.launch {
                val editing = editor.editing
                if (editing == null) {
                    session.commands.lists.create(draft, editor.parent)
                    editor.parent?.let { parent -> collapsed.update { it - parent } }
                } else {
                    session.commands.lists.update(editing, draft)
                }
            }
        }

        public fun onMoveTo(parent: ListId?) {
            val move = dialog.value as? ListsDialog.Move ?: return
            dialog.value = null
            viewModelScope.launch {
                // The dialog offers only valid targets, so a refusal means a concurrent change.
                if (session.commands.lists.move(move.list, parent) == MoveResult.MOVED) {
                    parent?.let { p -> collapsed.update { it - p } }
                    parent?.let { preferences.addRecentMoveTarget(it) }
                }
            }
        }

        public fun onConfirmDelete() {
            val delete = dialog.value as? ListsDialog.ConfirmDelete ?: return
            dialog.value = null
            viewModelScope.launch { session.commands.lists.delete(delete.list) }
        }
    }
}

private val listOrder = compareBy<TaskList>({ it.sortKey }, { it.name.lowercase() }, { it.id.value })

private fun children(
    lists: Map<ListId, TaskList>,
    parent: ListId?,
) = lists.values.filter { it.parentId == parent }.sortedWith(listOrder)

private fun openTasks(view: RepositoryView): Map<ListId, Int> =
    view.tasks.values
        .filter { !it.done }
        .groupingBy { it.listId }
        .eachCount()

private fun treeRows(
    view: RepositoryView,
    collapsed: Set<ListId>,
    favorites: Set<ListId>,
): List<ListRow> {
    val open = openTasks(view)
    val rows = mutableListOf<ListRow>()

    fun visit(
        parent: ListId?,
        depth: Int,
    ) {
        for (list in children(view.lists, parent)) {
            val hasChildren = view.lists.values.any { it.parentId == list.id }
            val expanded = list.id !in collapsed
            rows += list.toRow(depth, hasChildren, expanded, list.id in favorites, open[list.id] ?: 0)
            if (hasChildren && expanded) visit(list.id, depth + 1)
        }
    }
    visit(null, 0)
    return rows
}

private fun favoriteRows(
    view: RepositoryView,
    favorites: Set<ListId>,
): List<ListRow> {
    val open = openTasks(view)
    return favorites
        .mapNotNull { view.lists[it] }
        .sortedWith(compareBy({ it.name.lowercase() }, { it.id.value }))
        .map {
            it.toRow(
                depth = 0,
                hasChildren = false,
                expanded = false,
                favorite = true,
                openTasks = open[it.id] ?: 0,
            )
        }
}

private fun TaskList.toRow(
    depth: Int,
    hasChildren: Boolean,
    expanded: Boolean,
    favorite: Boolean,
    openTasks: Int,
) = ListRow(id, name, emoji, color, kind, depth, hasChildren, expanded, favorite, openTasks)

internal fun subtreeOf(
    lists: Map<ListId, TaskList>,
    root: ListId,
): Set<ListId> {
    val result = mutableSetOf(root)
    var grew = true
    while (grew) {
        grew =
            lists.values
                .filter { it.parentId in result && it.id !in result }
                .map { result.add(it.id) }
                .any { it }
    }
    return result
}

/** All lists except [moving] and its sub-lists, in tree order, after "top level". Marks the current parent. */
private fun moveTargets(
    lists: Map<ListId, TaskList>,
    moving: ListId,
): List<MoveTarget> {
    val excluded = subtreeOf(lists, moving)
    val currentParent = lists[moving]?.parentId
    val targets = mutableListOf(MoveTarget(null, "", current = currentParent == null))

    fun visit(
        parent: ListId?,
        depth: Int,
    ) {
        children(lists, parent).filter { it.id !in excluded }.forEach {
            targets += MoveTarget(it.id, it.name, it.emoji, it.color, depth, current = it.id == currentParent)
            visit(it.id, depth + 1)
        }
    }
    visit(null, 0)
    return targets
}

private fun syncStatus(
    outcome: SyncOutcome?,
    running: Boolean,
): SyncStatus =
    when {
        running -> SyncStatus.RUNNING
        outcome == null -> SyncStatus.NEVER
        outcome == SyncOutcome.SkippedPowerSave -> SyncStatus.POWER_SAVE
        outcome == SyncOutcome.SkippedOnBattery -> SyncStatus.ON_BATTERY
        outcome == SyncOutcome.SkippedManualOnly -> SyncStatus.MANUAL_ONLY
        (outcome as SyncOutcome.Completed).result is SyncResult.Success -> SyncStatus.UP_TO_DATE
        else -> SyncStatus.FAILED
    }
