package io.github.tfar.tohoop.feature.tasks

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tfar.tohoop.core.data.SessionState
import io.github.tfar.tohoop.core.data.TagDraft
import io.github.tfar.tohoop.core.data.TaskDraft
import io.github.tfar.tohoop.core.data.ViewPreferences
import io.github.tfar.tohoop.core.model.ListId
import io.github.tfar.tohoop.core.model.SortMode
import io.github.tfar.tohoop.core.model.TagId
import io.github.tfar.tohoop.core.model.TagKind
import io.github.tfar.tohoop.core.model.TaskId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** One list: its tasks, sub-lists or flat view, sort, tag filter and the task editor. */
public class ListDetailViewModel(
    private val session: SessionState.Connected,
    private val listId: ListId,
    private val preferences: ViewPreferences,
) : ViewModel() {
    private val local = MutableStateFlow(LocalState())

    public val state: StateFlow<ListDetailUiState> =
        combine(session.coordinator.view, preferences.flatOverrides, local) { view, overrides, localState ->
            ListDetailBuilder(view, listId, overrides[listId], localState).build()
        }.stateIn(viewModelScope, SharingStarted.Eagerly, ListDetailUiState())

    public val tasks: TaskEvents = TaskEvents()
    public val editor: EditorEvents = EditorEvents()
    public val view: ViewEvents = ViewEvents()

    private val commands get() = session.commands

    /** Adding, checking and opening tasks. */
    public inner class TaskEvents internal constructor() {
        public fun onNewTitleChange(title: String) {
            local.update { it.copy(newTaskTitle = title) }
        }

        /** Adds the typed task at the end of the list. */
        public fun onAdd() {
            val title = local.value.newTaskTitle.trim()
            if (title.isEmpty()) return
            local.update { it.copy(newTaskTitle = "") }
            viewModelScope.launch {
                val id = commands.tasks.create(listId, TaskDraft(title))
                // With an active tag filter, a new task gets that tag, so it stays visible.
                local.value.tagFilter?.let { commands.tasks.setTagged(id, it, true) }
            }
        }

        public fun onToggleDone(row: TaskRow) {
            viewModelScope.launch { commands.tasks.setDone(row.id, !row.done) }
        }

        public fun onOpen(id: TaskId) {
            local.update { it.copy(editing = id, editorDraft = null, newTagName = "") }
        }

        /** Deletes done tasks in the lists shown: this list, and its sub-lists in the flat view. */
        public fun onRemoveDone() {
            val lists = if (state.value.flat) subtreeOf(session.coordinator.view.value, listId) else setOf(listId)
            viewModelScope.launch { commands.tasks.deleteDone(lists) }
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

        public fun onSave() {
            val editor = state.value.editor ?: return
            local.update { it.copy(editing = null, editorDraft = null) }
            if (editor.draft.title.isBlank()) return
            viewModelScope.launch { commands.tasks.update(editor.id, editor.draft) }
        }

        public fun onDelete() {
            val id = local.value.editing ?: return
            local.update { it.copy(editing = null, editorDraft = null) }
            viewModelScope.launch { commands.tasks.delete(id) }
        }

        public fun onDismiss() {
            local.update { it.copy(editing = null, editorDraft = null) }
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

        public fun onSortMode(mode: SortMode) {
            viewModelScope.launch { commands.lists.setDefaultSort(listId, mode) }
        }

        public fun onFilter(tag: TagId?) {
            local.update { it.copy(tagFilter = tag) }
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
    val newTagName: String = "",
    val newTagKind: TagKind = TagKind.SHOP,
)
