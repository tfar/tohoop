package io.github.tfar.tohoop.feature.tasks

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import io.github.tfar.tohoop.core.model.SortMode
import io.github.tfar.tohoop.core.ui.IconAction
import io.github.tfar.tohoop.core.ui.RedoAction
import io.github.tfar.tohoop.core.ui.UndoAction
import io.github.tfar.tohoop.core.ui.resources.ic_account_tree
import io.github.tfar.tohoop.core.ui.resources.ic_check
import io.github.tfar.tohoop.core.ui.resources.ic_more_vert
import io.github.tfar.tohoop.core.ui.resources.ic_sort
import io.github.tfar.tohoop.core.ui.resources.ic_view_agenda
import io.github.tfar.tohoop.core.ui.resources.sort_section
import io.github.tfar.tohoop.feature.tasks.resources.Res
import io.github.tfar.tohoop.feature.tasks.resources.action_notifications
import io.github.tfar.tohoop.feature.tasks.resources.action_sort
import io.github.tfar.tohoop.feature.tasks.resources.hide_done
import io.github.tfar.tohoop.feature.tasks.resources.remove_done
import io.github.tfar.tohoop.feature.tasks.resources.sort_alphabetical
import io.github.tfar.tohoop.feature.tasks.resources.sort_manual
import io.github.tfar.tohoop.feature.tasks.resources.sort_most_overdue
import io.github.tfar.tohoop.feature.tasks.resources.sort_reversed
import io.github.tfar.tohoop.feature.tasks.resources.sort_tag
import io.github.tfar.tohoop.feature.tasks.resources.view_flat
import io.github.tfar.tohoop.feature.tasks.resources.view_share
import io.github.tfar.tohoop.feature.tasks.resources.view_tree
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import io.github.tfar.tohoop.core.ui.resources.Res as UiRes
import io.github.tfar.tohoop.core.ui.resources.action_more as uiMore

/** Top bar actions: undo and redo, flat view toggle, sort menu and more options. */
@Composable
internal fun ListActions(
    state: ListDetailUiState,
    view: ListDetailViewModel.ViewEvents,
    tasks: ListDetailViewModel.TaskEvents,
    notifications: ListDetailViewModel.NotificationEvents,
    undo: UndoUiState,
) {
    UndoAction(undo.canUndo, view::onUndo)
    RedoAction(undo.canRedo, view::onRedo)
    IconAction(
        icon = if (state.flat) UiRes.drawable.ic_account_tree else UiRes.drawable.ic_view_agenda,
        label = stringResource(if (state.flat) Res.string.view_tree else Res.string.view_flat),
        onClick = view::onToggleFlat,
    )
    SortMenu(state.sortModes, state.sortMode, state.sortReversed, view::onSortMode, view::onSortReversed)
    MoreMenu(state, view, tasks, notifications)
}

@Composable
private fun SortMenu(
    modes: List<SortMode>,
    current: SortMode,
    reversed: Boolean,
    onSelect: (SortMode) -> Unit,
    onReverse: (Boolean) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconAction(UiRes.drawable.ic_sort, stringResource(Res.string.action_sort), { open = true })
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            modes.forEach { mode ->
                DropdownMenuItem(
                    text = { Text(stringResource(mode.label())) },
                    // A check mark, not color, shows the selected mode (AGENTS.md §8.2).
                    leadingIcon = {
                        if (mode ==
                            current
                        ) {
                            Icon(painterResource(UiRes.drawable.ic_check), contentDescription = null)
                        }
                    },
                    onClick = {
                        open = false
                        onSelect(mode)
                    },
                )
            }
            HorizontalDivider()
            // Shared, as the sort mode (ADR-0039).
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.sort_reversed)) },
                leadingIcon = { Checkbox(checked = reversed, onCheckedChange = null) },
                onClick = {
                    open = false
                    onReverse(!reversed)
                },
            )
        }
    }
}

@Composable
private fun MoreMenu(
    state: ListDetailUiState,
    view: ListDetailViewModel.ViewEvents,
    tasks: ListDetailViewModel.TaskEvents,
    notifications: ListDetailViewModel.NotificationEvents,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconAction(UiRes.drawable.ic_more_vert, stringResource(UiRes.string.uiMore), { open = true })
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (state.flat != state.sharedFlat) {
                DropdownMenuItem(
                    text = { Text(stringResource(Res.string.view_share)) },
                    onClick = {
                        open = false
                        view.onShareFlat()
                    },
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.hide_done)) },
                leadingIcon = { Checkbox(checked = state.hideDone, onCheckedChange = null) },
                onClick = {
                    open = false
                    view.onHideDone(!state.hideDone)
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.action_notifications)) },
                onClick = {
                    open = false
                    notifications.onOpen()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.remove_done)) },
                enabled = state.doneCount > 0,
                onClick = {
                    open = false
                    tasks.onRemoveDone()
                },
            )
        }
    }
}

private fun SortMode.label(): StringResource =
    when (this) {
        SortMode.MOST_OVERDUE -> Res.string.sort_most_overdue
        SortMode.ALPHABETICAL -> Res.string.sort_alphabetical
        SortMode.TAG -> Res.string.sort_tag
        SortMode.MANUAL -> Res.string.sort_manual
        SortMode.SECTION -> UiRes.string.sort_section
    }
