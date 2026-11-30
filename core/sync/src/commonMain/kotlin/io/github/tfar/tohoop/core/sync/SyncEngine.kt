package io.github.tfar.tohoop.core.sync

import io.github.tfar.tohoop.core.model.DeviceId

/** Why reading the segments of one device stopped before the newest segment. */
public enum class StallReason {
    /** A sequence number is missing. The upload may still be in progress. */
    MISSING_SEGMENT,

    /** A segment does not parse. It may be a partial upload or damaged. */
    INVALID_SEGMENT,

    /** A segment uses operations of a newer app version. */
    UNSUPPORTED_OPERATION,

    /** A segment contains operations whose HLC names another device. */
    FOREIGN_OPERATION,

    /** A segment is larger than [SyncEngine.MAX_SEGMENT_BYTES]. */
    SEGMENT_TOO_LARGE,
}

public data class SyncReport(
    val uploadedOps: Int,
    val appliedOps: Int,
    /** True if the repository folder tag did not change, so no segments were read. */
    val remoteUnchanged: Boolean,
    val stalledDevices: Map<DeviceId, StallReason>,
)

public sealed interface SyncFailure {
    public data class RemoteUnavailable(
        val message: String,
    ) : SyncFailure

    /** The folder has no `tohoop.json`, or the file is malformed. */
    public data object NotARepository : SyncFailure

    /** The repository uses a newer format. Update the app. Nothing was written. */
    public data class UnsupportedFormat(
        val formatVersion: String,
    ) : SyncFailure

    /** Another file already uses this device's next segment name, even after a retry. */
    public data class SequenceConflict(
        val sequence: Long,
    ) : SyncFailure
}

public sealed interface SyncResult {
    public data class Success(
        val report: SyncReport,
    ) : SyncResult

    public data class Failure(
        val failure: SyncFailure,
    ) : SyncResult
}

/**
 * Exchanges operations between a [Replica] and the shared folder (ADR-0002):
 *
 * 1. Check `tohoop.json` once per engine. Refuse a newer major format.
 * 2. Upload the outbox as one new, immutable segment.
 * 3. Stop if the repository folder tag did not change since the last read.
 * 4. Merge a newer snapshot from `HEAD.json`, if any (ADR-0003). It moves the cursors.
 * 5. Read new segments of every other device in sequence order. Stop at a gap.
 *
 * Do not call [sync] concurrently for the same replica.
 */
public class SyncEngine(
    private val remote: RemoteStore,
    private val compressor: Compressor,
) {
    /** The server clock at the newest response (ADR-0027). */
    public val serverClock: ServerClock? get() = remote.serverClock

    private val reader = SegmentReader(remote, compressor)
    private val snapshots = SnapshotReader(remote, compressor)
    private var checkedRepoId: String? = null

    public suspend fun sync(replica: Replica): SyncResult =
        when (
            val result =
                checkMarker()
                    .then { upload(replica) }
                    .then { uploaded -> pull(replica, uploaded) }
        ) {
            is Step.Done -> SyncResult.Success(result.value)
            is Step.Failed -> SyncResult.Failure(result.failure)
        }

    private suspend fun checkMarker(): Step<Unit> {
        if (checkedRepoId != null) return Step.Done(Unit)
        return remote
            .read(RepositoryLayout.MARKER)
            .toStep(onNotFound = { Step.Failed(SyncFailure.NotARepository) })
            .then(::acceptMarker)
    }

    private fun acceptMarker(bytes: ByteArray): Step<Unit> {
        val marker = RepositoryMarker.parse(bytes).getOrNull()
        val major = marker?.majorVersion
        return when {
            marker == null || major == null -> {
                Step.Failed(SyncFailure.NotARepository)
            }

            major > RepositoryMarker.CURRENT_MAJOR_VERSION -> {
                Step.Failed(
                    SyncFailure.UnsupportedFormat(marker.formatVersion),
                )
            }

            else -> {
                checkedRepoId = marker.repoId
                Step.Done(Unit)
            }
        }
    }

    private suspend fun upload(replica: Replica): Step<Int> {
        val ops = replica.pendingOps
        if (ops.isEmpty()) return Step.Done(0)
        // The segment holds only the newest write of each field (ADR-0028); all ops count as sent.
        val content = compressor.compress(OpCodec.encode(OutboxMerge.merge(ops)))
        return tryUpload(replica, content, ops.size, attemptsLeft = UPLOAD_ATTEMPTS)
    }

    private suspend fun tryUpload(
        replica: Replica,
        content: ByteArray,
        count: Int,
        attemptsLeft: Int,
    ): Step<Int> {
        val path = RepositoryLayout.segmentPath(replica.deviceId, replica.nextSequence)
        return when (val result = remote.createNew(path, content)) {
            is RemoteResult.Ok -> {
                accepted(replica, count)
            }

            // A lost response to an earlier upload leaves the same file behind.
            RemoteResult.AlreadyExists if isSameFile(path, content) -> {
                accepted(replica, count)
            }

            RemoteResult.AlreadyExists if attemptsLeft > 1 -> {
                replica.nextSequence = (highestOwnSequence(replica) ?: replica.nextSequence) + 1
                tryUpload(replica, content, count, attemptsLeft - 1)
            }

            RemoteResult.AlreadyExists -> {
                Step.Failed(SyncFailure.SequenceConflict(replica.nextSequence))
            }

            else -> {
                Step.Failed(result.toFailure())
            }
        }
    }

    private fun accepted(
        replica: Replica,
        count: Int,
    ): Step<Int> {
        replica.sync.markUploaded(count)
        return Step.Done(count)
    }

    private suspend fun isSameFile(
        path: String,
        content: ByteArray,
    ): Boolean = (remote.read(path) as? RemoteResult.Ok)?.value?.contentEquals(content) == true

    private suspend fun highestOwnSequence(replica: Replica): Long? =
        (remote.list(RepositoryLayout.deviceFolder(replica.deviceId)) as? RemoteResult.Ok)
            ?.value
            ?.mapNotNull { RepositoryLayout.parseSegmentName(it.name) }
            ?.maxOrNull()

    private suspend fun pull(
        replica: Replica,
        uploaded: Int,
    ): Step<SyncReport> =
        remote.folderTag(RepositoryLayout.ROOT).toStep().then { tag ->
            if (uploaded == 0 && tag == replica.lastRepositoryTag) {
                Step.Done(SyncReport(uploaded, appliedOps = 0, remoteUnchanged = true, stalledDevices = emptyMap()))
            } else {
                snapshots.mergeCurrent(replica).then { reader.download(replica) }.map { download ->
                    // Store the tag read before the listing: changes made during the read show up next time.
                    replica.sync.completeRead(tag)
                    SyncReport(uploaded, download.applied, remoteUnchanged = false, stalledDevices = download.stalled)
                }
            }
        }

    public companion object {
        /** Segments above this size, before or after decompression, are rejected (AGENTS.md §11.4). */
        public const val MAX_SEGMENT_BYTES: Int = 8 * 1024 * 1024
        private const val UPLOAD_ATTEMPTS = 2
    }
}

/** An intermediate result inside [SyncEngine]. A failure skips all later steps. */
internal sealed interface Step<out T> {
    data class Done<T>(
        val value: T,
    ) : Step<T>

    data class Failed(
        val failure: SyncFailure,
    ) : Step<Nothing>
}

internal inline fun <A, B> Step<A>.then(next: (A) -> Step<B>): Step<B> =
    when (this) {
        is Step.Done -> next(value)
        is Step.Failed -> this
    }

internal inline fun <A, B> Step<A>.map(transform: (A) -> B): Step<B> = then { Step.Done(transform(it)) }

internal inline fun <T> RemoteResult<T>.toStep(
    onNotFound: () -> Step<T> = { Step.Failed(SyncFailure.RemoteUnavailable("Not found")) },
): Step<T> =
    when (this) {
        is RemoteResult.Ok -> Step.Done(value)
        RemoteResult.NotFound -> onNotFound()
        else -> Step.Failed(toFailure())
    }

internal fun RemoteResult<*>.toFailure(): SyncFailure =
    when (this) {
        is RemoteResult.Unavailable -> SyncFailure.RemoteUnavailable(message)
        RemoteResult.NotFound -> SyncFailure.RemoteUnavailable("Not found")
        RemoteResult.AlreadyExists -> SyncFailure.RemoteUnavailable("Unexpected existing file")
        RemoteResult.PreconditionFailed -> SyncFailure.RemoteUnavailable("Unexpected file version")
        is RemoteResult.Ok -> error("toFailure() called on a success result")
    }
