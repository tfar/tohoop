package io.github.tfar.tohoop.feature.tasks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tfar.tohoop.core.model.TagKind
import io.github.tfar.tohoop.core.ui.IconAction
import io.github.tfar.tohoop.core.ui.ScreenHeader
import io.github.tfar.tohoop.core.ui.resources.ic_add
import io.github.tfar.tohoop.core.ui.resources.ic_close
import io.github.tfar.tohoop.core.ui.resources.ic_delete
import io.github.tfar.tohoop.core.ui.resources.ic_drive_file_move
import io.github.tfar.tohoop.core.ui.resources.ic_more_vert
import io.github.tfar.tohoop.feature.tasks.resources.Res
import io.github.tfar.tohoop.feature.tasks.resources.action_add_tag
import io.github.tfar.tohoop.feature.tasks.resources.action_move_to
import io.github.tfar.tohoop.feature.tasks.resources.editor_group_household
import io.github.tfar.tohoop.feature.tasks.resources.editor_group_organize
import io.github.tfar.tohoop.feature.tasks.resources.editor_group_when
import io.github.tfar.tohoop.feature.tasks.resources.editor_more
import io.github.tfar.tohoop.feature.tasks.resources.editor_notes
import io.github.tfar.tohoop.feature.tasks.resources.editor_quantity
import io.github.tfar.tohoop.feature.tasks.resources.editor_tags
import io.github.tfar.tohoop.feature.tasks.resources.editor_task_title
import io.github.tfar.tohoop.feature.tasks.resources.editor_title
import io.github.tfar.tohoop.feature.tasks.resources.new_tag
import io.github.tfar.tohoop.feature.tasks.resources.tag_kind_general
import io.github.tfar.tohoop.feature.tasks.resources.tag_kind_shop
import kotlinx.coroutines.flow.map
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import io.github.tfar.tohoop.core.ui.resources.Res as UiRes
import io.github.tfar.tohoop.core.ui.resources.action_cancel as uiCancel
import io.github.tfar.tohoop.core.ui.resources.action_delete as uiDelete
import io.github.tfar.tohoop.core.ui.resources.action_save as uiSave

/**
 * The task editor. On a compact window it fills the screen; on a wider one it is a large dialog
 * of at most 640 dp. A header holds Close, Save and a menu with Move to and Delete. The fields
 * are grouped (When, Household, Organize), and the activity is a collapsed timeline at the end.
 * No part has a fixed width, so long text and large font scales wrap instead of squeezing.
 */
@Composable
internal fun TaskEditorDialog(
    editor: TaskEditor,
    viewModel: ListDetailViewModel,
) {
    val events = viewModel.editor
    Dialog(onDismissRequest = events::onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val compact = maxWidth < COMPACT_WIDTH
            Surface(
                modifier =
                    if (compact) {
                        Modifier.fillMaxSize()
                    } else {
                        Modifier
                            .widthIn(
                                max = DIALOG_WIDTH,
                            ).fillMaxWidth(DIALOG_FRACTION)
                            .fillMaxHeight(DIALOG_FRACTION)
                    },
                shape = if (compact) RectangleShape else MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surface,
            ) {
                // The keyboard insets end the editor above the keyboard (AGENTS.md §7.4).
                Column(Modifier.imePadding()) {
                    EditorHeader(editor, viewModel)
                    HorizontalDivider()
                    EditorContent(editor, viewModel, Modifier.weight(1f))
                }
            }
        }
    }
}

/** Close, the title, Save, and a menu with Move to and Delete. */
@Composable
private fun EditorHeader(
    editor: TaskEditor,
    viewModel: ListDetailViewModel,
) {
    val events = viewModel.editor
    var menu by remember { mutableStateOf(false) }
    ScreenHeader(
        title = stringResource(Res.string.editor_title),
        navigation = { IconAction(UiRes.drawable.ic_close, stringResource(UiRes.string.uiCancel), events::onDismiss) },
        actions = {
            TextButton(onClick = events::onSave, enabled = editor.draft.title.isNotBlank()) {
                Text(stringResource(UiRes.string.uiSave))
            }
            Box {
                IconAction(UiRes.drawable.ic_more_vert, stringResource(Res.string.editor_more), { menu = true })
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(Res.string.action_move_to)) },
                        leadingIcon = {
                            Icon(
                                painterResource(UiRes.drawable.ic_drive_file_move),
                                contentDescription = null,
                            )
                        },
                        onClick = {
                            menu = false
                            viewModel.move.onOpen(editor.id)
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(UiRes.string.uiDelete), color = MaterialTheme.colorScheme.error) },
                        leadingIcon = {
                            Icon(
                                painterResource(UiRes.drawable.ic_delete),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                            )
                        },
                        onClick = {
                            menu = false
                            events.onDelete()
                        },
                    )
                }
            }
        },
    )
}

@Composable
private fun EditorContent(
    editor: TaskEditor,
    viewModel: ListDetailViewModel,
    modifier: Modifier,
) {
    val events = viewModel.editor
    val today by viewModel.state.map { it.today }.collectAsStateWithLifecycle(null)
    Column(
        modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .fileDropTarget(viewModel.attachments::onAdd)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            DraftFields(editor, events)
            editor.parentTitle?.let { ParentNote(it) }
        }
        EditorGroup(stringResource(Res.string.editor_group_when)) {
            // Sub-tasks do not repeat; their parent resets them (ADR-0022).
            if (editor.parentTitle == null) RecurrenceSection(editor.recurrence, today, events::onRecurrenceChange)
            today?.takeIf { editor.canPostpone }?.let { PostponeButtons(editor.id, it, viewModel.postpone) }
            today?.takeIf { editor.canSetDue }?.let { DueDateSection(editor, it, viewModel.postpone) }
            today?.let { ReminderEditor(editor, it, viewModel.household) }
        }
        today?.let { day ->
            EditorGroup(
                stringResource(Res.string.editor_group_household),
            ) { HouseholdEditor(editor, day, viewModel.household) }
        }
        EditorGroup(stringResource(Res.string.editor_group_organize)) {
            TagChoices(editor, events)
            editor.subTasks?.let { SubTaskSection(editor, it, viewModel.tree) }
            AttachmentSection(editor, viewModel.attachments)
        }
        TimeGroup(editor.id, editor.household.timeLog, viewModel.time)
        ActivityGroup(editor, today, viewModel)
    }
}

/** A titled group of fields on a tonal card. */
@Composable
internal fun EditorGroup(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.semantics { heading() },
            )
            content()
        }
    }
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

private val COMPACT_WIDTH = 600.dp
private val DIALOG_WIDTH = 640.dp
private const val DIALOG_FRACTION = 0.9f
