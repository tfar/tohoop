package io.github.tfar.tohoop.main

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import io.github.tfar.tohoop.core.data.DeviceSettings
import io.github.tfar.tohoop.core.data.ForegroundSync
import io.github.tfar.tohoop.core.data.SessionManager
import io.github.tfar.tohoop.core.data.SessionState
import io.github.tfar.tohoop.core.data.SummaryController
import io.github.tfar.tohoop.core.data.SummaryNotifier
import io.github.tfar.tohoop.core.data.SummaryScheduler
import io.github.tfar.tohoop.core.data.UpdateChecker
import io.github.tfar.tohoop.core.model.ListId
import io.github.tfar.tohoop.feature.lists.ListsScreen
import io.github.tfar.tohoop.feature.lists.ListsViewModel
import io.github.tfar.tohoop.feature.people.PeopleScreen
import io.github.tfar.tohoop.feature.settings.SettingsScreen
import io.github.tfar.tohoop.feature.stats.StatsScreen
import io.github.tfar.tohoop.feature.tasks.ListDetailScreen
import io.github.tfar.tohoop.feature.tasks.ListDetailViewModel
import io.github.tfar.tohoop.resources.Res
import io.github.tfar.tohoop.resources.choose_list
import io.github.tfar.tohoop.resources.folders_action
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes

/** Width from which lists and the open list show side by side (Material window size class "expanded"). */
private val TWO_PANE_WIDTH = 840.dp

/**
 * The connected app: lists and list details, in one pane on compact screens and two panes on
 * large screens and desktop (AGENTS.md §7.4). Syncs automatically while visible.
 */
@Composable
internal fun MainScreen(session: SessionState.Connected) {
    ForegroundWork(session)
    val backStack = rememberSaveable(saver = backStackSaver) { mutableStateListOf<Route>(Route.Lists) }
    val open: (ListId) -> Unit = { id -> backStack.add(Route.ListDetail(id)) }
    val back: () -> Unit = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) }
    UndoHost(session.coordinator) { Panes(session, backStack, open, back) }
}

/** One pane on compact screens, two panes from [TWO_PANE_WIDTH]. */
@Composable
private fun Panes(
    session: SessionState.Connected,
    backStack: SnapshotStateList<Route>,
    open: (ListId) -> Unit,
    back: () -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth >= TWO_PANE_WIDTH) {
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.weight(LIST_PANE_WEIGHT).fillMaxHeight()) {
                    ListsPane(session, onOpenList = { id ->
                        replaceDetail(backStack, id)
                    }) { route -> showOnly(backStack, route) }
                }
                VerticalDivider()
                Box(Modifier.weight(1f - LIST_PANE_WEIGHT).fillMaxHeight()) {
                    Pane(backStack, back) { route ->
                        when (route) {
                            Route.Lists -> ChooseListHint()
                            Route.People -> PeopleScreen(koinViewModel { parametersOf(session) }, onBack = null)
                            Route.Stats -> StatsScreen(koinViewModel { parametersOf(session) }, onBack = null)
                            Route.Settings -> SettingsScreen(koinViewModel(), onBack = null)
                            is Route.ListDetail ->
                                ListDetailScreen(
                                    detailViewModel(session, route.id),
                                    onBack = null,
                                    onOpenList = open,
                                )
                        }
                    }
                }
            }
        } else {
            Pane(backStack, back) { route ->
                when (route) {
                    Route.People -> PeopleScreen(koinViewModel { parametersOf(session) }, onBack = back)
                    Route.Stats -> StatsScreen(koinViewModel { parametersOf(session) }, onBack = back)
                    Route.Settings -> SettingsScreen(koinViewModel(), onBack = back)
                    Route.Lists ->
                        ListsPane(session, onOpenList = open) { route -> backStack.add(route) }
                    is Route.ListDetail ->
                        ListDetailScreen(
                            detailViewModel(session, route.id),
                            onBack = back,
                            onOpenList = open,
                        )
                }
            }
        }
    }
}

/** Navigation 3 display of [backStack]. It handles system and predictive back. */
@Composable
private fun Pane(
    backStack: List<Route>,
    onBack: () -> Unit,
    content: @Composable (Route) -> Unit,
) {
    NavDisplay(
        backStack = backStack,
        onBack = onBack,
        // Each entry gets its own saved state and ViewModel store. Leaving a list clears its ViewModel.
        entryDecorators =
            listOf(
                rememberSaveableStateHolderNavEntryDecorator(),
                rememberViewModelStoreNavEntryDecorator(),
            ),
        entryProvider = { route -> NavEntry(route) { content(it) } },
    )
}

/** The lists of the shown folder. The title is the folder name and opens the folder menu (ADR-0017). */
@Composable
private fun ListsPane(
    session: SessionState.Connected,
    onOpenList: (ListId) -> Unit,
    onOpenRoute: (Route) -> Unit,
) {
    var folderMenu by remember { mutableStateOf(false) }
    ListsScreen(
        listsViewModel(session),
        onOpenList = onOpenList,
        headerActions = { AppActions(session.coordinator, onOpenRoute) },
        title = session.account.displayName,
        onTitleClick = { folderMenu = true },
        titleClickLabel = stringResource(Res.string.folders_action),
        titleMenu = { FolderMenu(folderMenu) { folderMenu = false } },
    )
}

/** In two panes, an app-level screen replaces the detail stack. */
private fun showOnly(
    backStack: SnapshotStateList<Route>,
    route: Route,
) {
    backStack.retainAll { it == Route.Lists }
    backStack.add(route)
}

/** In two panes, a list opened from the left pane replaces the detail stack. */
private fun replaceDetail(
    backStack: SnapshotStateList<Route>,
    id: ListId,
) {
    backStack.retainAll { it == Route.Lists }
    backStack.add(Route.ListDetail(id))
}

@Composable
private fun ChooseListHint() {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(stringResource(Res.string.choose_list), style = MaterialTheme.typography.bodyLarge)
    }
}

// Navigation entries scope these ViewModels (rememberViewModelStoreNavEntryDecorator). In two
// panes, the lists pane is outside NavDisplay and uses the screen's store.
@Composable
private fun listsViewModel(session: SessionState.Connected): ListsViewModel = koinViewModel { parametersOf(session) }

@Composable
private fun detailViewModel(
    session: SessionState.Connected,
    id: ListId,
): ListDetailViewModel = koinViewModel { parametersOf(session, id.value) }

/** Work while the app is visible: automatic sync, the daily summary and the update check. */
@Composable
private fun ForegroundWork(session: SessionState.Connected) {
    // The rules for battery, battery saver and the sync settings are in SyncPolicy.
    val settings = koinInject<DeviceSettings>()
    val sessions = koinInject<SessionManager>()
    // The shared name may have changed on another device (ADR-0018).
    LaunchedEffect(session.account.localId) { sessions.folders.refreshFolderName() }
    // All shared folders sync, not only the shown one (ADR-0017).
    LaunchedEffect(sessions) {
        ForegroundSync({ sessions.allSessions().map { it.coordinator } }, settings).runWhileVisible()
    }
    SummaryLoop()
    LocalNetworkCheck(session)
    val updates = koinInject<UpdateChecker>()
    // At most once a day and only if the setting is on (UpdateChecker.check).
    LaunchedEffect(updates) { updates.check() }
}

/**
 * While the app is visible: refresh the daily summary every minute and plan the next background
 * run (ADR-0013). Refreshing also closes a summary dismissed on another device.
 */
@Composable
private fun SummaryLoop() {
    val notifier = koinInject<SummaryNotifier>()
    val scheduler = koinInject<SummaryScheduler>()
    val clock = koinInject<Clock>()
    val sessions = koinInject<SessionManager>()
    val controller = remember(sessions) { SummaryController(sessions::allSessions, notifier, clock) }
    LaunchedEffect(controller) {
        while (true) {
            controller.refresh()
            scheduler.schedule(controller.nextTrigger())
            delay(SUMMARY_CHECK_INTERVAL)
        }
    }
}

private const val LIST_PANE_WEIGHT = 0.4f
private val SUMMARY_CHECK_INTERVAL = 1.minutes
