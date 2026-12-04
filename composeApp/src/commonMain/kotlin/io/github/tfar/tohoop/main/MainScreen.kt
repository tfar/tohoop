package io.github.tfar.tohoop.main

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import io.github.tfar.tohoop.AppRequest
import io.github.tfar.tohoop.AppRequests
import io.github.tfar.tohoop.core.data.DeviceSettings
import io.github.tfar.tohoop.core.data.ForegroundSync
import io.github.tfar.tohoop.core.data.ReminderController
import io.github.tfar.tohoop.core.data.ReminderLog
import io.github.tfar.tohoop.core.data.ReminderNotifier
import io.github.tfar.tohoop.core.data.ReminderScheduler
import io.github.tfar.tohoop.core.data.SessionManager
import io.github.tfar.tohoop.core.data.SessionState
import io.github.tfar.tohoop.core.data.SmartSync
import io.github.tfar.tohoop.core.data.SummaryController
import io.github.tfar.tohoop.core.data.SummaryNotifier
import io.github.tfar.tohoop.core.data.SummaryScheduler
import io.github.tfar.tohoop.core.data.TimerController
import io.github.tfar.tohoop.core.data.TimerNotifier
import io.github.tfar.tohoop.core.data.UpdateChecker
import io.github.tfar.tohoop.core.model.ListId
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import org.koin.compose.koinInject
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes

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
    HandleRequests(backStack)
    HandleListRequests(session, backStack)
    UndoHost(session.coordinator) { Panes(session, backStack, open, back) }
}

/** Opens the screen of each [AppRequest], for example from the desktop menu bar (ADR-0025). */
@Composable
private fun HandleRequests(backStack: SnapshotStateList<Route>) {
    val requests = koinInject<AppRequests>()
    LaunchedEffect(requests) {
        requests.requests.filterNotNull().collect { pending ->
            val route =
                when (pending.request) {
                    AppRequest.LISTS, AppRequest.NEW_LIST -> null
                    AppRequest.PEOPLE -> Route.People
                    AppRequest.STATISTICS -> Route.Stats
                    AppRequest.ALL_TASKS, AppRequest.PLAN_THE_DAY -> Route.AllTasks
                    AppRequest.SETTINGS -> Route.Settings
                    AppRequest.ABOUT -> Route.About
                }
            backStack.retainAll { it == Route.Lists }
            route?.let(backStack::add)
            // The lists pane opens the dialog of NEW_LIST, and All tasks opens "Plan the day";
            // they mark it done themselves.
            if (pending.request != AppRequest.NEW_LIST &&
                pending.request != AppRequest.PLAN_THE_DAY
            ) {
                requests.done(pending)
            }
        }
    }
}

/**
 * Opens the list of a widget or shortcut (ADR-0030). A list of another shared folder first
 * switches the folder; the new folder's screen then handles the request.
 */
@Composable
private fun HandleListRequests(
    session: SessionState.Connected,
    backStack: SnapshotStateList<Route>,
) {
    val requests = koinInject<AppRequests>()
    val sessions = koinInject<SessionManager>()
    LaunchedEffect(requests, session) {
        requests.listRequests.filterNotNull().collect { pending ->
            val known = sessions.folderList.value.any { it.localId == pending.folder }
            if (known && pending.folder != session.account.localId) {
                sessions.folders.switchTo(pending.folder)
                return@collect
            }
            if (known && pending.list in session.coordinator.view.value.lists) {
                backStack.retainAll { it == Route.Lists }
                backStack.add(Route.ListDetail(pending.list, pending.focusAdd))
            }
            requests.done(pending)
        }
    }
}

/** Work while the app is visible: automatic sync, the daily summary and the update check. */
@Composable
private fun ForegroundWork(session: SessionState.Connected) {
    // The rules for battery, battery saver and the sync settings are in SyncPolicy.
    val settings = koinInject<DeviceSettings>()
    val sessions = koinInject<SessionManager>()
    val smart = koinInject<SmartSync>()
    // Names and descriptions may have changed on other devices (ADR-0018, ADR-0031): all folders.
    LaunchedEffect(session.account.localId) { sessions.folders.refreshFolderNames() }
    // All shared folders sync, not only the shown one (ADR-0017).
    LaunchedEffect(sessions) {
        ForegroundSync({ sessions.allSessions().map { it.coordinator } }, settings, smart).runWhileVisible()
    }
    SummaryLoop()
    ReminderLoop()
    TimerLoop(session)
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

/** While the app runs: show due personal reminders and plan the next one (ADR-0044). */
@Composable
internal fun ReminderLoop() {
    val notifier = koinInject<ReminderNotifier>()
    val scheduler = koinInject<ReminderScheduler>()
    val log = koinInject<ReminderLog>()
    val clock = koinInject<Clock>()
    val sessions = koinInject<SessionManager>()
    val controller = remember(sessions) { ReminderController(sessions::allSessions, notifier, log, scheduler, clock) }
    LaunchedEffect(controller) {
        while (true) {
            controller.refresh()
            delay(SUMMARY_CHECK_INTERVAL)
        }
    }
}

/**
 * While the app runs: keep the timer notification in step (ADR-0053). It follows each change of
 * the shown folder and checks all folders every minute.
 */
@Composable
private fun TimerLoop(session: SessionState.Connected) {
    val notifier = koinInject<TimerNotifier>()
    val clock = koinInject<Clock>()
    val sessions = koinInject<SessionManager>()
    val controller = remember(sessions) { TimerController(sessions::allSessions, notifier, clock) }
    LaunchedEffect(controller, session) { session.coordinator.view.collect { controller.refresh() } }
    LaunchedEffect(controller) {
        while (true) {
            delay(SUMMARY_CHECK_INTERVAL)
            controller.refresh()
        }
    }
}

private val SUMMARY_CHECK_INTERVAL = 1.minutes
