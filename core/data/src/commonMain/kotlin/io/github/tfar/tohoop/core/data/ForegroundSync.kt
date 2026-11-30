package io.github.tfar.tohoop.core.data

import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/**
 * Sync while the app is visible: once at the start, then on the timer of the
 * [SyncFrequency] setting. A changed setting takes effect at once. Every shared folder from
 * [coordinators] syncs (ADR-0017).
 */
public class ForegroundSync(
    private val coordinators: suspend () -> List<SyncCoordinator>,
    private val settings: DeviceSettings,
    /** Intervals for [SyncFrequency.SMART] (ADR-0024). Null: Smart uses its start value. */
    private val smart: SmartSync? = null,
) {
    /** Sync of one folder. */
    public constructor(coordinator: SyncCoordinator, settings: DeviceSettings) : this({ listOf(coordinator) }, settings)

    /** Runs until the caller's coroutine is cancelled, for example when the screen leaves. */
    public suspend fun runWhileVisible(): Nothing {
        coordinators().forEach { it.sync(SyncTrigger.APP_START) }
        settings.syncFrequency.collectLatest { frequency ->
            val fixed = frequency.whileOpen ?: awaitCancellation()
            while (true) {
                // Smart finds the interval anew each time: the day part may have changed.
                val interval = if (frequency == SyncFrequency.SMART) smart?.foregroundInterval() ?: fixed else fixed
                delay(interval)
                coordinators().forEach { it.sync(SyncTrigger.TIMER) }
            }
        }
        // collectLatest on a settings flow never completes; this line is not reached.
        awaitCancellation()
    }
}
