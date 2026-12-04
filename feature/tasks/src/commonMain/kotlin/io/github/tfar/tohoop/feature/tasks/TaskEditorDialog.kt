package io.github.tfar.tohoop.feature.tasks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tfar.tohoop.core.model.TagKind
import io.github.tfar.tohoop.core.ui.AppAlertDialog
import io.github.tfar.tohoop.core.ui.IconAction
import io.github.tfar.tohoop.core.ui.resources.ic_add
import io.github.tfar.tohoop.feature.tasks.resources.Res
import io.github.tfar.tohoop.feature.tasks.resources.action_add_tag
import io.github.tfar.tohoop.feature.tasks.resources.editor_notes
import io.github.tfar.tohoop.feature.tasks.resources.editor_quantity
import io.github.tfar.tohoop.feature.tasks.resources.editor_tags
import io.github.tfar.tohoop.feature.tasks.resources.editor_task_title
import io.github.tfar.tohoop.feature.tasks.resources.editor_title
import io.github.tfar.tohoop.feature.tasks.resources.new_tag
import io.github.tfar.tohoop.feature.tasks.resources.tag_kind_general
import io.github.tfar.tohoop.feature.tasks.resources.tag_kind_shop
import kotlinx.coroutines.flow.map
import org.jetbrains.compose.resources.stringResource
import io.github.tfar.tohoop.core.ui.resources.Res as UiRes
import io.github.tfar.tohoop.core.ui.resources.action_cancel as uiCancel
import io.github.tfar.tohoop.core.ui.resources.action_delete as uiDelete
import io.github.tfar.tohoop.core.ui.resources.action_save as uiSave

@Composable
internal fun TaskEditorDialog(
    editor: TaskEditor,
    viewModel: ListDetailViewModel,
) {
    val events = viewModel.editor
    val today by viewModel.state.map { it.today }.collectAsStateWithLifecycle(null)
    AppAlertDialog(
        onDismissRequest = events::onDismiss,
        title = { Text(stringResource(Res.string.editor_title)) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()).fileDropTarget(viewModel.attachments::onAdd),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                DraftFields(editor, events)
                MoveButton { viewModel.move.onOpen(editor.id) }
                AttachmentSection(editor, viewModel.attachments)
                editor.parentTitle?.let { ParentNote(it) }
                editor.subTasks?.let { SubTaskSection(editor, it, viewModel.tree) }
                // Sub-tasks do not repeat; their parent resets them (ADR-0022).
                if (editor.parentTitle == null) RecurrenceSection(editor.recurrence, today, events::onRecurrenceChange)
                today?.takeIf { editor.canPostpone }?.let { PostponeButtons(editor.id, it, viewModel.postpone) }
                today?.takeIf { editor.canSetDue }?.let { DueDateSection(editor, it, viewModel.postpone) }
                today?.let { ReminderEditor(editor, it, viewModel.household) }
                today?.let { HouseholdEditor(editor, it, viewModel.household) }
                TimeLogPart(editor.id, editor.household.timeLog, viewModel.time)
                editor.stats?.let { TaskStatsSection(it) }
                HistorySection(editor.history, events::onUndo)
                ActivitySection(editor.details, editor.changes)
                TagChoices(editor, events)
            }
        },
        confirmButton = {
            TextButton(onClick = events::onSave, enabled = editor.draft.title.isNotBlank()) {
                Text(stringResource(UiRes.string.uiSave))
            }
        },
        // Delete is not where Cancel usually sits: it is a separate, red action, and Cancel closes
        // without saving, as in the list dialogs and the native macOS editor.
        dismissButton = {
            Row {
                TextButton(
                    onClick = events::onDelete,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text(stringResource(UiRes.string.uiDelete)) }
                TextButton(onClick = events::onDismiss) { Text(stringResource(UiRes.string.uiCancel)) }
            }
        },
    )
}

@Composable
private fun DraftFields(
    editor: TaskEditor,
    events: ListDetailViewModel.EditorEvents,
) {
    val draft = editor.draft
    OutlinedTextField(
        draft.title,
        { events.onDraftChange(draft.copy(title = it)) },
        label = { Text(stringResource(Res.string.editor_task_title)) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        draft.quantity.orEmpty(),
        { events.onDraftChange(draft.copy(quantity = it)) },
        label = { Text(stringResource(Res.string.editor_quantity)) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        draft.notes,
        { events.onDraftChange(draft.copy(notes = it)) },
        label = { Text(stringResource(Res.string.editor_notes)) },
        minLines = 2,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun TagChoices(
    editor: TaskEditor,
    events: ListDetailViewModel.EditorEvents,
) {
    Text(stringResource(Res.string.editor_tags), style = MaterialTheme.typography.titleSmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        editor.tags.forEach { choice ->
            FilterChip(
                selected = choice.selected,
                onClick = { events.onToggleTag(choice) },
                label = { Text(choice.tag.name) },
                leadingIcon = { TagIcon(choice.tag.kind) },
            )
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            editor.newTagName,
            events::onNewTagNameChange,
            label = { Text(stringResource(Res.string.new_tag)) },
            singleLine = true,
            modifier = Modifier.weight(1f),
        )
        IconAction(
            UiRes.drawable.ic_add,
            stringResource(Res.string.action_add_tag),
            events::onCreateTag,
            enabled = editor.newTagName.isNotBlank(),
        )
    }
    val kinds = listOf(TagKind.SHOP to Res.string.tag_kind_shop, TagKind.GENERAL to Res.string.tag_kind_general)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        kinds.forEach { (kind, label) ->
            FilterChip(
                selected = editor.newTagKind == kind,
                onClick = { events.onNewTagKindChange(kind) },
                label = { Text(stringResource(label)) },
                leadingIcon = { TagIcon(kind) },
            )
        }
    }
}
