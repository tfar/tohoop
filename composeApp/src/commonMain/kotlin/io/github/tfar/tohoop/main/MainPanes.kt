package io.github.tfar.tohoop.main

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import io.github.tfar.tohoop.AppRequest
import io.github.tfar.tohoop.AppRequests
import io.github.tfar.tohoop.core.data.SessionState
import io.github.tfar.tohoop.core.model.ListId
import io.github.tfar.tohoop.core.ui.LocalMotion
import io.github.tfar.tohoop.core.ui.Motion
import io.github.tfar.tohoop.feature.lists.FolderSource
import io.github.tfar.tohoop.feature.lists.ListsScreen
import io.github.tfar.tohoop.feature.lists.ListsViewModel
import io.github.tfar.tohoop.feature.people.PeopleScreen
import io.github.tfar.tohoop.feature.settings.AboutScreen
import io.github.tfar.tohoop.feature.settings.SettingsScreen
import io.github.tfar.tohoop.feature.stats.StatsScreen
import io.github.tfar.tohoop.feature.tasks.ListDetailScreen
import io.github.tfar.tohoop.feature.tasks.ListDetailViewModel
import io.github.tfar.tohoop.resources.Res
import io.github.tfar.tohoop.resources.choose_list
import io.github.tfar.tohoop.resources.folders_action
import io.github.tfar.tohoop.resources.folders_all
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** Width from which lists and the open list show side by side (Material window size class "expanded"). */
private val TWO_PANE_WIDTH = 840.dp

private const val LIST_PANE_WEIGHT = 0.4f

/** One pane on compact screens, two panes from [TWO_PANE_WIDTH]. */
@Composable
internal fun Panes(
    session: SessionState.Connected,
    backStack: SnapshotStateList<Route>,
    open: (ListId) -> Unit,
    back: () -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth >= TWO_PANE_WIDTH) {
            TwoPanes(session, backStack, open, back)
        } else {
            OnePane(session, backStack, open, back)
        }
    }
}

/** The lists on the left, the chosen screen on the right. */
@Composable
private fun TwoPanes(
    session: SessionState.Connected,
    backStack: SnapshotStateList<Route>,
    open: (ListId) -> Unit,
    back: () -> Unit,
) {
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
                    Route.Lists -> {
                        ChooseListHint()
                    }

                    Route.People -> {
                        PeopleScreen(koinViewModel { parametersOf(session) }, onBack = null)
                    }

                    Route.Stats -> {
                        StatsScreen(koinViewModel { parametersOf(session) }, onBack = null)
                    }

                    Route.AllTasks -> {
                        AllTasksPane(session, open, onBack = null)
                    }

                    Route.Settings -> {
                        SettingsScreen(koinViewModel(), onBack = null, onOpenAbout = { backStack.add(Route.About) })
                    }

                    Route.About -> {
                        AboutScreen(koinViewModel(), onBack = back)
                    }

                    is Route.ListDetail -> {
                        ListDetailScreen(
                            detailViewModel(session, route.id),
                            onBack = null,
                            onOpenList = open,
                            focusAdd = route.focusAdd,
                        )
                    }
                }
            }
        }
    }
}

/** One screen at a time, for compact widths. */
@Composable
private fun OnePane(
    session: SessionState.Connected,
    backStack: SnapshotStateList<Route>,
    open: (ListId) -> Unit,
    back: () -> Unit,
) {
    Pane(backStack, back) { route ->
        when (route) {
            Route.People -> {
                PeopleScreen(koinViewModel { parametersOf(session) }, onBack = back)
            }

            Route.Stats -> {
                StatsScreen(koinViewModel { parametersOf(session) }, onBack = back)
            }

            Route.AllTasks -> {
                AllTasksPane(session, open, onBack = back)
            }

            Route.Settings -> {
                SettingsScreen(koinViewModel(), onBack = back, onOpenAbout = { backStack.add(Route.About) })
            }

            Route.About -> {
                AboutScreen(koinViewModel(), onBack = back)
            }

            Route.Lists -> {
                ListsPane(session, onOpenList = open) { route -> backStack.add(route) }
            }

            is Route.ListDetail -> {
                ListDetailScreen(
                    detailViewModel(session, route.id),
                    onBack = back,
                    onOpenList = open,
                    focusAdd = route.focusAdd,
                )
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
    val motion = LocalMotion.current
    NavDisplay(
        backStack = backStack,
        onBack = onBack,
        // Each entry gets its own saved state and ViewModel store. Leaving a list clears its ViewModel.
        entryDecorators =
            listOf(
                rememberSaveableStateHolderNavEntryDecorator(),
                rememberViewModelStoreNavEntryDecorator(),
            ),
        // Material shared axis X: forward slides in from the end, back from the start (ADR-0023).
        transitionSpec = { sharedAxis(motion, forward = true) },
        popTransitionSpec = { sharedAxis(motion, forward = false) },
        predictivePopTransitionSpec = { sharedAxis(motion, forward = false) },
        entryProvider = { route -> NavEntry(route) { content(it) } },
    )
}

/** A short horizontal slide with a fade. No motion with reduced motion. */
private fun sharedAxis(
    motion: Motion,
    forward: Boolean,
): ContentTransform {
    if (motion.reduced) return EnterTransition.None togetherWith ExitTransition.None
    val sign = if (forward) 1 else -1
    val enter =
        slideInHorizontally(motion.slowSpatial()) { sign * it / AXIS_FRACTION } + fadeIn(motion.defaultEffects())
    val exit =
        slideOutHorizontally(motion.slowSpatial()) { -sign * it / AXIS_FRACTION } + fadeOut(motion.defaultEffects())
    return enter togetherWith exit
}

/** The slide covers a tenth of the width, as in Material's shared axis pattern. */
private const val AXIS_FRACTION = 10

/**
 * The lists of the shown folder, or of all folders (ADR-0032). The title is the folder name, or
 * "All folders", and opens the folder menu (ADR-0017).
 */
@Composable
private fun ListsPane(
    session: SessionState.Connected,
    onOpenList: (ListId) -> Unit,
    onOpenRoute: (Route) -> Unit,
) {
    var folderMenu by remember { mutableStateOf(false) }
    val all = rememberAllFolders()
    val viewModel = listsViewModel(all ?: listOf(FolderSource(session)))
    val requests = koinInject<AppRequests>()
    // "New list" from the desktop menu bar (ADR-0025).
    LaunchedEffect(requests, viewModel) {
        requests.requests.filterNotNull().filter { it.request == AppRequest.NEW_LIST }.collect { pending ->
            viewModel.events.onCreate(folder = session.account.localId)
            requests.done(pending)
        }
    }
    ListsScreen(
        viewModel,
        notice = { ClockNotice(session) },
        onOpenList = onOpenList,
        // A list of another folder opens after the switch to that folder (ADR-0032).
        onOpenListIn = { folder, id ->
            if (folder == session.account.localId) onOpenList(id) else requests.openList(folder, id, focusAdd = false)
        },
        headerActions = { MergedAwareActions(session, merged = all != null, onOpenRoute) },
        title = if (all != null) stringResource(Res.string.folders_all) else session.account.displayName,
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
private fun listsViewModel(sources: List<FolderSource>): ListsViewModel =
    // A new ViewModel when the folders, their names or looks change.
    koinViewModel(
        key = "lists:" + sources.joinToString { "${it.folder}|${it.name}|${it.look}" },
    ) { parametersOf(sources) }

@Composable
private fun detailViewModel(
    session: SessionState.Connected,
    id: ListId,
): ListDetailViewModel = koinViewModel { parametersOf(session, id.value) }
