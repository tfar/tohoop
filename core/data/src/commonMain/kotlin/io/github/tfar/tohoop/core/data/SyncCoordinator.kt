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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Instant

/** What started a sync. [SyncPolicy] decides per trigger if the sync runs now. */
public enum class SyncTrigger {
    /** The user asked for it, for example with a "Sync now" button. Always runs. */
    MANUAL,

    /** The app became visible. Skipped in power save mode. */
    APP_START,

    /** The foreground timer or the periodic background work. Follows all sync settings. */
    TIMER,

    /** Local changes wait for [SendDelay], then go up together. Always runs. */
    LOCAL_CHANGES,

    /** The daily summary syncs first, so dismissals from other devices are known (ADR-0013). */
    DAILY_SUMMARY,
}

public sealed interface SyncOutcome {
    public data class Completed(
        val result: SyncResult,
        val at: Instant,
    ) : SyncOutcome

    /** Automatic sync is off while the device is in power save mode. */
    public data object SkippedPowerSave : SyncOutcome

    /** The device runs on battery, and the user wants to sync only on demand then. */
    public data object SkippedOnBattery : SyncOutcome

    /** The sync timer is off ([SyncFrequency.MANUAL]). */
    public data object SkippedManualOnly : SyncOutcome
}

/** Plans one sync with [SyncTrigger.LOCAL_CHANGES] after [delay]. A planned sync takes later changes along. */
public fun interface UploadScheduler {
    public suspend fun schedule(delay: Duration)

    public companion object {
        /** Plans nothing. For tests and previews: changes go up with the next sync. */
        public val None: UploadScheduler = UploadScheduler { }
    }
}

/**
 * Owns the [Replica] of the connected repository. All access runs on [replicaDispatcher],
 * which must run one task at a time (for example `Dispatchers.IO.limitedParallelism(1)`).
 */
public class SyncCoordinator internal constructor(
    private val replica: Replica,
    private val engine: SyncEngine,
    private val replicaDispatcher: CoroutineDispatcher,
    power: PowerState,
    private val clock: Clock,
    private val compactor: Compactor? = null,
    private val settings: DeviceSettings = DeviceSettings.InMemory(),
    private val uploads: UploadScheduler = UploadScheduler.None,
) {
    private val policy = SyncPolicy(power, settings)
    private val viewState = MutableStateFlow(replica.state.materialize())
    private val lastOutcomeState = MutableStateFlow<SyncOutcome?>(null)

    /** The visible repository content. Updates after local changes and syncs. */
    public val view: StateFlow<RepositoryView> = viewState.asStateFlow()

    public val lastOutcome: StateFlow<SyncOutcome?> = lastOutcomeState.asStateFlow()

    /** Applies a local change and plans its upload after the [SendDelay] setting. */
    public suspend fun change(block: Replica.() -> Unit) {
        withContext(replicaDispatcher) {
            replica.block()
            viewState.value = replica.state.materialize()
        }
        uploads.schedule(settings.sendDelay.first().duration)
    }

    public suspend fun sync(trigger: SyncTrigger): SyncOutcome =
        withContext(replicaDispatcher) {
            val outcome =
                policy.skip(trigger)
                    ?: SyncOutcome.Completed(engine.sync(replica), clock.now()).also { compactAfter(it) }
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
