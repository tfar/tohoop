package io.github.tfar.tohoop.main

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import io.github.tfar.tohoop.core.data.SessionState
import io.github.tfar.tohoop.core.data.SummaryController
import io.github.tfar.tohoop.core.data.SummaryNotifier
import io.github.tfar.tohoop.core.data.SummaryScheduler
import io.github.tfar.tohoop.core.data.SyncTrigger
import io.github.tfar.tohoop.core.model.ListId
import io.github.tfar.tohoop.core.ui.IconAction
import io.github.tfar.tohoop.core.ui.resources.ic_bar_chart
import io.github.tfar.tohoop.core.ui.resources.ic_group
import io.github.tfar.tohoop.feature.lists.ListsScreen
import io.github.tfar.tohoop.feature.lists.ListsViewModel
import io.github.tfar.tohoop.feature.people.PeopleScreen
import io.github.tfar.tohoop.feature.stats.StatsScreen
import io.github.tfar.tohoop.feature.tasks.ListDetailScreen
import io.github.tfar.tohoop.feature.tasks.ListDetailViewModel
import io.github.tfar.tohoop.resources.Res
import io.github.tfar.tohoop.resources.choose_list
import io.github.tfar.tohoop.resources.people_action
import io.github.tfar.tohoop.resources.stats_action
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import io.github.tfar.tohoop.core.ui.resources.Res as UiRes

/** Screens of the connected app. [Lists] is the root. */
private sealed interface Route {
    data object Lists : Route

    data class ListDetail(
        val id: ListId,
    ) : Route

    data object People : Route

    data object Stats : Route
}

// Save the back stack as strings, so it survives configuration changes and process death.
private val backStackSaver =
    listSaver<SnapshotStateList<Route>, String>(
        save = { stack -> stack.map { it.encode() } },
        restore = { saved -> mutableStateListOf(*saved.map(::decodeRoute).toTypedArray()) },
    )

private fun Route.encode(): String =
    when (this) {
        Route.Lists -> ""
        Route.People -> PEOPLE_KEY
        Route.Stats -> STATS_KEY
        is Route.ListDetail -> LIST_PREFIX + id.value
    }

private fun decodeRoute(saved: String): Route =
    when {
        saved == PEOPLE_KEY -> Route.People
        saved == STATS_KEY -> Route.Stats
        saved.startsWith(LIST_PREFIX) -> Route.ListDetail(ListId(saved.removePrefix(LIST_PREFIX)))
        else -> Route.Lists
    }

private const val PEOPLE_KEY = "people"
private const val STATS_KEY = "stats"
private const val LIST_PREFIX = "list:"

/** Width from which lists and the open list show side by side (Material window size class "expanded"). */
private val TWO_PANE_WIDTH = 840.dp

/**
 * The connected app: lists and list details, in one pane on compact screens and two panes on
 * large screens and desktop (AGENTS.md §7.4). Syncs automatically while visible.
 */
@Composable
internal fun MainScreen(session: SessionState.Connected) {
    LaunchedEffect(session.coordinator) {
        while (true) {
            // Skipped in battery saver mode (SyncCoordinator).
            session.coordinator.sync(SyncTrigger.AUTOMATIC)
            delay(FOREGROUND_SYNC_INTERVAL)
        }
    }
    SummaryLoop(session)
    val backStack = rememberSaveable(saver = backStackSaver) { mutableStateListOf<Route>(Route.Lists) }
    val open: (ListId) -> Unit = { id -> backStack.add(Route.ListDetail(id)) }
    val back: () -> Unit = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth >= TWO_PANE_WIDTH) {
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.weight(LIST_PANE_WEIGHT).fillMaxHeight()) {
                    ListsScreen(
                        listsViewModel(session),
                        onOpenList = { id -> replaceDetail(backStack, id) },
                        headerActions = { AppActions { route -> showOnly(backStack, route) } },
                    )
                }
                VerticalDivider()
                Box(Modifier.weight(1f - LIST_PANE_WEIGHT).fillMaxHeight()) {
                    Pane(backStack, back) { route ->
                        when (route) {
                            Route.Lists -> ChooseListHint()
                            Route.People -> PeopleScreen(koinViewModel { parametersOf(session) }, onBack = null)
                            Route.Stats -> StatsScreen(koinViewModel { parametersOf(session) }, onBack = null)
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
                    Route.Lists ->
                        ListsScreen(
                            listsViewModel(session),
                            onOpenList = open,
                            headerActions = { AppActions { route -> backStack.add(route) } },
                        )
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

/** Header actions of the lists screen that open app-level screens. */
@Composable
private fun AppActions(onOpen: (Route) -> Unit) {
    IconAction(UiRes.drawable.ic_bar_chart, stringResource(Res.string.stats_action), { onOpen(Route.Stats) })
    IconAction(UiRes.drawable.ic_group, stringResource(Res.string.people_action), { onOpen(Route.People) })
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

/**
 * While the app is visible: refresh the daily summary every minute and plan the next background
 * run (ADR-0013). Refreshing also closes a summary dismissed on another device.
 */
@Composable
private fun SummaryLoop(session: SessionState.Connected) {
    val notifier = koinInject<SummaryNotifier>()
    val scheduler = koinInject<SummaryScheduler>()
    val clock = koinInject<Clock>()
    val controller = remember(session) { SummaryController(session, notifier, clock) }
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
private val FOREGROUND_SYNC_INTERVAL = 5.minutes
