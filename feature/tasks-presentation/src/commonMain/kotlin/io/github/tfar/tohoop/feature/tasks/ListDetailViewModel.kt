package io.github.tfar.tohoop.feature.tasks

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tfar.tohoop.core.data.AddAttachmentResult
import io.github.tfar.tohoop.core.data.OpenAttachmentResult
import io.github.tfar.tohoop.core.data.PlaceResult
import io.github.tfar.tohoop.core.data.SessionState
import io.github.tfar.tohoop.core.data.SyncTrigger
import io.github.tfar.tohoop.core.data.TagDraft
import io.github.tfar.tohoop.core.data.TaskDraft
import io.github.tfar.tohoop.core.data.ViewPreferences
import io.github.tfar.tohoop.core.data.minuteTicker
import io.github.tfar.tohoop.core.model.Attachment
import io.github.tfar.tohoop.core.model.AttachmentId
import io.github.tfar.tohoop.core.model.Effort
import io.github.tfar.tohoop.core.model.GrocerySection
import io.github.tfar.tohoop.core.model.ListId
import io.github.tfar.tohoop.core.model.PickedFile
import io.github.tfar.tohoop.core.model.PriceInput
import io.github.tfar.tohoop.core.model.QuickAddPart
import io.github.tfar.tohoop.core.model.QuickAddResult
import io.github.tfar.tohoop.core.model.Recurrence
import io.github.tfar.tohoop.core.model.Reminder
import io.github.tfar.tohoop.core.model.Rotation
import io.github.tfar.tohoop.core.model.SortMode
import io.github.tfar.tohoop.core.model.TagId
import io.github.tfar.tohoop.core.model.TagKind
import io.github.tfar.tohoop.core.model.TaskId
import io.github.tfar.tohoop.core.model.TimeEntry
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant

/** One list: its tasks, sub-lists or flat view, sort, tag filter and the task editor. */
public class ListDetailViewModel(
    private val session: SessionState.Connected,
    private val listId: ListId,
    private val preferences: ViewPreferences,
    private val clock: Clock,
    private val timeZone: () -> TimeZone = { TimeZone.currentSystemDefault() },
    /** Emits the current time. Overdue labels update with it. Tests pass a fixed flow. */
    ticker: Flow<Instant> = minuteTicker(clock),
) : ViewModel() {
    private val local = MutableStateFlow(LocalState())

    /** Number of milestone bursts so far: each burst gets a new id. */
    private var celebrations = 0

    public val state: StateFlow<ListDetailUiState> =
        combine(
            session.coordinator.view,
            preferences.flatOverrides,
            preferences.recentMoveTargets,
            local,
            ticker,
        ) { view, overrides, recent, localState, now ->
            ListDetailBuilder(
                view,
                listId,
                overrides[listId],
                localState,
                recent,
                now,
                timeZone(),
                session.account.userId,
            ).build()
        }.stateIn(viewModelScope, SharingStarted.Eagerly, ListDetailUiState())

    private val syncingState = MutableStateFlow(false)

    /** True while a pull-to-sync runs. */
    public val syncing: StateFlow<Boolean> = syncingState.asStateFlow()

    /** Whether the user has a change of this session to undo or to redo (ADR-0036). */
    public val undo: StateFlow<UndoUiState> =
        combine(session.coordinator.undoable, session.coordinator.redoable) { undoable, redoable ->
            UndoUiState(canUndo = undoable != null, canRedo = redoable)
        }.stateIn(viewModelScope, SharingStarted.Eagerly, UndoUiState())

    public val tasks: TaskEvents = TaskEvents()
    public val editor: EditorEvents = EditorEvents()
    public val view: ViewEvents = ViewEvents()
    public val notifications: NotificationEvents = NotificationEvents()
    public val attachments: AttachmentEvents = AttachmentEvents()
    public val tree: TreeEvents = TreeEvents()
    public val move: MoveEvents = MoveEvents()
    public val postpone: PostponeEvents = PostponeEvents()
    public val household: HouseholdEvents = HouseholdEvents()

    /** The chore time tracker (ADR-0053). */
    public val time: TimeEvents = TimeEvents()

    /** Photos whose thumbnail was asked for, so each loads once (ADR-0052). */
    private val requestedPhotos = mutableSetOf<AttachmentId>()

    init {
        // Rows show the first photo of a task as a small thumbnail (ADR-0052).
        viewModelScope.launch {
            session.coordinator.view.collect { view ->
                view.tasks.values
                    .filter { it.listId == listId }
                    .mapNotNull { task -> task.attachments.firstOrNull { it.hasThumbnail }?.let { task.id to it.id } }
                    .filter { (_, photo) -> requestedPhotos.add(photo) }
                    .forEach { (task, _) -> attachments.loadThumbnails(task) }
            }
        }
    }

    private val commands get() = session.commands

    /** Adding, checking and opening tasks. */
    public inner class TaskEvents internal constructor() {
        public fun onNewTitleChange(title: String) {
            // A cleared field starts fresh: earlier "keep as text" choices end.
            local.update {
                it.copy(newTaskTitle = title, quickAddIgnored = if (title.isBlank()) emptySet() else it.quickAddIgnored)
            }
        }

        /** Adds the typed task at the end of the list, in the quick add syntax (ADR-0030). */
        public fun onAdd() {
            val list = session.coordinator.view.value.lists[listId] ?: return
            val parsed = quickAdd(list, local.value, clock.now().toLocalDateTime(timeZone()).date)
            add(parsed)
        }

        /** Adds a suggested earlier title at once, as it is. */
        public fun onSuggestion(title: String) {
            add(QuickAddResult(title))
        }

        /** Spoken text replaces an empty field or goes after the typed text. */
        public fun onSpoken(text: String) {
            local.update {
                it.copy(
                    newTaskTitle =
                        listOf(it.newTaskTitle.trim(), text.trim())
                            .filter { s ->
                                s.isNotEmpty()
                            }.joinToString(" "),
                )
            }
        }

        /** Keeps a recognized part of the typed title as plain text (ADR-0030). */
        public fun onKeepAsText(part: QuickAddPart) {
            local.update { it.copy(quickAddIgnored = it.quickAddIgnored + part) }
        }

        private fun add(item: QuickAddResult) {
            if (item.title.isBlank()) return
            local.update { it.copy(newTaskTitle = "", quickAddIgnored = emptySet()) }
            // With an active tag filter, a new task gets that tag, so it stays visible.
            val filter = local.value.tagFilter
            viewModelScope.launch { commands.quickAdd.add(listId, listOf(item), extraTag = filter) }
        }

        /** Swipe to delete. The task disappears at once; undo can bring it back (ADR-0019). */
        public fun onDelete(id: TaskId) {
            viewModelScope.launch { commands.tasks.delete(id) }
        }

        /** Drag to reorder in the manual order: [id] goes between [previous] and [next]. */
        public fun onMove(
            id: TaskId,
            previous: TaskId?,
            next: TaskId?,
        ) {
            viewModelScope.launch { commands.tasks.move(id, previous, next) }
        }

        /** A one-time task flips its done state. A repeating task records a completion (ADR-0011). */
        public fun onToggleDone(row: TaskRow) {
            viewModelScope.launch {
                celebrating(row.id) {
                    if (row.schedule != null) {
                        commands.completions.complete(row.id)
                    } else {
                        commands.tasks.setDone(row.id, !row.done)
                    }
                }
            }
        }

        public fun onOpen(id: TaskId) {
            local.update {
                it.copy(
                    editing = id,
                    editorDraft = null,
                    recurrenceDraft = null,
                    newTagName = "",
                    newSubTaskTitle = "",
                    attachmentNotice = null,
                )
            }
            attachments.loadThumbnails(id)
        }

        /** Deletes done tasks in the lists shown: this list, and its sub-lists in the flat view. */
        public fun onRemoveDone() {
            val lists = if (state.value.flat) subtreeOf(session.coordinator.view.value, listId) else setOf(listId)
            viewModelScope.launch { commands.tasks.deleteDone(lists) }
        }
    }

    /** Reminder, section, effort, price and rotation of a task (ADR-0044 to ADR-0052). */
    public inner class HouseholdEvents internal constructor() {
        /** My own reminder; null removes it (ADR-0044). */
        public fun onReminder(
            id: TaskId,
            reminder: Reminder?,
        ) {
            viewModelScope.launch { commands.household.setReminder(id, reminder) }
        }

        public fun onSection(
            id: TaskId,
            section: GrocerySection?,
        ) {
            viewModelScope.launch { commands.household.setSection(id, section) }
        }

        public fun onEffort(
            id: TaskId,
            effort: Effort?,
        ) {
            viewModelScope.launch { commands.household.setEffort(id, effort) }
        }

        /** The typed price; empty removes it, anything that is no price is ignored (ADR-0052). */
        public fun onPrice(
            id: TaskId,
            text: String,
        ) {
            val price = if (text.isBlank()) null else PriceInput.parse(text) ?: return
            viewModelScope.launch { commands.household.setPrice(id, price) }
        }

        public fun onRotation(
            id: TaskId,
            rotation: Rotation?,
        ) {
            viewModelScope.launch { commands.household.setRotation(id, rotation?.takeIf { it.people.isNotEmpty() }) }
        }
    }

    /** Start a timer on a row; fix or delete a timed stretch in the editor (ADR-0053). */
    public inner class TimeEvents internal constructor() {
        /** Starts my timer on [id]; a timer on another task stops (ADR-0053 rule 1). */
        public fun onStart(id: TaskId) {
            viewModelScope.launch { commands.time.start(id, clock.now()) }
        }

        /** Changes the times of a stretch; an end before the start is ignored (ADR-0053 rule 2). */
        public fun onFix(
            id: TaskId,
            entry: TimeEntry,
            start: Instant,
            end: Instant?,
        ) {
            if (end != null && end < start) return
            viewModelScope.launch { commands.time.fix(id, entry, start, end) }
        }

        public fun onDelete(
            id: TaskId,
            entry: TimeEntry,
        ) {
            viewModelScope.launch { commands.time.delete(id, entry) }
        }
    }

    /** "Skip this time" and "Postpone" (ADR-0040), and the due date of one-time tasks (ADR-0041). */
    public inner class PostponeEvents internal constructor() {
        /** Sets or, with null, removes the due date of the one-time task [id] (ADR-0041). */
        public fun onDueChange(
            id: TaskId,
            date: LocalDate?,
        ) {
            viewModelScope.launch { commands.tasks.setDue(id, date) }
        }

        /** Skips the open occurrence of the repeating task [id] (ADR-0040). Undo brings it back. */
        public fun onSkip(id: TaskId) {
            viewModelScope.launch { commands.completions.skip(id, clock.now(), timeZone()) }
        }

        /** Moves the open occurrence of [id] to [days] days from today, for "Tomorrow" and "In 3 days". */
        public fun onPostpone(
            id: TaskId,
            days: Int,
        ) {
            val zone = timeZone()
            val today = clock.now().toLocalDateTime(zone).date
            onPostponeTo(id, today.plus(DatePeriod(days = days)))
        }

        /** Moves the open occurrence of [id] to [date], from "Pick a date" (ADR-0040). */
        public fun onPostponeTo(
            id: TaskId,
            date: LocalDate,
        ) {
            val oneTime =
                session.coordinator.view.value.tasks[id]
                    ?.recurrence == null
            viewModelScope.launch {
                // A one-time task gets a new due date (ADR-0040 rule 6).
                if (oneTime) {
                    commands.tasks.setDue(id, date, postponed = true)
                } else {
                    commands.completions.postponeTo(id, date, clock.now(), timeZone())
                }
            }
        }
    }

    /** The task editor dialog. */
    public inner class EditorEvents internal constructor() {
        public fun onDraftChange(draft: TaskDraft) {
            local.update { it.copy(editorDraft = draft) }
        }

        public fun onToggleTag(choice: TagChoice) {
            val id = local.value.editing ?: return
            viewModelScope.launch { commands.tasks.setTagged(id, choice.tag.id, !choice.selected) }
        }

        public fun onNewTagNameChange(name: String) {
            local.update { it.copy(newTagName = name) }
        }

        public fun onNewTagKindChange(kind: TagKind) {
            local.update { it.copy(newTagKind = kind) }
        }

        /** Creates the typed tag and adds it to the open task. */
        public fun onCreateTag() {
            val id = local.value.editing
            val name = local.value.newTagName.trim()
            if (id == null || name.isEmpty()) return
            local.update { it.copy(newTagName = "") }
            viewModelScope.launch {
                val tag = commands.tags.create(TagDraft(name, local.value.newTagKind))
                commands.tasks.setTagged(id, tag, true)
            }
        }

        public fun onRecurrenceChange(draft: RecurrenceDraft) {
            local.update { it.copy(recurrenceDraft = draft) }
        }

        /** Saves text and recurrence. An invalid interval keeps the stored recurrence. */
        public fun onSave() {
            val editor = state.value.editor ?: return
            // Read unsaved edits from the local state: the derived state may not show them yet.
            val edits = local.value
            val draft = edits.editorDraft ?: editor.draft
            val recurrence = edits.recurrenceDraft ?: editor.recurrence
            local.update { it.copy(editing = null, editorDraft = null, recurrenceDraft = null) }
            if (draft.title.isBlank()) return
            val stored =
                session.coordinator.view.value.tasks[editor.id]
                    ?.recurrence
            val today = clock.now().toLocalDateTime(timeZone()).date
            viewModelScope.launch {
                commands.tasks.update(editor.id, draft)
                val wanted = recurrence.toRecurrence(stored, today) ?: return@launch
                if (wanted.value != stored) commands.completions.setRecurrence(editor.id, wanted.value)
            }
        }

        /** Undoes a completion made by mistake. */
        public fun onUndo(entry: HistoryEntry) {
            if (!entry.canUndo) return
            viewModelScope.launch { commands.completions.revoke(entry.id) }
        }

        public fun onDelete() {
            val id = local.value.editing ?: return
            local.update { it.copy(editing = null, editorDraft = null) }
            viewModelScope.launch { commands.tasks.delete(id) }
        }

        public fun onDismiss() {
            local.update { it.copy(editing = null, editorDraft = null, recurrenceDraft = null) }
        }
    }

    /** View options: flat view, sort mode and tag filter. */
    public inner class ViewEvents internal constructor() {
        /** Flips the flat view on this device only. */
        public fun onToggleFlat() {
            val current = state.value
            viewModelScope.launch {
                val wanted = !current.flat
                preferences.setFlatOverride(listId, wanted.takeIf { it != current.sharedFlat })
            }
        }

        /** Makes the current flat setting the shared default for everyone. */
        public fun onShareFlat() {
            val flat = state.value.flat
            viewModelScope.launch {
                commands.lists.setShowFlat(listId, flat)
                preferences.setFlatOverride(listId, null)
            }
        }

        /** Shared for everyone: hide done tasks; repeating tasks return when due (ADR-0021). */
        public fun onHideDone(hide: Boolean) {
            viewModelScope.launch { commands.lists.setHideDone(listId, hide) }
        }

        public fun onSortMode(mode: SortMode) {
            viewModelScope.launch { commands.lists.setDefaultSort(listId, mode) }
        }

        /** Shared: the order runs the other way (ADR-0039). */
        public fun onSortReversed(reversed: Boolean) {
            viewModelScope.launch { commands.lists.setSortReversed(listId, reversed) }
        }

        /** Pull to sync. */
        public fun onPullToSync() {
            if (syncingState.value) return
            syncingState.value = true
            viewModelScope.launch {
                try {
                    session.coordinator.sync(SyncTrigger.MANUAL)
                } finally {
                    syncingState.value = false
                }
            }
        }

        /** Undoes the user's newest change of this session (ADR-0036). */
        public fun onUndo() {
            viewModelScope.launch { session.coordinator.undo() }
        }

        /** Applies the newest undone change again (ADR-0036). */
        public fun onRedo() {
            viewModelScope.launch { session.coordinator.redo() }
        }

        /** The milestone burst has played; a new screen (for example after rotation) must not repeat it. */
        public fun onCelebrated() {
            local.update { it.copy(celebration = null) }
        }

        public fun onFilter(tag: TagId?) {
            local.update { it.copy(tagFilter = tag) }
        }
    }

    /**
     * Sub-tasks and the manual order (ADR-0022). The same actions serve drag, screen reader
     * actions and keyboard shortcuts (AGENTS.md §7.4).
     */
    public inner class TreeEvents internal constructor() {
        /** Shows or hides the sub-tasks of [id] on this device. */
        public fun onToggleSubTasks(id: TaskId) {
            local.update { it.copy(collapsed = if (id in it.collapsed) it.collapsed - id else it.collapsed + id) }
        }

        /** One place up among its siblings, in the manual order. */
        public fun onMoveUp(row: TaskRow) {
            val siblings = siblingsOf(row) ?: return
            val index = siblings.indexOf(row.id)
            if (index <= 0) return
            viewModelScope.launch { commands.tasks.move(row.id, siblings.getOrNull(index - 2), siblings[index - 1]) }
        }

        /** One place down among its siblings, in the manual order. */
        public fun onMoveDown(row: TaskRow) {
            val siblings = siblingsOf(row) ?: return
            val index = siblings.indexOf(row.id)
            if (index < 0 || index >= siblings.lastIndex) return
            viewModelScope.launch { commands.tasks.move(row.id, siblings[index + 1], siblings.getOrNull(index + 2)) }
        }

        /** Makes [row] a sub-task of the task above it. */
        public fun onNest(row: TaskRow) {
            val parent = row.nestTarget ?: return
            viewModelScope.launch { commands.taskTree.nest(row.id, parent) }
        }

        /** Moves a sub-task out, directly after its parent. */
        public fun onUnnest(row: TaskRow) {
            if (row.parentId == null) return
            viewModelScope.launch { commands.taskTree.unnest(row.id) }
        }

        public fun onNewSubTaskTitleChange(title: String) {
            local.update { it.copy(newSubTaskTitle = title) }
        }

        /** Adds the typed sub-task to the task in the editor. */
        public fun onAddSubTask() {
            val parent = local.value.editing ?: return
            val title = local.value.newSubTaskTitle.trim()
            if (title.isEmpty()) return
            local.update { it.copy(newSubTaskTitle = "") }
            viewModelScope.launch { commands.taskTree.addSubTask(parent, TaskDraft(title)) }
        }

        /** Checks or unchecks a sub-task in the editor. */
        public fun onToggleSubTaskDone(line: SubTaskLine) {
            viewModelScope.launch { celebrating(line.id) { commands.tasks.setDone(line.id, !line.done) } }
        }

        /** The ids of [row] and its siblings in display order, or null if reordering is off. */
        private fun siblingsOf(row: TaskRow): List<TaskId>? {
            val current = state.value
            val section =
                current.sections
                    .firstOrNull { s -> s.tasks.any { it.id == row.id } }
                    ?.takeIf { current.canReorder && it.title != SectionTitle.Done }
            return section?.tasks?.filter { it.parentId == row.parentId }?.map { it.id }
        }
    }

    /** Files attached to the task in the editor (ADR-0029). */
    public inner class AttachmentEvents internal constructor() {
        private val store get() = session.attachments
        private var openRequests = 0

        /** Adds a picked, taken or dropped file to the task in the editor. */
        public fun onAdd(file: PickedFile) {
            val task = local.value.editing ?: return
            local.update { it.copy(attachmentNotice = AttachmentNotice.ADDING) }
            viewModelScope.launch {
                val notice =
                    when (val result = store.add(task, file)) {
                        is AddAttachmentResult.Added -> {
                            loadThumbnails(task)
                            null
                        }

                        AddAttachmentResult.TooLarge -> {
                            AttachmentNotice.TOO_LARGE
                        }

                        AddAttachmentResult.Unreadable -> {
                            AttachmentNotice.UNREADABLE
                        }
                    }
                local.update { it.copy(attachmentNotice = notice) }
            }
        }

        /** Downloads the file if needed and asks the screen to open it. */
        public fun onOpen(attachment: Attachment) {
            viewModelScope.launch {
                when (val result = store.open(attachment)) {
                    is OpenAttachmentResult.Ready -> {
                        val request = OpenFileRequest(++openRequests, result.path, attachment.mimeType)
                        local.update { it.copy(openFile = request, attachmentNotice = null) }
                    }

                    OpenAttachmentResult.NotYetAvailable -> {
                        local.update { it.copy(attachmentNotice = AttachmentNotice.NOT_YET_AVAILABLE) }
                    }

                    OpenAttachmentResult.Offline -> {
                        local.update { it.copy(attachmentNotice = AttachmentNotice.OFFLINE) }
                    }
                }
            }
        }

        /** The screen handled the open request. [opened] is false if no app could open the file. */
        public fun onOpened(opened: Boolean) {
            local.update { it.copy(openFile = null, attachmentNotice = if (opened) null else AttachmentNotice.NO_APP) }
        }

        /** Removes the attachment from the task in the editor. Undo brings it back. */
        public fun onRemove(attachment: Attachment) {
            val task = local.value.editing ?: return
            viewModelScope.launch { store.remove(task, attachment) }
        }

        /** Loads the thumbnails of [task]'s pictures: from this device or the server. */
        internal fun loadThumbnails(task: TaskId) {
            val pending =
                session.coordinator.view.value.tasks[task]
                    ?.attachments
                    .orEmpty()
                    .filter { it.hasThumbnail && it.id !in local.value.thumbnails }
            pending.forEach { attachment ->
                viewModelScope.launch {
                    store.thumbnail(attachment)?.let { bytes ->
                        local.update { it.copy(thumbnails = it.thumbnails + (attachment.id to Thumbnail(bytes))) }
                    }
                }
            }
        }
    }

    /** "Move to…" another list (ADR-0022). */
    public inner class MoveEvents internal constructor() {
        public fun onOpen(id: TaskId) {
            local.update { it.copy(moving = id, editing = null, editorDraft = null, recurrenceDraft = null) }
        }

        public fun onPick(list: ListId?) {
            val id = local.value.moving ?: return
            local.update { it.copy(moving = null) }
            if (list == null) return
            viewModelScope.launch {
                if (commands.taskTree.moveToList(id, list) == PlaceResult.DONE) preferences.addRecentMoveTarget(list)
            }
        }

        public fun onDismiss() {
            local.update { it.copy(moving = null) }
        }
    }

    /** The daily summary settings of this list (ADR-0013). */
    public inner class NotificationEvents internal constructor() {
        public fun onOpen() {
            local.update { it.copy(notificationsOpen = true) }
        }

        public fun onClose() {
            local.update { it.copy(notificationsOpen = false) }
        }

        /** The shared setting for everyone. */
        public fun onSetShared(notify: Boolean) {
            viewModelScope.launch { commands.notifications.setListNotify(listId, notify) }
        }

        /** My override. Null follows the shared setting. */
        public fun onSetMine(notify: Boolean?) {
            viewModelScope.launch { commands.notifications.setMyOverride(listId, notify) }
        }

        public fun onSetTime(time: LocalTime) {
            viewModelScope.launch { commands.notifications.setMySummaryTime(time) }
        }
    }

    /**
     * Runs [check] on [task]. If it checks the task, the row keeps its place for [LINGER], so
     * the pop and strike-through are seen. Starts a celebration if it reached a milestone
     * (ADR-0023).
     */
    private suspend fun celebrating(
        task: TaskId,
        check: suspend () -> Unit,
    ) {
        val before = session.coordinator.view.value
        val checking = before.tasks[task]?.let { it.recurrence != null || !it.done } == true
        if (checking) {
            local.update { it.copy(lingering = it.lingering + task) }
            viewModelScope.launch {
                delay(LINGER)
                local.update { it.copy(lingering = it.lingering - task) }
            }
        }
        check()
        val scope = if (state.value.flat) subtreeOf(before, listId) else setOf(listId)
        val milestone = Milestones(scope, clock.now(), timeZone()).reached(task, before, session.coordinator.view.value)
        if (milestone != null) {
            val anchor = if (milestone == Milestone.SUB_TASKS) before.tasks[task]?.parentId ?: task else task
            celebrations += 1
            local.update { it.copy(celebration = CelebrationUi(celebrations, milestone, anchor)) }
        }
    }
}

/** UI-only state of the screen. */
internal data class LocalState(
    val newTaskTitle: String = "",
    val tagFilter: TagId? = null,
    val editing: TaskId? = null,
    /** Unsaved edits. Null means "show the stored values". */
    val editorDraft: TaskDraft? = null,
    val recurrenceDraft: RecurrenceDraft? = null,
    val newTagName: String = "",
    val newTagKind: TagKind = TagKind.SHOP,
    val notificationsOpen: Boolean = false,
    /** Parents whose sub-tasks are hidden on this device (ADR-0022). */
    val collapsed: Set<TaskId> = emptySet(),
    /** The task in the "Move to…" sheet. */
    val moving: TaskId? = null,
    val newSubTaskTitle: String = "",
    /** The newest milestone burst (ADR-0023). */
    val celebration: CelebrationUi? = null,
    /** Tasks checked a moment ago: they keep their place for [LINGER] (ADR-0023). */
    val lingering: Set<TaskId> = emptySet(),
    /** Recognized parts that the person keeps as plain text (ADR-0030). */
    val quickAddIgnored: Set<QuickAddPart> = emptySet(),
    /** Loaded thumbnails of the open task's attachments (ADR-0029). */
    val thumbnails: Map<AttachmentId, Thumbnail> = emptyMap(),
    val attachmentNotice: AttachmentNotice? = null,
    val openFile: OpenFileRequest? = null,
)

/** How long a checked row keeps its place before it moves to "Done" or hides. */
internal val LINGER = 800.milliseconds

/** Wrapper so that "no recurrence" (null) differs from "invalid input". */
internal data class RecurrenceChoice(
    val value: Recurrence?,
)

/**
 * The recurrence for this draft, or null if the input is invalid. A fixed schedule or a week
 * rhythm starts on the chosen date, else on the stored one, else [today] (ADR-0042).
 */
internal fun RecurrenceDraft.toRecurrence(
    stored: Recurrence?,
    today: LocalDate,
): RecurrenceChoice? {
    val n = count.trim().toIntOrNull()?.takeIf { countValid }
    val start = anchor ?: stored.anchorOrNull() ?: today
    val value: Recurrence? =
        when (kind) {
            RepeatKind.NONE -> return RecurrenceChoice(null)
            RepeatKind.AFTER_DONE -> n?.let { floating(it) }
            RepeatKind.EVERY_N_DAYS -> n?.let { fixed(it, start) }
            RepeatKind.WEEKDAYS -> weekdays(start)
        }
    return value?.let(::RecurrenceChoice)
}

private fun RecurrenceDraft.floating(n: Int): Recurrence =
    when (unit) {
        IntervalUnit.DAYS -> Recurrence.Floating(n)
        IntervalUnit.WEEKS -> Recurrence.Floating(n * DAYS_PER_WEEK)
        IntervalUnit.MONTHS -> Recurrence.Floating.months(n)
    }

private fun RecurrenceDraft.fixed(
    n: Int,
    start: LocalDate,
): Recurrence =
    when (unit) {
        IntervalUnit.DAYS -> Recurrence.EveryNDays(n, start)
        IntervalUnit.WEEKS -> Recurrence.EveryNDays(n * DAYS_PER_WEEK, start)
        IntervalUnit.MONTHS -> Recurrence.EveryNDays.months(n, start)
    }

/** Every week needs no start; a rhythm of N weeks counts from the start's week. */
private fun RecurrenceDraft.weekdays(start: LocalDate): Recurrence? {
    val every = weeks.trim().toIntOrNull()?.takeIf { weeksValid } ?: return null
    return weekdays.takeIf { it.isNotEmpty() }?.let { Recurrence.Weekdays(it, every, start.takeIf { every > 1 }) }
}

private fun Recurrence?.anchorOrNull(): LocalDate? =
    when (this) {
        is Recurrence.EveryNDays -> anchor
        is Recurrence.Weekdays -> anchor
        else -> null
    }

private const val DAYS_PER_WEEK = 7
