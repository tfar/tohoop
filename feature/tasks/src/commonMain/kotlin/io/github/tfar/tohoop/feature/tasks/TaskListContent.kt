package io.github.tfar.tohoop.feature.tasks

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tfar.tohoop.core.model.ListId
import io.github.tfar.tohoop.core.model.TagKind
import io.github.tfar.tohoop.core.ui.CelebrationBurst
import io.github.tfar.tohoop.core.ui.IconAction
import io.github.tfar.tohoop.core.ui.ListBadge
import io.github.tfar.tohoop.core.ui.PersonName
import io.github.tfar.tohoop.core.ui.StreakBadge
import io.github.tfar.tohoop.core.ui.StrikeText
import io.github.tfar.tohoop.core.ui.countText
import io.github.tfar.tohoop.core.ui.itemMotion
import io.github.tfar.tohoop.core.ui.popScale
import io.github.tfar.tohoop.core.ui.resources.ic_attach_file
import io.github.tfar.tohoop.core.ui.resources.ic_check
import io.github.tfar.tohoop.core.ui.resources.ic_chevron_right
import io.github.tfar.tohoop.core.ui.resources.ic_sell
import io.github.tfar.tohoop.core.ui.resources.ic_shopping_cart
import io.github.tfar.tohoop.feature.tasks.resources.Res
import io.github.tfar.tohoop.feature.tasks.resources.attachments_count_one
import io.github.tfar.tohoop.feature.tasks.resources.attachments_count_other
import io.github.tfar.tohoop.feature.tasks.resources.due_in_one
import io.github.tfar.tohoop.feature.tasks.resources.due_in_other
import io.github.tfar.tohoop.feature.tasks.resources.due_today
import io.github.tfar.tohoop.feature.tasks.resources.empty_list
import io.github.tfar.tohoop.feature.tasks.resources.filter_all
import io.github.tfar.tohoop.feature.tasks.resources.hidden_done_one
import io.github.tfar.tohoop.feature.tasks.resources.hidden_done_other
import io.github.tfar.tohoop.feature.tasks.resources.last_done_ago_one
import io.github.tfar.tohoop.feature.tasks.resources.last_done_ago_other
import io.github.tfar.tohoop.feature.tasks.resources.last_done_today
import io.github.tfar.tohoop.feature.tasks.resources.never_done
import io.github.tfar.tohoop.feature.tasks.resources.open_tasks_one
import io.github.tfar.tohoop.feature.tasks.resources.open_tasks_other
import io.github.tfar.tohoop.feature.tasks.resources.overdue_one
import io.github.tfar.tohoop.feature.tasks.resources.overdue_other
import io.github.tfar.tohoop.feature.tasks.resources.section_done
import io.github.tfar.tohoop.feature.tasks.resources.section_no_tag
import io.github.tfar.tohoop.feature.tasks.resources.section_sub_lists
import io.github.tfar.tohoop.feature.tasks.resources.sub_task_of
import io.github.tfar.tohoop.feature.tasks.resources.task_in_list
import io.github.tfar.tohoop.feature.tasks.resources.task_mark_done
import io.github.tfar.tohoop.feature.tasks.resources.task_mark_open
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import io.github.tfar.tohoop.core.ui.resources.Res as UiRes

@Composable
internal fun TaskListContent(
    state: ListDetailUiState,
    viewModel: ListDetailViewModel,
    onOpenList: (ListId) -> Unit,
    modifier: Modifier,
) {
    val listState = rememberLazyListState()
    val reorder = remember { ReorderState() }
    val syncing by viewModel.syncing.collectAsStateWithLifecycle()
    PullToRefreshBox(isRefreshing = syncing, onRefresh = viewModel.view::onPullToSync, modifier = modifier) {
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
            if (state.filterTags.isNotEmpty()) {
                item(key = "filter") {
                    TagFilter(state, viewModel.view::onFilter, Modifier.itemMotion(this))
                }
            }
            if (state.subLists.isNotEmpty()) {
                item(key = "sub-lists-header") {
                    SectionHeader(stringResource(Res.string.section_sub_lists), Modifier.itemMotion(this))
                }
                items(
                    state.subLists,
                    key = { "sub-" + it.id.value },
                ) { SubListItem(it, onOpenList, Modifier.itemMotion(this)) }
            }
            taskSections(state, viewModel, listState, reorder)
            footer(state)
        }
        // The burst draws over the list and takes no input (ADR-0023).
        state.celebration?.let {
            CelebrationBurst(it.id, burstOrigin(listState, it.anchor), viewModel.view::onCelebrated)
        }
    }
}

/**
 * The task sections. Rows swipe (done, delete) and, in the manual order, drag among their
 * siblings (ADR-0019, ADR-0022). Screen readers and keyboards get the same actions.
 */
private fun LazyListScope.taskSections(
    state: ListDetailUiState,
    viewModel: ListDetailViewModel,
    listState: LazyListState,
    reorder: ReorderState,
) {
    state.sections.forEach { section ->
        if (section.title != SectionTitle.None) {
            item(
                key = "header-" + section.title,
            ) { section.title.text()?.let { SectionHeader(it, Modifier.itemMotion(this)) } }
        }
        val movable = state.canReorder && section.title != SectionTitle.Done
        items(section.tasks, key = { ReorderState.KEY + it.id.value }) { row ->
            // Drag stays on one level: a task moves among its siblings only.
            val order = section.tasks.filter { it.parentId == row.parentId }.map { it.id }
            val actions = rowActions(row, section, state.canReorder, viewModel)
            val lift = liftOf(reorder.dragged == row.id)
            SwipeableTask(row, viewModel.tasks, actions.accessibilityActions(), Modifier.itemMotion(this)) {
                TaskItem(
                    row,
                    viewModel,
                    actions,
                    state.today,
                    Modifier.reorderable(row.id, movable, reorder, lift) {
                        reorder.drop(listState, order)?.let { (previous, next) ->
                            viewModel.tasks.onMove(row.id, previous, next)
                        }
                    },
                )
            }
        }
    }
}

/** The empty text, or the count of tasks that "hide done" hides (ADR-0021). */
private fun LazyListScope.footer(state: ListDetailUiState) {
    if (state.sections.isEmpty() && state.subLists.isEmpty() && state.hiddenCount == 0) {
        item(
            key = "empty",
        ) { Text(stringResource(Res.string.empty_list), modifier = Modifier.itemMotion(this).padding(24.dp)) }
    }
    if (state.hideDone && state.hiddenCount > 0) {
        item(key = "hidden") {
            Text(
                countText(state.hiddenCount, Res.string.hidden_done_one, Res.string.hidden_done_other),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                // The footer moves with the rows, so it never overlaps one (ADR-0023).
                modifier = Modifier.itemMotion(this).padding(horizontal = 16.dp, vertical = 12.dp),
            )
        }
    }
}

@Composable
private fun SectionTitle.text(): String? =
    when (this) {
        SectionTitle.None -> null
        is SectionTitle.Tag -> name
        SectionTitle.NoTag -> stringResource(Res.string.section_no_tag)
        SectionTitle.Done -> stringResource(Res.string.section_done)
    }

@Composable
private fun SectionHeader(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(horizontal = 16.dp, vertical = 12.dp).semantics { heading() },
    )
}

@Composable
private fun TagFilter(
    state: ListDetailUiState,
    onFilter: (io.github.tfar.tohoop.core.model.TagId?) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        item(key = "all") {
            FilterChip(state.tagFilter == null, { onFilter(null) }, { Text(stringResource(Res.string.filter_all)) })
        }
        items(state.filterTags, key = { it.id.value }) { tag ->
            FilterChip(
                selected = state.tagFilter == tag.id,
                onClick = { onFilter(if (state.tagFilter == tag.id) null else tag.id) },
                label = { Text(tag.name) },
                leadingIcon = { TagIcon(tag.kind) },
            )
        }
    }
}

@Composable
internal fun TagIcon(kind: TagKind) {
    // Decorative: the tag name is the label.
    Icon(
        painterResource(
            if (kind ==
                TagKind.SHOP
            ) {
                UiRes.drawable.ic_shopping_cart
            } else {
                UiRes.drawable.ic_sell
            },
        ),
        contentDescription = null,
    )
}

@Composable
private fun SubListItem(
    row: SubListRow,
    onOpenList: (ListId) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clickable(onClickLabel = row.name) { onOpenList(row.id) }
                .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ListBadge(row.name, row.emoji, row.color)
        Spacer(Modifier.width(16.dp))
        Text(row.name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        if (row.openTasks > 0) {
            Text(
                countText(row.openTasks, Res.string.open_tasks_one, Res.string.open_tasks_other),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(painterResource(UiRes.drawable.ic_chevron_right), contentDescription = null)
    }
}

@Composable
private fun TaskItem(
    row: TaskRow,
    viewModel: ListDetailViewModel,
    actions: RowActions,
    today: LocalDate?,
    modifier: Modifier = Modifier,
) {
    val events = viewModel.tasks
    val toggleLabel = stringResource(if (row.done) Res.string.task_mark_open else Res.string.task_mark_done, row.title)
    Row(
        modifier =
            modifier
                .background(MaterialTheme.colorScheme.surface)
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .rowShortcuts(actions)
                .clickable(onClickLabel = row.title) { events.onOpen(row.id) }
                // A sub-task is indented under its parent (ADR-0022).
                .padding(start = if (row.indented) SUB_TASK_INDENT else 0.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The check pops when it turns done (ADR-0023). A repeating task pops when done today.
        val schedule = row.schedule
        val pop = popScale(if (schedule != null) schedule.lastDoneDaysAgo == 0 else row.done)
        val popModifier =
            Modifier.graphicsLayer {
                scaleX = pop
                scaleY = pop
            }
        if (row.schedule != null) {
            // A repeating task is never "checked": each tap records a completion (ADR-0011).
            IconAction(UiRes.drawable.ic_check, toggleLabel, { events.onToggleDone(row) }, popModifier)
        } else {
            Checkbox(
                checked = row.done,
                onCheckedChange = { events.onToggleDone(row) },
                modifier = popModifier.semantics { contentDescription = toggleLabel },
            )
        }
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            StrikeText(
                listOfNotNull(row.quantity, row.title).joinToString(" "),
                struck = row.done,
                style = MaterialTheme.typography.bodyLarge,
            )
            row.schedule?.let { ScheduleLines(it) }
            StreakBadge(row.streak)
            if (row.attachmentCount > 0) AttachmentCount(row.attachmentCount)
            row.doneStamp?.let { StampLine(it) }
            val details =
                listOfNotNull(
                    row.parentTitle?.let { stringResource(Res.string.sub_task_of, it) },
                    row.listName?.let { stringResource(Res.string.task_in_list, it) },
                ) + row.tags.map { it.name }
            if (details.isNotEmpty()) {
                Text(
                    details.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        row.subTasks?.let { SubTaskToggle(row, it, viewModel.tree::onToggleSubTasks) }
        if (row.schedule != null && today != null) RowPostponeMenu(row, today, viewModel.postpone)
    }
}

/** Due state and last completion. The text carries the meaning; color only supports it (AGENTS.md §8.2). */
@Composable
private fun ScheduleLines(schedule: ScheduleInfo) {
    val due =
        when {
            schedule.dueInDays < 0 -> countText(-schedule.dueInDays, Res.string.overdue_one, Res.string.overdue_other)
            schedule.dueInDays == 0 -> stringResource(Res.string.due_today)
            else -> countText(schedule.dueInDays, Res.string.due_in_one, Res.string.due_in_other)
        }
    Text(
        due,
        style = MaterialTheme.typography.bodyMedium,
        color =
            if (schedule.dueInDays <
                0
            ) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
    )
    val by = schedule.lastDoneBy
    val ago = schedule.lastDoneDaysAgo
    val last =
        when {
            by == null || ago == null -> stringResource(Res.string.never_done)
            ago <= 0 -> stringResource(Res.string.last_done_today)
            else -> countText(ago, Res.string.last_done_ago_one, Res.string.last_done_ago_other)
        }
    // The avatar names the person; screen readers hear "Anna, last done today" as one item.
    Row(
        Modifier.semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (by != null && ago != null) PersonName(by, size = 20.dp)
        Text(last, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private val SUB_TASK_INDENT = 40.dp

/** A paperclip and the number of attached files (ADR-0029). One label for screen readers. */
@Composable
private fun AttachmentCount(count: Int) {
    val label = countText(count, Res.string.attachments_count_one, Res.string.attachments_count_other)
    Row(
        Modifier.semantics(mergeDescendants = true) { contentDescription = label },
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(UiRes.drawable.ic_attach_file), contentDescription = null, modifier = Modifier.size(16.dp))
        Text(
            count.toString(),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
