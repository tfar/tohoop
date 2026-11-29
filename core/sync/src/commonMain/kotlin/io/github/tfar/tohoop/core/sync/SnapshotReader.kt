package io.github.tfar.tohoop.core.sync

/**
 * Merges the current snapshot into a [Replica] before it reads segments (ADR-0003). A new
 * device then reads only the segments after the snapshot's frontier.
 *
 * A missing, damaged or unknown snapshot is not an error: segments still hold every operation
 * until cleanup removes them, and cleanup waits 30 days.
 */
internal class SnapshotReader(
    private val remote: RemoteStore,
    private val compressor: Compressor,
) {
    /** True if a newer snapshot was merged. */
    suspend fun mergeCurrent(replica: Replica): Step<Boolean> =
        when (val result = remote.read(RepositoryLayout.HEAD)) {
            is RemoteResult.Ok -> {
                SnapshotCodec
                    .decodeHead(result.value)
                    ?.takeIf { isNewer(replica, it) }
                    ?.let { readSnapshot(replica, it) }
                    ?: Step.Done(false)
            }

            RemoteResult.NotFound -> {
                Step.Done(false)
            }

            else -> {
                Step.Failed(result.toFailure())
            }
        }

    private fun isNewer(
        replica: Replica,
        head: HeadDto,
    ): Boolean {
        val merged = replica.state.snapshotId
        val id = Hlc.parse(head.id)
        return id != null && (merged == null || id > merged)
    }

    private suspend fun readSnapshot(
        replica: Replica,
        head: HeadDto,
    ): Step<Boolean> =
        when (val file = remote.read("${RepositoryLayout.SNAPSHOTS}/${head.snapshot}")) {
            is RemoteResult.Ok -> Step.Done(merge(replica, file.value, head))

            // Another device may have replaced the head and cleaned up meanwhile. Try next sync.
            RemoteResult.NotFound -> Step.Done(false)

            else -> Step.Failed(file.toFailure())
        }

    private fun merge(
        replica: Replica,
        bytes: ByteArray,
        head: HeadDto,
    ): Boolean {
        val snapshot =
            bytes
                .takeIf { it.size <= SyncEngine.MAX_SEGMENT_BYTES }
                ?.let { compressor.decompress(it, SnapshotCodec.MAX_BYTES) }
                ?.let(SnapshotCodec::decode)
                ?.takeIf { it.id == head.id }
                ?: return false
        replica.sync.mergeSnapshot(snapshot)
        return true
    }
}
