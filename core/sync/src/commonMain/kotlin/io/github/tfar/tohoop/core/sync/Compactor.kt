package io.github.tfar.tohoop.core.sync

import io.github.tfar.tohoop.core.model.DeviceId
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

public sealed interface CompactionResult {
    /** A new snapshot is the current one. */
    public data class Compacted(
        val path: String,
    ) : CompactionResult

    /** Nothing to do now. */
    public data class Skipped(
        val reason: String,
    ) : CompactionResult

    /** Another device replaced `HEAD.json` first. This device dropped its snapshot. */
    public data object LostRace : CompactionResult

    public data class Failed(
        val failure: SyncFailure,
    ) : CompactionResult
}

/**
 * Writes snapshots and, if [cleanup] is on, deletes this device's old files (ADR-0003,
 * ADR-0016). Call it right after a successful [SyncEngine.sync] of the same replica, on the
 * replica's thread.
 */
public class Compactor(
    private val remote: RemoteStore,
    private val compressor: Compressor,
    private val clock: Clock,
) {
    public suspend fun compact(
        replica: Replica,
        cleanup: Boolean,
    ): CompactionResult =
        if (replica.pendingOps.isNotEmpty()) {
            CompactionResult.Skipped("Outbox not empty")
        } else {
            when (val result = remote.readTagged(RepositoryLayout.HEAD)) {
                is RemoteResult.Ok -> {
                    run(
                        replica,
                        TaggedHead(SnapshotCodec.decodeHead(result.value.content), result.value.tag, exists = true),
                        cleanup,
                    )
                }

                RemoteResult.NotFound -> {
                    run(replica, TaggedHead(null, null, exists = false), cleanup)
                }

                else -> {
                    CompactionResult.Failed(result.toFailure())
                }
            }
        }

    private suspend fun run(
        replica: Replica,
        head: TaggedHead,
        cleanup: Boolean,
    ): CompactionResult {
        val now = clock.now()
        val outcome = compactIfDue(replica, head, now)
        // Cleanup follows the head that was current before this run. The next run sees the new one.
        if (cleanup && head.dto != null) Cleanup(remote, replica.deviceId).run(head.dto, now)
        return outcome
    }

    private suspend fun compactIfDue(
        replica: Replica,
        head: TaggedHead,
        now: Instant,
    ): CompactionResult {
        val current = head.dto
        val currentId = current?.let { Hlc.parse(it.id) }
        return when {
            // A HEAD from a newer app version, or a damaged one: never replace it.
            head.exists && current == null -> {
                CompactionResult.Skipped("Unknown HEAD.json")
            }

            // The new snapshot must contain the folds of the current one (CrdtState.merge).
            currentId != null && replica.state.snapshotId != currentId -> {
                CompactionResult.Skipped(
                    "Current snapshot not merged yet",
                )
            }

            currentId != null && now - Instant.fromEpochMilliseconds(currentId.wallMillis) < INTERVAL -> {
                CompactionResult.Skipped("Last snapshot is recent")
            }

            else -> {
                write(replica, head, now)
            }
        }
    }

    private suspend fun write(
        replica: Replica,
        head: TaggedHead,
        now: Instant,
    ): CompactionResult {
        val snapshot =
            replica.sync.exportSnapshot(
                foldBefore = now - KEEP_COMPLETIONS,
                gcBefore = now - KEEP_TOMBSTONES,
            )
        val content = compressor.compress(SnapshotCodec.encode(snapshot))
        return if (content.size > SyncEngine.MAX_SEGMENT_BYTES) {
            CompactionResult.Skipped("Snapshot too large")
        } else {
            publish(replica, head, snapshot, content, now)
        }
    }

    /** Uploads the snapshot file, then points `HEAD.json` to it with `If-Match` (ADR-0003 rule 2). */
    private suspend fun publish(
        replica: Replica,
        head: TaggedHead,
        snapshot: SnapshotDto,
        content: ByteArray,
        now: Instant,
    ): CompactionResult {
        val id = checkNotNull(Hlc.parse(snapshot.id)) { "Own snapshot id" }
        val path = RepositoryLayout.snapshotPath(id, replica.deviceId)
        val created = remote.createNew(path, content)
        if (created !is RemoteResult.Ok) return CompactionResult.Failed(created.toFailure())
        val newHead =
            HeadDto(
                SnapshotCodec.FORMAT_VERSION,
                path.substringAfterLast('/'),
                snapshot.id,
                snapshot.frontier,
                history(head.dto, now),
            )
        val replaced = remote.replace(RepositoryLayout.HEAD, SnapshotCodec.encodeHead(newHead), head.tag)
        return when {
            replaced is RemoteResult.Ok && headIs(snapshot.id) -> {
                // Use the own folds at once, like any other reader of this snapshot.
                replica.sync.mergeSnapshot(snapshot)
                CompactionResult.Compacted(path)
            }

            replaced is RemoteResult.Ok || replaced == RemoteResult.PreconditionFailed -> {
                remote.delete(path)
                CompactionResult.LostRace
            }

            else -> {
                CompactionResult.Failed(replaced.toFailure())
            }
        }
    }

    /**
     * Reads `HEAD.json` back. On Nextcloud with local storage, the ETag depends on the size and
     * the modification time in seconds. Two writes of the same size in the same second can both
     * pass `If-Match`, so the device checks that its write is the one that stayed.
     */
    private suspend fun headIs(id: String): Boolean =
        (remote.read(RepositoryLayout.HEAD) as? RemoteResult.Ok)?.value?.let(SnapshotCodec::decodeHead)?.id == id

    /** The old head first, then its history: all entries of the last 31 days plus one older. */
    private fun history(
        old: HeadDto?,
        now: Instant,
    ): List<HeadEntry> {
        if (old == null) return emptyList()
        val all = listOf(HeadEntry(old.id, old.frontier)) + old.history
        val recent = all.filter { age(it.id, now) < Cleanup.GRACE + 1.days }
        val firstOlder = all.firstOrNull { age(it.id, now) >= Cleanup.GRACE + 1.days }
        return (recent + listOfNotNull(firstOlder)).take(SnapshotCodec.MAX_HISTORY)
    }

    private class TaggedHead(
        val dto: HeadDto?,
        val tag: String?,
        val exists: Boolean,
    )

    public companion object {
        /** ADR-0003 rule 2: any device compacts at most once per 24 hours. */
        public val INTERVAL: Duration = 1.days

        /** ADR-0003 rule 3: completion facts stay for 90 days. */
        public val KEEP_COMPLETIONS: Duration = 90.days

        /** ADR-0003 rule 6: tombstones stay for 400 days. */
        public val KEEP_TOMBSTONES: Duration = 400.days
    }
}

internal fun age(
    hlc: String,
    now: Instant,
): Duration = now - Instant.fromEpochMilliseconds(checkNotNull(Hlc.parse(hlc)) { "Validated head" }.wallMillis)

/**
 * Deletes this device's own old files (ADR-0003 rules 4 and 5). Off by default (ADR-0016).
 * A failed delete is harmless: the next run tries again.
 */
internal class Cleanup(
    private val remote: RemoteStore,
    private val device: DeviceId,
) {
    suspend fun run(
        head: HeadDto,
        now: Instant,
    ) {
        deleteSegments(head, now)
        deleteSnapshots(head)
    }

    /** Own segments that a snapshot at least [GRACE] old includes. */
    private suspend fun deleteSegments(
        head: HeadDto,
        now: Instant,
    ) {
        val covered =
            head.history
                .firstOrNull { age(it.id, now) >= GRACE }
                ?.frontier
                ?.get(device.value) ?: return
        val listing = remote.list(RepositoryLayout.deviceFolder(device)) as? RemoteResult.Ok ?: return
        listing.value
            .mapNotNull { RepositoryLayout.parseSegmentName(it.name) }
            .filter { it <= covered }
            .forEach { remote.delete(RepositoryLayout.segmentPath(device, it)) }
    }

    /**
     * Own snapshots older than the previous one. Newer files stay, also ones that this run
     * wrote after [head] was read.
     */
    private suspend fun deleteSnapshots(head: HeadDto) {
        val oldestKept = Hlc.parse(head.history.firstOrNull()?.id ?: head.id) ?: return
        val suffix = "-${device.value}.json.zst"
        val listing = remote.list(RepositoryLayout.SNAPSHOTS) as? RemoteResult.Ok ?: return
        listing.value
            .map { it.name }
            .filter { it.endsWith(suffix) }
            .filter { name -> Hlc.parse(name.removeSuffix(suffix))?.let { it < oldestKept } == true }
            .forEach { remote.delete("${RepositoryLayout.SNAPSHOTS}/$it") }
    }

    companion object {
        /** ADR-0003 rule 4: segments stay 30 days after a snapshot includes them. */
        val GRACE: Duration = 30.days
    }
}
