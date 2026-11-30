package io.github.tfar.tohoop.feature.lists

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.tfar.tohoop.core.data.ListDraft
import io.github.tfar.tohoop.core.model.ListKind
import io.github.tfar.tohoop.core.ui.AppAlertDialog
import io.github.tfar.tohoop.core.ui.FolderSwatch
import io.github.tfar.tohoop.core.ui.ListBadge
import io.github.tfar.tohoop.core.ui.ListColor
import io.github.tfar.tohoop.core.ui.MoveSheet
import io.github.tfar.tohoop.core.ui.countText
import io.github.tfar.tohoop.feature.lists.resources.Res
import io.github.tfar.tohoop.feature.lists.resources.delete_text_one
import io.github.tfar.tohoop.feature.lists.resources.delete_text_other
import io.github.tfar.tohoop.feature.lists.resources.delete_title
import io.github.tfar.tohoop.feature.lists.resources.editor_color
import io.github.tfar.tohoop.feature.lists.resources.editor_emoji
import io.github.tfar.tohoop.feature.lists.resources.editor_folder
import io.github.tfar.tohoop.feature.lists.resources.editor_kind
import io.github.tfar.tohoop.feature.lists.resources.editor_name
import io.github.tfar.tohoop.feature.lists.resources.editor_title_edit
import io.github.tfar.tohoop.feature.lists.resources.editor_title_new
import io.github.tfar.tohoop.feature.lists.resources.kind_household
import io.github.tfar.tohoop.feature.lists.resources.kind_plain
import io.github.tfar.tohoop.feature.lists.resources.kind_shopping
import io.github.tfar.tohoop.feature.lists.resources.move_title
import io.github.tfar.tohoop.feature.lists.resources.move_top_level
import org.jetbrains.compose.resources.stringResource
import io.github.tfar.tohoop.core.ui.resources.Res as UiRes
import io.github.tfar.tohoop.core.ui.resources.action_cancel as uiCancel
import io.github.tfar.tohoop.core.ui.resources.action_delete as uiDelete
import io.github.tfar.tohoop.core.ui.resources.action_save as uiSave
import io.github.tfar.tohoop.core.ui.resources.color_none as uiColorNone

@Composable
internal fun ListsDialogs(
    dialog: ListsDialog?,
    events: ListsViewModel.Events,
    folders: List<FolderChoice> = emptyList(),
) {
    when (dialog) {
        null -> {}

        is ListsDialog.Editor -> {
            // A new top-level list in the merged overview: choose its folder (ADR-0032).
            val choices = if (dialog.editing == null && dialog.parent == null) folders else emptyList()
            ListEditorDialog(dialog, choices, events)
        }

        is ListsDialog.Move -> {
            MoveDialog(dialog, events::onMoveTo, events::onDismissDialog)
        }

        is ListsDialog.ConfirmDelete -> {
            AppAlertDialog(
                onDismissRequest = events::onDismissDialog,
                title = { Text(stringResource(Res.string.delete_title, dialog.name)) },
                text = { Text(countText(dialog.tasks, Res.string.delete_text_one, Res.string.delete_text_other)) },
                confirmButton = {
                    TextButton(
                        onClick = events::onConfirmDelete,
                    ) { Text(stringResource(UiRes.string.uiDelete)) }
                },
                dismissButton = {
                    TextButton(
                        onClick = events::onDismissDialog,
                    ) { Text(stringResource(UiRes.string.uiCancel)) }
                },
            )
        }
    }
}

@Composable
private fun ListEditorDialog(
    editor: ListsDialog.Editor,
    folders: List<FolderChoice>,
    events: ListsViewModel.Events,
) {
    val onDismiss: () -> Unit = events::onDismissDialog
    var draft by remember(editor) { mutableStateOf(editor.draft) }
    var folder by remember(editor) { mutableStateOf(editor.folder) }
    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(
                    if (editor.editing ==
                        null
                    ) {
                        Res.string.editor_title_new
                    } else {
                        Res.string.editor_title_edit
                    },
                ),
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (folders.isNotEmpty()) FolderChooser(folders, folder) { folder = it }
                ListEditorFields(draft) { draft = it }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { events.onSave(draft, folder) },
                enabled = draft.name.isNotBlank(),
            ) { Text(stringResource(UiRes.string.uiSave)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(UiRes.string.uiCancel)) } },
    )
}

@Composable
private fun ListEditorFields(
    draft: ListDraft,
    onChange: (ListDraft) -> Unit,
) {
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            draft.name,
            { onChange(draft.copy(name = it)) },
            label = { Text(stringResource(Res.string.editor_name)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            draft.emoji.orEmpty(),
            { onChange(draft.copy(emoji = it.take(MAX_EMOJI_CHARS))) },
            label = { Text(stringResource(Res.string.editor_emoji)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(stringResource(Res.string.editor_color), style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(draft.color == null, {
                onChange(draft.copy(color = null))
            }, { Text(stringResource(UiRes.string.uiColorNone)) })
            ListColor.entries.forEach { color ->
                FilterChip(
                    selected = draft.color == color.token,
                    onClick = { onChange(draft.copy(color = color.token)) },
                    label = { Text(stringResource(color.label)) },
                    leadingIcon = { ListBadge(draft.name, draft.emoji, color.token, size = 18.dp) },
                )
            }
        }
        Text(stringResource(Res.string.editor_kind), style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                ListKind.PLAIN to Res.string.kind_plain,
                ListKind.SHOPPING to Res.string.kind_shopping,
                ListKind.HOUSEHOLD to Res.string.kind_household,
            ).forEach { (kind, label) ->
                FilterChip(
                    draft.kind == kind,
                    { onChange(draft.copy(kind = kind)) },
                    { Text(stringResource(label)) },
                )
            }
        }
    }
}

@Composable
private fun MoveDialog(
    move: ListsDialog.Move,
    onMoveTo: (io.github.tfar.tohoop.core.model.ListId?) -> Unit,
    onDismiss: () -> Unit,
) {
    val topLevel = stringResource(Res.string.move_top_level)
    MoveSheet(
        title = stringResource(Res.string.move_title, move.name),
        targets = move.targets.map { if (it.id == null) it.copy(name = topLevel) else it },
        recent = move.recent,
        onPick = onMoveTo,
        onDismiss = onDismiss,
    )
}

private const val MAX_EMOJI_CHARS = 8

/** The folder of a new list in the merged overview (ADR-0032): its name with its mark. */
@Composable
private fun FolderChooser(
    folders: List<FolderChoice>,
    selected: String,
    onSelect: (String) -> Unit,
) {
    Text(stringResource(Res.string.editor_folder), style = MaterialTheme.typography.titleSmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        folders.forEach { folder ->
            FilterChip(
                selected = folder.folder == selected,
                onClick = { onSelect(folder.folder) },
                label = { Text(folder.name) },
                leadingIcon = { FolderSwatch(folder.look, Modifier.size(width = 6.dp, height = 18.dp)) },
            )
        }
    }
}
