package io.github.tfar.tohoop.core.data

import io.github.tfar.tohoop.core.sync.CompactionResult
import io.github.tfar.tohoop.core.sync.Compactor
import io.github.tfar.tohoop.core.sync.EntityRef
import io.github.tfar.tohoop.core.sync.EntityType
import io.github.tfar.tohoop.core.sync.Fields
import io.github.tfar.tohoop.core.sync.InverseStep
import io.github.tfar.tohoop.core.sync.Op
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
import kotlinx.serialization.json.JsonPrimitive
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

/**
 * Plans one sync of the folder [localId] with [SyncTrigger.LOCAL_CHANGES] after [delay]. The
 * platform provides it (ADR-0017: one per folder). A planned sync takes later changes along.
 */
public fun interface FolderUploadScheduler {
    public suspend fun schedule(
        localId: String,
        delay: Duration,
    )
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
    /** Attachment files go up before the segments, orphans go after a compaction (ADR-0029). */
    private val attachments: AttachmentSync? = null,
) {
    private val policy = SyncPolicy(power, settings)
    private val viewState = MutableStateFlow(replica.state.materialize())
    private val lastOutcomeState = MutableStateFlow<SyncOutcome?>(null)
    private val history = UndoHistory()
    private val undoState = MutableStateFlow<UndoInfo?>(null)
    private val redoState = MutableStateFlow(false)

    /** The newest change of this session that [undo] would reverse, or null (ADR-0036). */
    public val undoable: StateFlow<UndoInfo?> = undoState.asStateFlow()

    /** True if [redo] has an undone change to apply again (ADR-0036). */
    public val redoable: StateFlow<Boolean> = redoState.asStateFlow()

    /** The visible repository content. Updates after local changes and syncs. */
    public val view: StateFlow<RepositoryView> = viewState.asStateFlow()

    public val lastOutcome: StateFlow<SyncOutcome?> = lastOutcomeState.asStateFlow()

    private val waitingState = MutableStateFlow(0)

    /** Local changes in the outbox, not uploaded yet (ADR-0050). */
    public val waiting: StateFlow<Int> = waitingState.asStateFlow()

    private val lastSuccessState = MutableStateFlow<Instant?>(null)

    /** When the last sync succeeded in this session, or null (ADR-0050). */
    public val lastSuccess: StateFlow<Instant?> = lastSuccessState.asStateFlow()

    /**
     * Applies a local change and plans its upload after the [SendDelay] setting. The change
     * can be undone (ADR-0019) unless [kind] is null, for example the registration of this
     * device. Pending deletes are written first: another change ends them.
     */
    public suspend fun change(
        kind: UndoKind? = UndoKind.CHANGE,
        block: Replica.() -> Unit,
    ) {
        withContext(replicaDispatcher) {
            writePendingDeletes()
            val (_, steps) = replica.captureInverse(block)
            if (kind != null) history.pushSteps(kind, steps)
            publish()
        }
        uploads.schedule(settings.sendDelay.first().duration)
    }

    /**
     * Hides the entities from [select] at once, but writes the delete only with
     * [commitPendingDeletes] or the next change, so [undo] can cancel it (ADR-0019 rule 3).
     */
    public suspend fun deleteLater(select: Replica.() -> List<EntityRef>) {
        withContext(replicaDispatcher) {
            // A second request for the same entities (a double tap or swipe) changes nothing: it
            // must not make the first delete final, or undo could not bring the entities back.
            val refs = replica.select().filterNot { it in history.pending }
            if (refs.isNotEmpty()) {
                writePendingDeletes()
                history.pushDelete(refs)
                publish()
            }
        }
    }

    /** Writes pending deletes. Call it when the undo snackbar closes or the app goes to the background. */
    public suspend fun commitPendingDeletes() {
        val wrote = withContext(replicaDispatcher) { writePendingDeletes().also { publish() } }
        if (wrote) uploads.schedule(settings.sendDelay.first().duration)
    }

    /**
     * Reverses the newest change of this session. Returns false if there is none. The inverse
     * of the undo becomes the redo step (ADR-0036).
     */
    public suspend fun undo(): Boolean {
        val entry =
            withContext(replicaDispatcher) {
                history.pop()?.also { entry ->
                    when (entry) {
                        is UndoHistory.Entry.Steps -> {
                            val (_, redo) = replica.captureInverse { applyInverse(entry.steps) }
                            // The undo of a creation deletes the item; the format cannot restore it.
                            val lossless = entry.steps.none { it is InverseStep.DeleteEntity }
                            history.pushRedo(UndoHistory.Redo.Steps(entry.kind, redo).takeIf { lossless })
                        }

                        is UndoHistory.Entry.PendingDelete -> {
                            history.pushRedo(UndoHistory.Redo.Delete(entry.refs))
                        }
                    }
                    publish()
                }
            }
        if (entry is UndoHistory.Entry.Steps) uploads.schedule(settings.sendDelay.first().duration)
        return entry != null
    }

    /** Applies the newest undone change again (ADR-0036). Returns false if there is none. */
    public suspend fun redo(): Boolean {
        val redo =
            withContext(replicaDispatcher) {
                history.popRedo()?.also { redo ->
                    when (redo) {
                        is UndoHistory.Redo.Steps -> {
                            writePendingDeletes()
                            val (_, steps) = replica.captureInverse { applyInverse(redo.steps) }
                            history.pushSteps(redo.kind, steps, fromRedo = true)
                        }

                        is UndoHistory.Redo.Delete -> {
                            writePendingDeletes()
                            history.pushDelete(redo.refs, fromRedo = true)
                        }
                    }
                    publish()
                }
            }
        if (redo is UndoHistory.Redo.Steps) uploads.schedule(settings.sendDelay.first().duration)
        return redo != null
    }

    /** Operations not uploaded yet. Read it on the replica dispatcher, for example in tests. */
    internal val pendingOps: List<Op> get() = replica.pendingOps

    private fun writePendingDeletes(): Boolean {
        val refs = history.takePending()
        refs.forEach { replica.delete(it) }
        return refs.isNotEmpty()
    }

    private fun publish() {
        viewState.value = replica.state.materialize().without(history.pending)
        waitingState.value = replica.pendingOps.size
        undoState.value = history.latest
        redoState.value = history.canRedo
    }

    public suspend fun sync(trigger: SyncTrigger): SyncOutcome =
        withContext(replicaDispatcher) {
            val outcome =
                policy.skip(trigger)
                    ?: SyncOutcome.Completed(syncWithAttachments(), clock.now()).also {
                        compactAfter(it)
                        checkClock(it)
                    }
            publish()
            lastOutcomeState.value = outcome
            if ((outcome as? SyncOutcome.Completed)?.result is SyncResult.Success) lastSuccessState.value = outcome.at
            outcome
        }

    /**
     * ADR-0027: compares this device's clock with the server and stores the offset in this
     * device's record when it changes. Not undoable: it is no user change.
     */
    private suspend fun checkClock(outcome: SyncOutcome.Completed) {
        val measured = engine.serverClock
        if (outcome.result !is SyncResult.Success || measured == null) return
        val report = ClockSkew.report(measured.offset)
        val stored =
            replica.state
                .materialize()
                .devices[replica.deviceId]
                ?.clockOffsetMinutes ?: 0
        if (ClockSkew.shouldWrite(stored, report)) {
            replica.setFields(
                EntityRef(EntityType.DEVICE, replica.deviceId.value),
                mapOf(Fields.CLOCK_OFFSET to JsonPrimitive(report)),
            )
            uploads.schedule(settings.sendDelay.first().duration)
        }
    }

    /** Files first, so a reference and its file usually arrive together (ADR-0029). */
    private suspend fun syncWithAttachments(): SyncResult {
        attachments?.uploadPending()
        return engine.sync(replica)
    }

    /** ADR-0003: any device compacts after a successful sync, at most once per day. */
    private suspend fun compactAfter(outcome: SyncOutcome.Completed) {
        if (compactor != null && outcome.result is SyncResult.Success) {
            // The result does not change what the user sees now. Failures retry with the next sync.
            val cleanup = settings.cleanupEnabled()
            val result = compactor.compact(replica, cleanup = cleanup)
            // Orphan files go with the daily compaction, only with the cleanup setting on (ADR-0029).
            if (cleanup && result is CompactionResult.Compacted) attachments?.deleteOrphans(replica.state.materialize())
        }
    }
}
