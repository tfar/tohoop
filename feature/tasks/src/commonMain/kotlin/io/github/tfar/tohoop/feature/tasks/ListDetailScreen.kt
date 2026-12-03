package io.github.tfar.tohoop.feature.tasks

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tfar.tohoop.core.model.ListId
import io.github.tfar.tohoop.core.model.ListKind
import io.github.tfar.tohoop.core.ui.IconAction
import io.github.tfar.tohoop.core.ui.LocalFileOpener
import io.github.tfar.tohoop.core.ui.MoveSheet
import io.github.tfar.tohoop.core.ui.ScreenHeader
import io.github.tfar.tohoop.core.ui.SpeechButton
import io.github.tfar.tohoop.core.ui.resources.ic_add
import io.github.tfar.tohoop.core.ui.resources.ic_arrow_back
import io.github.tfar.tohoop.feature.tasks.resources.Res
import io.github.tfar.tohoop.feature.tasks.resources.action_add
import io.github.tfar.tohoop.feature.tasks.resources.add_item_hint
import io.github.tfar.tohoop.feature.tasks.resources.add_task_hint
import io.github.tfar.tohoop.feature.tasks.resources.list_missing
import io.github.tfar.tohoop.feature.tasks.resources.move_task_title
import org.jetbrains.compose.resources.stringResource
import io.github.tfar.tohoop.core.ui.resources.Res as UiRes
import io.github.tfar.tohoop.core.ui.resources.action_back as uiBack

/**
 * One list. [onBack] is null in the two-pane layout, where no back button is shown.
 * [onOpenList] opens a sub-list.
 */
@Composable
public fun ListDetailScreen(
    viewModel: ListDetailViewModel,
    onBack: (() -> Unit)?,
    onOpenList: (ListId) -> Unit,
    modifier: Modifier = Modifier,
    /** Focus the add field at once, for "Add to list" from a widget or shortcut (ADR-0030). */
    focusAdd: Boolean = false,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val undo by viewModel.undo.collectAsStateWithLifecycle()
    // A list deleted elsewhere closes its screen.
    LaunchedEffect(state.missing) { if (state.missing) onBack?.invoke() }
    val header = state.header
    if (header == null) {
        if (state.missing) Text(stringResource(Res.string.list_missing), modifier = modifier.padding(24.dp))
        return
    }
    Scaffold(
        modifier = modifier,
        topBar = {
            ScreenHeader(
                title = listOfNotNull(header.emoji, header.name).joinToString(" "),
                navigation = {
                    if (onBack !=
                        null
                    ) {
                        IconAction(UiRes.drawable.ic_arrow_back, stringResource(UiRes.string.uiBack), onBack)
                    }
                },
                actions = { ListActions(state, viewModel.view, viewModel.tasks, viewModel.notifications, undo) },
            )
        },
        bottomBar = { AddTaskBar(state, header.kind, viewModel.tasks, focusAdd) },
    ) { padding ->
        TaskListContent(state, viewModel, onOpenList, Modifier.padding(padding).fillMaxSize())
    }
    state.editor?.let { TaskEditorDialog(it, viewModel) }
    // Open a downloaded attachment with the system viewer (ADR-0029).
    val opener = LocalFileOpener.current
    LaunchedEffect(state.openFile) {
        state.openFile?.let { request ->
            viewModel.attachments.onOpened(opener?.open(request.path, request.mimeType) == true)
        }
    }
    state.move?.let { move ->
        MoveSheet(
            title = stringResource(Res.string.move_task_title, move.title),
            targets = move.targets,
            recent = move.recent,
            onPick = viewModel.move::onPick,
            onDismiss = viewModel.move::onDismiss,
        )
    }
    state.notifications?.let { NotificationDialogView(it, viewModel.notifications) }
}

@Composable
private fun AddTaskBar(
    state: ListDetailUiState,
    kind: ListKind,
    events: ListDetailViewModel.TaskEvents,
    focusAdd: Boolean,
) {
    Surface(tonalElevation = 2.dp) {
        Column(
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(
                        WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal,
                    ),
                ).imePadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            state.quickAdd?.let { QuickAddChips(it, events::onKeepAsText) }
            if (state.suggestions.isNotEmpty()) SuggestionRow(state.suggestions, events::onSuggestion)
            AddRow(state, kind, events, focusAdd)
        }
    }
}

@Composable
private fun AddRow(
    state: ListDetailUiState,
    kind: ListKind,
    events: ListDetailViewModel.TaskEvents,
    focusAdd: Boolean,
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(focusAdd) { if (focusAdd) focus.requestFocus() }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedTextField(
            value = state.newTaskTitle,
            onValueChange = events::onNewTitleChange,
            placeholder = {
                Text(
                    stringResource(
                        if (kind ==
                            ListKind.SHOPPING
                        ) {
                            Res.string.add_item_hint
                        } else {
                            Res.string.add_task_hint
                        },
                    ),
                )
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { events.onAdd() }),
            textStyle = MaterialTheme.typography.bodyLarge,
            visualTransformation =
                QuickAddHighlight(
                    state.quickAdd,
                    MaterialTheme.colorScheme.secondaryContainer,
                    MaterialTheme.colorScheme.onSecondaryContainer,
                ),
            // Spoken text goes into the field, so the chips show what quick add found (ADR-0030).
            trailingIcon = { SpeechButton(events::onSpoken) },
            modifier = Modifier.weight(1f).focusRequester(focus),
        )
        IconAction(
            UiRes.drawable.ic_add,
            stringResource(Res.string.action_add),
            events::onAdd,
            enabled = state.newTaskTitle.isNotBlank(),
        )
    }
}

/** Earlier titles that match the input. A tap adds the item at once. */
@Composable
private fun SuggestionRow(
    suggestions: List<String>,
    onPick: (String) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        suggestions.forEach { title ->
            SuggestionChip(onClick = { onPick(title) }, label = { Text(title) })
        }
    }
}
