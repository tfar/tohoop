package io.github.tfar.tohoop.main

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import io.github.tfar.tohoop.core.data.DeviceSettings
import io.github.tfar.tohoop.core.data.ForegroundSync
import io.github.tfar.tohoop.core.data.SessionManager
import io.github.tfar.tohoop.core.data.SessionState
import io.github.tfar.tohoop.core.data.SummaryController
import io.github.tfar.tohoop.core.data.SummaryNotifier
import io.github.tfar.tohoop.core.data.SummaryScheduler
import io.github.tfar.tohoop.core.data.UpdateChecker
import io.github.tfar.tohoop.core.model.ListId
import kotlinx.coroutines.delay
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
    UndoHost(session.coordinator) { Panes(session, backStack, open, back) }
}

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

private val SUMMARY_CHECK_INTERVAL = 1.minutes
