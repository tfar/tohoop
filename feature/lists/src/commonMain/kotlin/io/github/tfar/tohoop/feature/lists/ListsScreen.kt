package io.github.tfar.tohoop.feature.lists

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tfar.tohoop.core.model.ListId
import io.github.tfar.tohoop.core.model.OverviewSort
import io.github.tfar.tohoop.core.ui.IconAction
import io.github.tfar.tohoop.core.ui.ScreenHeader
import io.github.tfar.tohoop.core.ui.itemMotion
import io.github.tfar.tohoop.core.ui.resources.ic_add
import io.github.tfar.tohoop.core.ui.resources.ic_check
import io.github.tfar.tohoop.core.ui.resources.ic_sort
import io.github.tfar.tohoop.core.ui.resources.ic_sync
import io.github.tfar.tohoop.core.ui.spinAngle
import io.github.tfar.tohoop.feature.lists.resources.Res
import io.github.tfar.tohoop.feature.lists.resources.action_new_list
import io.github.tfar.tohoop.feature.lists.resources.lists_all
import io.github.tfar.tohoop.feature.lists.resources.lists_empty
import io.github.tfar.tohoop.feature.lists.resources.lists_favorites
import io.github.tfar.tohoop.feature.lists.resources.lists_title
import io.github.tfar.tohoop.feature.lists.resources.overview_sort
import io.github.tfar.tohoop.feature.lists.resources.overview_sort_manual
import io.github.tfar.tohoop.feature.lists.resources.overview_sort_most_open
import io.github.tfar.tohoop.feature.lists.resources.overview_sort_most_overdue
import io.github.tfar.tohoop.feature.lists.resources.overview_sort_name
import io.github.tfar.tohoop.feature.lists.resources.sync_failed
import io.github.tfar.tohoop.feature.lists.resources.sync_manual_only
import io.github.tfar.tohoop.feature.lists.resources.sync_never
import io.github.tfar.tohoop.feature.lists.resources.sync_on_battery
import io.github.tfar.tohoop.feature.lists.resources.sync_power_save
import io.github.tfar.tohoop.feature.lists.resources.sync_running
import io.github.tfar.tohoop.feature.lists.resources.sync_up_to_date
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import io.github.tfar.tohoop.core.ui.resources.Res as UiRes
import io.github.tfar.tohoop.core.ui.resources.action_sync_now as uiSyncNow

/** The list overview. [onOpenList] opens a list; the app decides where (pane or new screen). */
@Composable
public fun ListsScreen(
    viewModel: ListsViewModel,
    onOpenList: (ListId) -> Unit,
    modifier: Modifier = Modifier,
    /** Opens a list of a given shared folder, for the merged overview (ADR-0032). */
    onOpenListIn: (folder: String, ListId) -> Unit = { _, id -> onOpenList(id) },
    /** Extra header actions from the app, for example "People" (feature modules do not know each other). */
    headerActions: @Composable RowScope.() -> Unit = {},
    /** The shared folder name (ADR-0018). Null shows "Lists". */
    title: String? = null,
    /** Opens the folder menu from the title (ADR-0017). Null: the title is not a button. */
    onTitleClick: (() -> Unit)? = null,
    titleClickLabel: String? = null,
    titleMenu: @Composable () -> Unit = {},
    /** A notice above the lists from the app, for example a wrong clock (ADR-0027). */
    notice: @Composable () -> Unit = {},
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    ListsContent(
        state,
        viewModel.events,
        { row: ListRow -> onOpenListIn(row.folder, row.id) },
        modifier,
        {
            headerActions()
            OverviewSortMenu(state.sort, viewModel::onSort)
        },
        ListsTitle(title, onTitleClick, titleClickLabel, titleMenu, notice),
        viewModel.status,
    )
    ListsDialogs(state.dialog, viewModel.events, state.folders)
}

@Composable
private fun ListsContent(
    state: ListsUiState,
    events: ListsViewModel.Events,
    onOpenList: (ListRow) -> Unit,
    modifier: Modifier,
    headerActions: @Composable RowScope.() -> Unit,
    title: ListsTitle,
    status: FolderStatus? = null,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            ScreenHeader(
                title = title.text ?: stringResource(Res.string.lists_title),
                onTitleClick = title.onClick,
                titleClickLabel = title.clickLabel,
                titleMenu = title.menu,
                // The status line below says "Not synced yet" or when the last sync was (ADR-0050),
                // so the subtitle only adds states that line does not show.
                subtitle = state.sync.label(statusLine = status != null)?.let { stringResource(it) },
                actions = {
                    headerActions()
                    // The icon turns while a sync runs (ADR-0023); the subtitle says it in words.
                    val angle = spinAngle(state.sync == SyncStatus.RUNNING)
                    IconAction(
                        UiRes.drawable.ic_sync,
                        stringResource(UiRes.string.uiSyncNow),
                        events::onSync,
                        Modifier.graphicsLayer { rotationZ = angle },
                    )
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { events.onCreate() },
                icon = { Icon(painterResource(UiRes.drawable.ic_add), contentDescription = null) },
                text = { Text(stringResource(Res.string.action_new_list)) },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding)) {
            title.notice()
            status?.let { FolderStatusBar(it) }
            ListsBody(state, events, onOpenList, Modifier.weight(1f))
        }
    }
}

@Composable
private fun ListsBody(
    state: ListsUiState,
    events: ListsViewModel.Events,
    onOpenList: (ListRow) -> Unit,
    modifier: Modifier,
) {
    // Pull down to sync now.
    PullToRefreshBox(isRefreshing = state.sync == SyncStatus.RUNNING, onRefresh = events::onSync, modifier = modifier) {
        if (state.tree.isEmpty()) {
            Text(stringResource(Res.string.lists_empty), modifier = Modifier.fillMaxSize().padding(24.dp))
        } else {
            ListRows(state, events, onOpenList)
        }
    }
}

@Composable
private fun ListRows(
    state: ListsUiState,
    events: ListsViewModel.Events,
    onOpenList: (ListRow) -> Unit,
) {
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        if (state.favorites.isNotEmpty()) {
            item(key = "favorites-header") { SectionHeader(Res.string.lists_favorites, Modifier.itemMotion(this)) }
            items(state.favorites, key = { "favorite-" + it.folder + "/" + it.id.value }) { row ->
                ListRowItem(row, events, onOpenList, showTreeControls = false, Modifier.itemMotion(this))
            }
            item(key = "all-header") { SectionHeader(Res.string.lists_all, Modifier.itemMotion(this)) }
        }
        // Rows slide when sub-lists open or close, or a list moves (ADR-0023).
        items(state.tree, key = { "tree-" + it.folder + "/" + it.id.value }) { row ->
            ListRowItem(row, events, onOpenList, showTreeControls = true, Modifier.itemMotion(this))
        }
    }
}

@Composable
private fun SectionHeader(
    text: StringResource,
    modifier: Modifier = Modifier,
) {
    Text(
        stringResource(text),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(horizontal = 16.dp, vertical = 12.dp).semantics { heading() },
    )
}

/** The header subtitle. Null if [statusLine] is true and the line already says it. */
internal fun SyncStatus.label(statusLine: Boolean): StringResource? =
    when (this) {
        SyncStatus.NEVER -> Res.string.sync_never.takeUnless { statusLine }
        SyncStatus.RUNNING -> Res.string.sync_running
        SyncStatus.UP_TO_DATE -> Res.string.sync_up_to_date.takeUnless { statusLine }
        SyncStatus.FAILED -> Res.string.sync_failed
        SyncStatus.POWER_SAVE -> Res.string.sync_power_save
        SyncStatus.ON_BATTERY -> Res.string.sync_on_battery
        SyncStatus.MANUAL_ONLY -> Res.string.sync_manual_only
    }

/** The header title: the folder name, and the folder menu behind it (ADR-0017). */
private class ListsTitle(
    val text: String?,
    val onClick: (() -> Unit)?,
    val clickLabel: String?,
    val menu: @Composable () -> Unit,
    val notice: @Composable () -> Unit,
)

/** The order of the overview on this device (ADR-0039). A check mark shows the chosen one. */
@Composable
private fun OverviewSortMenu(
    current: OverviewSort,
    onSelect: (OverviewSort) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconAction(UiRes.drawable.ic_sort, stringResource(Res.string.overview_sort), { open = true })
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            OverviewSort.entries.forEach { sort ->
                DropdownMenuItem(
                    text = { Text(stringResource(sort.label())) },
                    leadingIcon = {
                        if (sort == current) Icon(painterResource(UiRes.drawable.ic_check), contentDescription = null)
                    },
                    onClick = {
                        open = false
                        onSelect(sort)
                    },
                )
            }
        }
    }
}

private fun OverviewSort.label(): StringResource =
    when (this) {
        OverviewSort.MANUAL -> Res.string.overview_sort_manual
        OverviewSort.NAME -> Res.string.overview_sort_name
        OverviewSort.MOST_OPEN -> Res.string.overview_sort_most_open
        OverviewSort.MOST_OVERDUE -> Res.string.overview_sort_most_overdue
    }
