package io.github.tfar.tohoop.feature.lists

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import io.github.tfar.tohoop.core.model.ListId
import io.github.tfar.tohoop.core.ui.IconAction
import io.github.tfar.tohoop.core.ui.ListBadge
import io.github.tfar.tohoop.core.ui.countText
import io.github.tfar.tohoop.core.ui.expandTurn
import io.github.tfar.tohoop.core.ui.resources.ic_expand_less
import io.github.tfar.tohoop.core.ui.resources.ic_more_vert
import io.github.tfar.tohoop.core.ui.resources.ic_star
import io.github.tfar.tohoop.core.ui.resources.ic_star_filled
import io.github.tfar.tohoop.feature.lists.resources.Res
import io.github.tfar.tohoop.feature.lists.resources.action_add_favorite
import io.github.tfar.tohoop.feature.lists.resources.action_collapse
import io.github.tfar.tohoop.feature.lists.resources.action_delete_list
import io.github.tfar.tohoop.feature.lists.resources.action_edit_list
import io.github.tfar.tohoop.feature.lists.resources.action_expand
import io.github.tfar.tohoop.feature.lists.resources.action_move_list
import io.github.tfar.tohoop.feature.lists.resources.action_new_sub_list
import io.github.tfar.tohoop.feature.lists.resources.action_remove_favorite
import io.github.tfar.tohoop.feature.lists.resources.open_tasks_one
import io.github.tfar.tohoop.feature.lists.resources.open_tasks_other
import org.jetbrains.compose.resources.stringResource
import io.github.tfar.tohoop.core.ui.resources.Res as UiRes
import io.github.tfar.tohoop.core.ui.resources.action_more as uiMore

@Composable
internal fun ListRowItem(
    row: ListRow,
    events: ListsViewModel.Events,
    onOpenList: (ListId) -> Unit,
    showTreeControls: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clickable(onClickLabel = row.name) { onOpenList(row.id) }
                .padding(start = 8.dp + INDENT * (if (showTreeControls) row.depth else 0), end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ExpandToggle(row, events, showTreeControls)
        ListBadge(row.name, row.emoji, row.color)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            Text(row.name, style = MaterialTheme.typography.bodyLarge)
            if (row.openTasks > 0) {
                Text(
                    countText(row.openTasks, Res.string.open_tasks_one, Res.string.open_tasks_other),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        IconAction(
            icon = if (row.favorite) UiRes.drawable.ic_star_filled else UiRes.drawable.ic_star,
            label =
                stringResource(
                    if (row.favorite) Res.string.action_remove_favorite else Res.string.action_add_favorite,
                    row.name,
                ),
            onClick = { events.onToggleFavorite(row) },
        )
        RowMenu(row, events)
    }
}

@Composable
private fun ExpandToggle(
    row: ListRow,
    events: ListsViewModel.Events,
    showTreeControls: Boolean,
) {
    if (showTreeControls && row.hasChildren) {
        // One arrow that turns, instead of two icons that swap (ADR-0023).
        val turn = expandTurn(row.expanded)
        IconAction(
            icon = UiRes.drawable.ic_expand_less,
            modifier = Modifier.graphicsLayer { rotationZ = turn },
            label =
                stringResource(
                    if (row.expanded) Res.string.action_collapse else Res.string.action_expand,
                    row.name,
                ),
            onClick = { events.onToggleExpanded(row.id) },
        )
    } else {
        Spacer(Modifier.size(48.dp))
    }
}

@Composable
private fun RowMenu(
    row: ListRow,
    events: ListsViewModel.Events,
) {
    val id = row.id
    val folder = row.folder
    var open by remember { mutableStateOf(false) }
    Box {
        IconAction(UiRes.drawable.ic_more_vert, stringResource(UiRes.string.uiMore), { open = true })
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            val items =
                listOf(
                    Res.string.action_new_sub_list to { events.onCreate(id, folder) },
                    Res.string.action_edit_list to { events.onEdit(id, folder) },
                    Res.string.action_move_list to { events.onMove(id, folder) },
                    Res.string.action_delete_list to { events.onDelete(id, folder) },
                )
            items.forEach { (label, action) ->
                DropdownMenuItem(
                    text = { Text(stringResource(label)) },
                    onClick = {
                        open = false
                        action()
                    },
                )
            }
        }
    }
}

private val INDENT = 24.dp
