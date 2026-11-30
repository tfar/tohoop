package io.github.tfar.tohoop.core.data

import io.github.tfar.tohoop.core.model.ActivityProfile
import kotlinx.coroutines.flow.first
import kotlinx.datetime.TimeZone
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/**
 * Smart sync intervals (ADR-0024). Learns from the changes and completions that other devices
 * made in all folders, and gives the interval for now.
 */
public class SmartSync(
    private val sessions: suspend () -> List<SessionState.Connected>,
    private val settings: DeviceSettings,
    private val clock: Clock,
    private val timeZone: () -> TimeZone = { TimeZone.currentSystemDefault() },
) {
    /** The profile of the last 28 days. */
    public suspend fun profile(): ActivityProfile {
        val events =
            sessions().flatMap { session ->
                val me = session.account.deviceId
                val view = session.coordinator.view.value
                val changes =
                    view.taskHistory.values
                        .flatten()
                        .filter { it.device != null && it.device != me }
                        .map { it.at }
                changes + view.completions.filter { it.deviceId != me }.map { it.at }
            }
        return ActivityProfile.of(events, clock.now(), timeZone())
    }

    /** The interval while the app is open. Normal until there is enough history. */
    public suspend fun foregroundInterval(): Duration {
        val profile = profile()
        return if (profile.hasEnoughHistory) profile.foregroundInterval(clock.now()) else NORMAL_WHILE_OPEN
    }

    /**
     * True if a background run should sync now: the learned interval has passed since the last
     * background sync. The worker runs every 15 minutes; a small tolerance keeps a 15-minute
     * interval from skipping every second run.
     */
    public suspend fun backgroundSyncDue(): Boolean {
        val last = settings.lastBackgroundSync.first() ?: return true
        val profile = profile()
        val now = clock.now()
        val interval = if (profile.hasEnoughHistory) profile.backgroundInterval(now) else NORMAL_IN_BACKGROUND
        return now - last >= interval - TOLERANCE
    }

    public suspend fun markBackgroundSync() {
        settings.setLastBackgroundSync(clock.now())
    }

    private companion object {
        val NORMAL_WHILE_OPEN: Duration = requireNotNull(SyncFrequency.NORMAL.whileOpen)
        val NORMAL_IN_BACKGROUND: Duration = requireNotNull(SyncFrequency.NORMAL.inBackground)
        val TOLERANCE: Duration = 5.minutes
    }
}
