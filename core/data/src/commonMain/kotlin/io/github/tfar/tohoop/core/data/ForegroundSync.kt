package io.github.tfar.tohoop.core.data

import kotlinx.coroutines.delay
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/** Sync while the app is visible: once at the start, then on a timer. */
public class ForegroundSync(
    private val coordinator: SyncCoordinator,
    private val interval: Duration = DEFAULT_INTERVAL,
) {
    /** Runs until the caller's coroutine is cancelled, for example when the screen leaves. */
    public suspend fun runWhileVisible(): Nothing {
        while (true) {
            coordinator.sync(SyncTrigger.AUTOMATIC)
            delay(interval)
        }
    }

    private companion object {
        val DEFAULT_INTERVAL = 5.minutes
    }
}
