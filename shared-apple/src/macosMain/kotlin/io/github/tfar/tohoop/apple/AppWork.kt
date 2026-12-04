package io.github.tfar.tohoop.apple

import io.github.tfar.tohoop.core.data.DeviceSettings
import io.github.tfar.tohoop.core.data.ForegroundSync
import io.github.tfar.tohoop.core.data.ReminderController
import io.github.tfar.tohoop.core.data.SessionManager
import io.github.tfar.tohoop.core.data.SessionState
import io.github.tfar.tohoop.core.data.SmartSync
import io.github.tfar.tohoop.core.data.SummaryController
import io.github.tfar.tohoop.core.data.SummaryNotifier
import io.github.tfar.tohoop.core.data.SummaryScheduler
import io.github.tfar.tohoop.core.data.UpdateChecker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes

/**
 * The work of the running app, as `ForegroundWork` in the Compose app: sync on the timer of the
 * sync setting (ADR-0024), the daily summary and dock badge every minute (ADR-0013, ADR-0025),
 * the daily update check (ADR-0014) and the folder names (ADR-0018). A desktop app is in the
 * foreground while it runs, so it all runs until the app quits.
 */
internal class AppWork(
    private val sessions: SessionManager,
    private val settings: DeviceSettings,
    private val smart: SmartSync,
    private val notifier: SummaryNotifier,
    private val scheduler: SummaryScheduler,
    private val updates: UpdateChecker,
    private val clock: Clock,
    private val reminders: ReminderController,
) {
    fun start(scope: CoroutineScope) {
        scope.launch {
            // All shared folders sync, not only the shown one (ADR-0017).
            ForegroundSync({ sessions.allSessions().map { it.coordinator } }, settings, smart).runWhileVisible()
        }
        scope.launch {
            val controller = SummaryController(sessions::allSessions, notifier, clock)
            while (true) {
                controller.refresh()
                scheduler.schedule(controller.nextTrigger())
                delay(SUMMARY_CHECK_INTERVAL)
            }
        }
        // Personal reminders while the app runs (ADR-0044).
        scope.launch {
            while (true) {
                reminders.refresh()
                delay(SUMMARY_CHECK_INTERVAL)
            }
        }
        // At most once a day and only if the setting is on (UpdateChecker.check).
        scope.launch { updates.check() }
        // Names and descriptions may have changed on other devices (ADR-0018, ADR-0031).
        scope.launch {
            sessions.state
                .map { (it as? SessionState.Connected)?.account?.localId }
                .filterNotNull()
                .distinctUntilChanged()
                .collect { sessions.folders.refreshFolderNames() }
        }
    }

    private companion object {
        val SUMMARY_CHECK_INTERVAL = 1.minutes
    }
}
