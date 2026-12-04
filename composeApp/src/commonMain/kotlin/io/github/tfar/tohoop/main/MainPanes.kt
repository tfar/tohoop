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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteItem
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffoldDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import androidx.window.core.layout.WindowWidthSizeClass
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
import io.github.tfar.tohoop.feature.tasks.TimerBar
import io.github.tfar.tohoop.feature.tasks.TimerViewModel
import io.github.tfar.tohoop.resources.Res
import io.github.tfar.tohoop.resources.choose_list
import io.github.tfar.tohoop.resources.folders_action
import io.github.tfar.tohoop.resources.folders_all
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** Material's list pane width. The detail pane gets the rest, at least the same width. */
private val LIST_PANE_WIDTH = 360.dp

/** Content width from which lists and the open screen show side by side. */
private val TWO_PANE_WIDTH = LIST_PANE_WIDTH * 2

/**
 * The destinations in a bar or a rail (ADR-0037), and their screens. In Lists, a content area
 * of [TWO_PANE_WIDTH] or more shows the lists and the open screen side by side.
 */
@Composable
internal fun Panes(
    session: SessionState.Connected,
    backStack: SnapshotStateList<Route>,
    open: (ListId) -> Unit,
    back: () -> Unit,
) {
    val adaptive = currentWindowAdaptiveInfo()
    val compact = adaptive.windowSizeClass.windowWidthSizeClass == WindowWidthSizeClass.COMPACT
    val current = backStack.destination()
    val merged = rememberAllFolders() != null
    var asking by remember { mutableStateOf<Destination?>(null) }
    val choose: (Destination) -> Unit = { destination ->
        // In the merged overview, People and Statistics first ask for the folder (ADR-0032).
        val needsFolder = destination == Destination.PEOPLE || destination == Destination.STATS
        if (merged && needsFolder && destination != current) asking = destination else backStack.select(destination)
    }
    // A compact window hides the bar below a destination: an open list, Settings, About.
    val type =
        if (compact && !backStack.atDestinationRoot()) {
            NavigationSuiteType.None
        } else {
            NavigationSuiteScaffoldDefaults.navigationSuiteType(adaptive)
        }
    NavigationSuiteScaffold(
        navigationItems = {
            Destination.entries.forEach { destination ->
                NavigationSuiteItem(
                    selected = destination == current,
                    onClick = { choose(destination) },
                    icon = { Icon(painterResource(destination.icon), contentDescription = null) },
                    label = { Text(stringResource(destination.label)) },
                    navigationSuiteType = type,
                )
            }
        },
        navigationSuiteType = type,
    ) {
        // The timer bar sits below every screen while I time a chore (ADR-0053).
        val timer = koinViewModel<TimerViewModel>(key = "timer-${session.account.localId}") { parametersOf(session) }
        val timing by timer.state.collectAsStateWithLifecycle()
        Column(Modifier.fillMaxSize()) {
            BoxWithConstraints(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    // The bar takes the system navigation bar's space below it.
                    .then(
                        if (timing.timer !=
                            null
                        ) {
                            Modifier.consumeWindowInsets(WindowInsets.navigationBars)
                        } else {
                            Modifier
                        },
                    ),
            ) {
                if (maxWidth >= TWO_PANE_WIDTH && current == Destination.LISTS) {
                    TwoPanes(session, backStack, open, back)
                } else {
                    Pane(backStack, back) { route ->
                        // A destination's first screen has no back button: the bar or rail leads away.
                        Screen(session, route, backStack, open, onBack = back.takeUnless { route == current.route })
                    }
                }
            }
            TimerBar(timer)
        }
    }
    asking?.let { destination -> FolderAsk(session, destination, onDone = { asking = null }, backStack::select) }
}

/** The lists on the left; the open list, Settings or About on the right. */
@Composable
private fun TwoPanes(
    session: SessionState.Connected,
    backStack: SnapshotStateList<Route>,
    open: (ListId) -> Unit,
    back: () -> Unit,
) {
    Row(Modifier.fillMaxSize()) {
        Box(Modifier.width(LIST_PANE_WIDTH).fillMaxHeight()) {
            ListsPane(
                session,
                onOpenList = { id -> replaceDetail(backStack, id) },
                onOpenSettings = { showOnly(backStack, Route.Settings) },
            )
        }
        VerticalDivider()
        Box(Modifier.weight(1f).fillMaxHeight()) {
            Pane(backStack, back) { route ->
                // Only About, below Settings, goes back inside the pane.
                Screen(
                    session,
                    route,
                    backStack,
                    open,
                    onBack = back.takeIf { route == Route.About },
                    detailPane = true,
                )
            }
        }
    }
}

/** The screen of [route]. [onBack] is null for a screen without a back button. */
@Composable
private fun Screen(
    session: SessionState.Connected,
    route: Route,
    backStack: SnapshotStateList<Route>,
    open: (ListId) -> Unit,
    onBack: (() -> Unit)?,
    detailPane: Boolean = false,
) {
    when (route) {
        Route.Lists -> {
            // In two panes the lists are on the left, and the right pane asks for a list.
            if (detailPane) {
                ChooseListHint()
            } else {
                ListsPane(session, onOpenList = open, onOpenSettings = { backStack.add(Route.Settings) })
            }
        }

        Route.People -> {
            PeopleScreen(koinViewModel { parametersOf(session) }, onBack = onBack)
        }

        Route.Stats -> {
            StatsScreen(koinViewModel { parametersOf(session) }, onBack = onBack)
        }

        Route.AllTasks -> {
            AllTasksPane(session, open, onBack = onBack)
        }

        Route.Settings -> {
            SettingsScreen(
                koinViewModel(),
                onBack = onBack,
                onOpenAbout = { backStack.add(Route.About) },
                notifications = koinViewModel(),
            )
        }

        Route.About -> {
            AboutScreen(koinViewModel(), onBack = onBack)
        }

        is Route.ListDetail -> {
            ListDetailScreen(
                detailViewModel(session, route.id),
                onBack = onBack,
                onOpenList = open,
                focusAdd = route.focusAdd,
            )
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
    onOpenSettings: () -> Unit,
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
        headerActions = { AppActions(session.coordinator, onOpenSettings) },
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
