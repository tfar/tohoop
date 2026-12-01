package io.github.tfar.tohoop.feature.lists

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tfar.tohoop.core.data.ListDraft
import io.github.tfar.tohoop.core.data.MoveResult
import io.github.tfar.tohoop.core.data.SessionState
import io.github.tfar.tohoop.core.data.SyncOutcome
import io.github.tfar.tohoop.core.data.SyncTrigger
import io.github.tfar.tohoop.core.data.ViewPreferences
import io.github.tfar.tohoop.core.data.minuteTicker
import io.github.tfar.tohoop.core.model.ColorToken
import io.github.tfar.tohoop.core.model.FolderLook
import io.github.tfar.tohoop.core.model.ListId
import io.github.tfar.tohoop.core.model.ListKind
import io.github.tfar.tohoop.core.model.MoveTarget
import io.github.tfar.tohoop.core.model.Scheduler
import io.github.tfar.tohoop.core.model.TaskList
import io.github.tfar.tohoop.core.sync.RepositoryView
import io.github.tfar.tohoop.core.sync.SyncResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlin.time.Clock
import kotlin.time.Instant

/** Sync state shown in the top bar. */
public enum class SyncStatus { NEVER, RUNNING, UP_TO_DATE, FAILED, POWER_SAVE, ON_BATTERY, MANUAL_ONLY }

/** One visible row of the list tree. [folder] is the local id of its shared folder (ADR-0032). */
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
    val folder: String = "",
    /** The folder mark in the merged overview (ADR-0032); null with one folder. */
    val mark: FolderChoice? = null,
)

/** A shared folder as the overview shows it: for row marks and the "New list" folder choice. */
public data class FolderChoice(
    val folder: String,
    val name: String,
    val look: FolderLook,
)

public sealed interface ListsDialog {
    /** Create a list under [parent], or edit list [editing]. */
    public data class Editor(
        val draft: ListDraft,
        val parent: ListId? = null,
        val editing: ListId? = null,
        /** The shared folder of the list (ADR-0032). */
        val folder: String = "",
    ) : ListsDialog

    /** "Move to…": [targets] start with the top level (a null id, empty name). */
    public data class Move(
        val list: ListId,
        val name: String,
        val targets: List<MoveTarget>,
        val recent: List<ListId> = emptyList(),
        val folder: String = "",
    ) : ListsDialog

    public data class ConfirmDelete(
        val list: ListId,
        val name: String,
        val subLists: Int,
        val tasks: Int,
        val folder: String = "",
    ) : ListsDialog
}

/** Immutable UI state of the list overview (AGENTS.md §4.2). */
public data class ListsUiState(
    val favorites: List<ListRow> = emptyList(),
    val tree: List<ListRow> = emptyList(),
    val sync: SyncStatus = SyncStatus.NEVER,
    val dialog: ListsDialog? = null,
    /** The folders of the merged overview (ADR-0032); empty with one folder. */
    val folders: List<FolderChoice> = emptyList(),
)

/** One shared folder that the overview shows (ADR-0032). */
public data class FolderSource(
    val session: SessionState.Connected,
    /** Name and look for the marks of the merged overview. */
    val name: String = "",
    val look: FolderLook? = null,
) {
    val folder: String get() = session.account.localId
}

/**
 * The list overview: favorites and the list trees of one or more shared folders (ADR-0032).
 * Rows and dialogs carry their folder; actions go to that folder's session.
 */
public class ListsViewModel(
    private val sources: List<FolderSource>,
    private val preferences: ViewPreferences,
    clock: Clock,
    private val timeZone: () -> TimeZone = { TimeZone.currentSystemDefault() },
    /** The time for the open counts: a repeating task counts once it is due (#23). */
    ticker: Flow<Instant> = minuteTicker(clock),
) : ViewModel() {
    /** The overview of one shared folder. */
    public constructor(
        session: SessionState.Connected,
        preferences: ViewPreferences,
        clock: Clock,
        timeZone: () -> TimeZone = { TimeZone.currentSystemDefault() },
        ticker: Flow<Instant> = minuteTicker(clock),
    ) : this(listOf(FolderSource(session)), preferences, clock, timeZone, ticker)

    init {
        require(sources.isNotEmpty()) { "The overview needs at least one folder" }
    }

    /** Marks only when the overview shows more than one folder (ADR-0032). */
    private val choices: List<FolderChoice> =
        if (sources.size > 1) {
            sources.mapNotNull { source -> source.look?.let { FolderChoice(source.folder, source.name, it) } }
        } else {
            emptyList()
        }

    private val collapsed = MutableStateFlow<Set<ListId>>(emptySet())
    private val dialog = MutableStateFlow<ListsDialog?>(null)
    private val syncing = MutableStateFlow(false)

    /** Each folder's view and last sync outcome, in folder order. */
    private val folders =
        combine(
            sources.map { source ->
                combine(source.session.coordinator.view, source.session.coordinator.lastOutcome, ::Pair)
            },
        ) {
            it.toList()
        }

    public val state: StateFlow<ListsUiState> =
        combine(folders, collapsed, dialog, syncing, ticker) { states, closed, openDialog, running, now ->
            val zone = timeZone()
            val parts =
                sources.zip(states) { source, (view, outcome) ->
                    FolderPart(
                        source,
                        view,
                        outcome,
                        choices.firstOrNull { it.folder == source.folder },
                        openTasks(view, now, zone),
                    )
                }
            ListsUiState(
                favorites =
                    parts
                        .flatMap {
                            it.favoriteRows()
                        }.sortedWith(compareBy({ it.name.lowercase() }, { it.folder }, { it.id.value })),
                tree = parts.flatMap { it.treeRows(closed) },
                sync = if (running) SyncStatus.RUNNING else worst(parts.map { syncStatus(it.outcome, false) }),
                dialog = openDialog,
                folders = choices,
            )
        }.stateIn(viewModelScope, SharingStarted.Eagerly, ListsUiState())

    public val events: Events = Events()

    /** The source of [folder], else the folder that has list [id], else the first one. */
    private fun source(
        folder: String?,
        id: ListId? = null,
    ): FolderSource =
        sources.firstOrNull { it.folder == folder }
            ?: id?.let { list -> sources.firstOrNull { list in it.session.coordinator.view.value.lists } }
            ?: sources.first()

    /** User actions, grouped to keep each class small. [folder] null: the folder that has the list. */
    public inner class Events internal constructor() {
        public fun onToggleExpanded(id: ListId) {
            collapsed.update { if (id in it) it - id else it + id }
        }

        public fun onToggleFavorite(row: ListRow) {
            val session = source(row.folder.ifEmpty { null }, row.id).session
            viewModelScope.launch { session.commands.lists.setFavorite(session.account.userId, row.id, !row.favorite) }
        }

        /** Syncs every folder of the overview. */
        public fun onSync() {
            viewModelScope.launch {
                syncing.value = true
                sources.forEach { it.session.coordinator.sync(SyncTrigger.MANUAL) }
                syncing.value = false
            }
        }

        public fun onCreate(
            parent: ListId? = null,
            folder: String? = null,
        ) {
            dialog.value = ListsDialog.Editor(ListDraft(""), parent = parent, folder = source(folder, parent).folder)
        }

        public fun onEdit(
            id: ListId,
            folder: String? = null,
        ) {
            val source = source(folder, id)
            val list = source.session.coordinator.view.value.lists[id] ?: return
            dialog.value =
                ListsDialog.Editor(
                    ListDraft(list.name, list.emoji, list.color, list.kind),
                    editing = id,
                    folder = source.folder,
                )
        }

        /** "Move to" offers only lists of the same folder: lists cannot move between folders. */
        public fun onMove(
            id: ListId,
            folder: String? = null,
        ) {
            val source = source(folder, id)
            val lists = source.session.coordinator.view.value.lists
            val list = lists[id] ?: return
            viewModelScope.launch {
                val recent = preferences.recentMoveTargets.first()
                dialog.value = ListsDialog.Move(id, list.name, moveTargets(lists, id), recent, source.folder)
            }
        }

        public fun onDelete(
            id: ListId,
            folder: String? = null,
        ) {
            val source = source(folder, id)
            val view = source.session.coordinator.view.value
            val list = view.lists[id] ?: return
            val subtree = subtreeOf(view.lists, id)
            dialog.value =
                ListsDialog.ConfirmDelete(
                    id,
                    list.name,
                    subtree.size - 1,
                    view.tasks.values.count { it.listId in subtree },
                    source.folder,
                )
        }

        public fun onDismissDialog() {
            dialog.value = null
        }

        /** Saves the editor. [folder]: the folder a new list goes into, chosen in the merged overview (ADR-0032). */
        public fun onSave(
            draft: ListDraft,
            folder: String? = null,
        ) {
            val editor = dialog.value as? ListsDialog.Editor ?: return
            if (draft.name.isBlank()) return
            dialog.value = null
            val commands = source(folder ?: editor.folder).session.commands
            viewModelScope.launch {
                val editing = editor.editing
                if (editing == null) {
                    commands.lists.create(draft, editor.parent)
                    editor.parent?.let { parent -> collapsed.update { it - parent } }
                } else {
                    commands.lists.update(editing, draft)
                }
            }
        }

        public fun onMoveTo(parent: ListId?) {
            val move = dialog.value as? ListsDialog.Move ?: return
            dialog.value = null
            val commands = source(move.folder).session.commands
            viewModelScope.launch {
                // The dialog offers only valid targets, so a refusal means a concurrent change.
                if (commands.lists.move(move.list, parent) == MoveResult.MOVED) {
                    parent?.let { p -> collapsed.update { it - p } }
                    parent?.let { preferences.addRecentMoveTarget(it) }
                }
            }
        }

        public fun onConfirmDelete() {
            val delete = dialog.value as? ListsDialog.ConfirmDelete ?: return
            dialog.value = null
            val commands = source(delete.folder).session.commands
            viewModelScope.launch { commands.lists.delete(delete.list) }
        }
    }
}

/** One folder's part of the overview. */
private class FolderPart(
    val source: FolderSource,
    val view: RepositoryView,
    val outcome: SyncOutcome?,
    private val mark: FolderChoice?,
    /** Open tasks per list. */
    private val open: Map<ListId, Int>,
) {
    private val favorites = view.favorites[source.session.account.userId].orEmpty()

    fun favoriteRows(): List<ListRow> =
        favoriteRows(view, favorites, open).map { it.copy(folder = source.folder, mark = mark) }

    fun treeRows(collapsed: Set<ListId>): List<ListRow> =
        treeRows(view, collapsed, favorites, open).map { it.copy(folder = source.folder, mark = mark) }
}

/** The state that needs attention most, for the sync line of several folders. */
private fun worst(states: List<SyncStatus>): SyncStatus =
    states.minByOrNull { SYNC_ATTENTION.indexOf(it) } ?: SyncStatus.NEVER

private val SYNC_ATTENTION =
    listOf(
        SyncStatus.RUNNING,
        SyncStatus.FAILED,
        SyncStatus.POWER_SAVE,
        SyncStatus.ON_BATTERY,
        SyncStatus.MANUAL_ONLY,
        SyncStatus.NEVER,
        SyncStatus.UP_TO_DATE,
    )

private val listOrder = compareBy<TaskList>({ it.sortKey }, { it.name.lowercase() }, { it.id.value })

private fun children(
    lists: Map<ListId, TaskList>,
    parent: ListId?,
) = lists.values.filter { it.parentId == parent }.sortedWith(listOrder)

/**
 * Open tasks per list: one-time tasks that are not done, and repeating tasks that are due
 * today or overdue (#23). The same rule as the list detail and the widgets: Scheduler.isOpen.
 */
private fun openTasks(
    view: RepositoryView,
    now: Instant,
    timeZone: TimeZone,
): Map<ListId, Int> =
    view.tasks.values
        .filter { Scheduler.isOpen(it, view.completions, now, timeZone) }
        .groupingBy { it.listId }
        .eachCount()

private fun treeRows(
    view: RepositoryView,
    collapsed: Set<ListId>,
    favorites: Set<ListId>,
    open: Map<ListId, Int>,
): List<ListRow> {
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
    open: Map<ListId, Int>,
): List<ListRow> =
    favorites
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
