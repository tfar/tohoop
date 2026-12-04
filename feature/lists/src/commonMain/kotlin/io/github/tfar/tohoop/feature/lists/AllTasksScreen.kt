package io.github.tfar.tohoop.feature.lists

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tfar.tohoop.core.model.ListId
import io.github.tfar.tohoop.core.ui.FolderSwatch
import io.github.tfar.tohoop.core.ui.IconAction
import io.github.tfar.tohoop.core.ui.ScreenHeader
import io.github.tfar.tohoop.core.ui.formatMedium
import io.github.tfar.tohoop.core.ui.itemMotion
import io.github.tfar.tohoop.core.ui.label
import io.github.tfar.tohoop.core.ui.resources.ic_arrow_back
import io.github.tfar.tohoop.core.ui.resources.ic_check
import io.github.tfar.tohoop.core.ui.resources.ic_schedule
import io.github.tfar.tohoop.core.ui.resources.plan_the_day
import io.github.tfar.tohoop.core.ui.resources.quick_only
import io.github.tfar.tohoop.core.ui.resources.turn_of
import io.github.tfar.tohoop.feature.lists.resources.Res
import io.github.tfar.tohoop.feature.lists.resources.all_tasks_empty
import io.github.tfar.tohoop.feature.lists.resources.all_tasks_list_due
import io.github.tfar.tohoop.feature.lists.resources.all_tasks_mark_done
import io.github.tfar.tohoop.feature.lists.resources.all_tasks_title
import io.github.tfar.tohoop.feature.lists.resources.group_later
import io.github.tfar.tohoop.feature.lists.resources.group_next_7_days
import io.github.tfar.tohoop.feature.lists.resources.group_no_date
import io.github.tfar.tohoop.feature.lists.resources.group_overdue
import io.github.tfar.tohoop.feature.lists.resources.group_today
import io.github.tfar.tohoop.feature.lists.resources.list_in_folder
import org.jetbrains.compose.resources.stringResource
import io.github.tfar.tohoop.core.ui.resources.Res as UiRes
import io.github.tfar.tohoop.core.ui.resources.action_back as uiBack

/**
 * All open tasks, grouped by due date (ADR-0035). [onOpenList] opens a task's list in its
 * folder. [onBack] is null when the screen has no back button.
 */
@Composable
public fun AllTasksScreen(
    viewModel: AllTasksViewModel,
    onOpenList: (folder: String, ListId) -> Unit,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Scaffold(
        modifier = modifier,
        topBar = {
            ScreenHeader(
                title = stringResource(Res.string.all_tasks_title),
                navigation = {
                    onBack?.let { IconAction(UiRes.drawable.ic_arrow_back, stringResource(UiRes.string.uiBack), it) }
                },
                actions = {
                    if (state.canPlan) {
                        IconAction(
                            UiRes.drawable.ic_schedule,
                            stringResource(UiRes.string.plan_the_day),
                            viewModel::onPlanStart,
                        )
                    }
                },
            )
        },
    ) { padding ->
        state.plan?.let { plan -> state.today?.let { PlanTheDayDialog(plan, it, viewModel) } }
        Column(Modifier.padding(padding)) {
            // Low-energy days: only quick tasks, a setting of this device (ADR-0051).
            FilterChip(
                selected = state.quickOnly,
                onClick = { viewModel.onQuickOnly(!state.quickOnly) },
                label = { Text(stringResource(UiRes.string.quick_only)) },
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            AllTasksList(state, viewModel, onOpenList)
        }
    }
}

@Composable
private fun AllTasksList(
    state: AllTasksUiState,
    viewModel: AllTasksViewModel,
    onOpenList: (folder: String, ListId) -> Unit,
) {
    if (state.groups.isEmpty()) {
        Text(
            stringResource(Res.string.all_tasks_empty),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(24.dp),
        )
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(vertical = 8.dp),
        ) {
            state.groups.forEach { group ->
                item(key = "h-" + group.group.name) {
                    Text(
                        stringResource(group.group.title()),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier =
                            Modifier
                                .padding(
                                    start = 16.dp,
                                    top = 16.dp,
                                    bottom = 4.dp,
                                ).semantics { heading() }
                                .itemMotion(this),
                    )
                }
                // Tasks move between groups when they are done or become due (ADR-0023).
                items(group.rows, key = { "t-" + it.folder + "/" + it.id.value }) { row ->
                    AllTaskItem(row, viewModel::onCheck, onOpenList, Modifier.itemMotion(this))
                }
            }
        }
    }
}

/** Whose turn and the effort, as text (ADR-0048, ADR-0051). */
@Composable
private fun HouseholdLine(row: AllTaskRow) {
    val parts =
        listOfNotNull(
            row.turn?.let { stringResource(UiRes.string.turn_of, it.text) },
            row.effort?.let { stringResource(it.label()) },
        )
    if (parts.isNotEmpty()) {
        Text(
            parts.joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun DueGroup.title() =
    when (this) {
        DueGroup.OVERDUE -> Res.string.group_overdue
        DueGroup.TODAY -> Res.string.group_today
        DueGroup.NEXT_7_DAYS -> Res.string.group_next_7_days
        DueGroup.LATER -> Res.string.group_later
        DueGroup.NO_DATE -> Res.string.group_no_date
    }

@Composable
private fun AllTaskItem(
    row: AllTaskRow,
    onCheck: (AllTaskRow) -> Unit,
    onOpenList: (String, ListId) -> Unit,
    modifier: Modifier,
) {
    val label = stringResource(Res.string.all_tasks_mark_done, row.title)
    val list = row.mark?.let { stringResource(Res.string.list_in_folder, row.listName, it.name) } ?: row.listName
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(onClickLabel = list) { onOpenList(row.folder, row.listId) }
            .padding(end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // A repeating task is never "checked": the check records a completion (ADR-0011).
        if (row.repeating) {
            IconAction(UiRes.drawable.ic_check, label, { onCheck(row) })
        } else {
            Checkbox(
                checked = false,
                onCheckedChange = { onCheck(row) },
                modifier =
                    Modifier.semantics {
                        contentDescription =
                            label
                    },
            )
        }
        Column(Modifier.weight(1f)) {
            Text(listOfNotNull(row.quantity, row.title).joinToString(" "), style = MaterialTheme.typography.bodyLarge)
            val due = row.due
            Text(
                if (due != null) stringResource(Res.string.all_tasks_list_due, list, due.formatMedium()) else list,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            HouseholdLine(row)
        }
        row.mark?.let { FolderSwatch(it.look, Modifier.size(width = 6.dp, height = 24.dp)) }
    }
}
