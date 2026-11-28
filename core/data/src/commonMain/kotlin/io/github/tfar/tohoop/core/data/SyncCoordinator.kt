package io.github.tfar.tohoop.core.data

import io.github.tfar.tohoop.core.sync.Compactor
import io.github.tfar.tohoop.core.sync.Replica
import io.github.tfar.tohoop.core.sync.RepositoryView
import io.github.tfar.tohoop.core.sync.SyncEngine
import io.github.tfar.tohoop.core.sync.SyncResult
import io.github.tfar.tohoop.core.sync.materialize
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlin.time.Clock
import kotlin.time.Instant

/** What started a sync. Only [AUTOMATIC] syncs respect power save mode. */
public enum class SyncTrigger {
    /** The user asked for it, for example with a "Sync now" button. Always runs. */
    MANUAL,

    /** A timer, a background job or a local change. Skipped in power save mode. */
    AUTOMATIC,
}

public sealed interface SyncOutcome {
    public data class Completed(
        val result: SyncResult,
        val at: Instant,
    ) : SyncOutcome

    /** Automatic sync is off while the device is in power save mode. */
    public data object SkippedPowerSave : SyncOutcome
}

/**
 * Owns the [Replica] of the connected repository. All access runs on [replicaDispatcher],
 * which must run one task at a time (for example `Dispatchers.IO.limitedParallelism(1)`).
 */
public class SyncCoordinator internal constructor(
    private val replica: Replica,
    private val engine: SyncEngine,
    private val replicaDispatcher: CoroutineDispatcher,
    private val power: PowerState,
    private val clock: Clock,
    private val compactor: Compactor? = null,
    private val settings: DeviceSettings = DeviceSettings.InMemory(),
) {
    private val viewState = MutableStateFlow(replica.state.materialize())
    private val lastOutcomeState = MutableStateFlow<SyncOutcome?>(null)

    /** The visible repository content. Updates after local changes and syncs. */
    public val view: StateFlow<RepositoryView> = viewState.asStateFlow()

    public val lastOutcome: StateFlow<SyncOutcome?> = lastOutcomeState.asStateFlow()

    /** Applies a local change. The change is uploaded with the next sync. */
    public suspend fun change(block: Replica.() -> Unit): Unit =
        withContext(replicaDispatcher) {
            replica.block()
            viewState.value = replica.state.materialize()
        }

    public suspend fun sync(trigger: SyncTrigger): SyncOutcome =
        withContext(replicaDispatcher) {
            val outcome =
                if (trigger == SyncTrigger.AUTOMATIC && power.isPowerSaveMode()) {
                    SyncOutcome.SkippedPowerSave
                } else {
                    SyncOutcome.Completed(engine.sync(replica), clock.now()).also { compactAfter(it) }
                }
            viewState.value = replica.state.materialize()
            lastOutcomeState.value = outcome
            outcome
        }

    /** ADR-0003: any device compacts after a successful sync, at most once per day. */
    private suspend fun compactAfter(outcome: SyncOutcome.Completed) {
        if (compactor != null && outcome.result is SyncResult.Success) {
            // The result does not change what the user sees now. Failures retry with the next sync.
            compactor.compact(replica, cleanup = settings.cleanupEnabled())
        }
    }
}
