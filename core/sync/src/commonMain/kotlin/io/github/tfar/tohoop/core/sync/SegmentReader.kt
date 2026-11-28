package io.github.tfar.tohoop.core.sync

import io.github.tfar.tohoop.core.model.DeviceId

/**
 * Reads new segments of all other devices into a [Replica] (ADR-0002). Segments of one
 * device apply in sequence order. Reading that device stops at the first gap or bad segment.
 */
internal class SegmentReader(
    private val remote: RemoteStore,
) {
    class Download(
        val applied: Int,
        val stalled: Map<DeviceId, StallReason>,
    )

    suspend fun download(replica: Replica): Step<Download> =
        remote
            .list(RepositoryLayout.OPS)
            .toStep(onNotFound = { Step.Done(emptyList()) })
            .then { entries ->
                val devices =
                    entries
                        .filter { it.isDirectory }
                        .map { DeviceId(it.name) }
                        .filter { it.isValid && it != replica.deviceId }
                readDevices(replica, devices.sortedBy { it.value })
            }

    private suspend fun readDevices(
        replica: Replica,
        devices: List<DeviceId>,
    ): Step<Download> {
        var applied = 0
        val stalled = mutableMapOf<DeviceId, StallReason>()
        for (device in devices) {
            when (val result = readDevice(replica, device)) {
                is DeviceRead.Read -> applied += result.applied

                is DeviceRead.Stalled -> {
                    applied += result.applied
                    stalled[device] = result.reason
                }

                is DeviceRead.Failed -> return Step.Failed(result.failure)
            }
        }
        return Step.Done(Download(applied, stalled))
    }

    private sealed interface DeviceRead {
        data class Read(
            val applied: Int,
        ) : DeviceRead

        data class Stalled(
            val applied: Int,
            val reason: StallReason,
        ) : DeviceRead

        data class Failed(
            val failure: SyncFailure,
        ) : DeviceRead
    }

    private suspend fun readDevice(
        replica: Replica,
        device: DeviceId,
    ): DeviceRead =
        when (
            val listing =
                remote
                    .list(
                        RepositoryLayout.deviceFolder(device),
                    ).toStep(onNotFound = { Step.Done(emptyList()) })
        ) {
            is Step.Failed -> DeviceRead.Failed(listing.failure)

            is Step.Done ->
                readSegments(
                    replica,
                    device,
                    listing.value
                        .filterNot { it.isDirectory }
                        .mapNotNull {
                            RepositoryLayout.parseSegmentName(
                                it.name,
                            )
                        }.toSet(),
                )
        }

    private suspend fun readSegments(
        replica: Replica,
        device: DeviceId,
        sequences: Set<Long>,
    ): DeviceRead {
        var applied = 0
        var next = replica.cursor(device) + 1
        var stop: DeviceRead? = null
        while (stop == null && next in sequences) {
            when (val segment = readSegment(device, next)) {
                is SegmentRead.Ok -> {
                    segment.ops.forEach(replica::applyRemote)
                    replica.advanceCursor(device, next)
                    applied += segment.ops.size
                    next++
                }

                is SegmentRead.Rejected -> stop = DeviceRead.Stalled(applied, segment.reason)

                is SegmentRead.Failed -> stop = DeviceRead.Failed(segment.failure)
            }
        }
        val gap = sequences.any { it > next }
        return stop ?: if (gap) DeviceRead.Stalled(applied, StallReason.MISSING_SEGMENT) else DeviceRead.Read(applied)
    }

    private sealed interface SegmentRead {
        data class Ok(
            val ops: List<Op>,
        ) : SegmentRead

        data class Rejected(
            val reason: StallReason,
        ) : SegmentRead

        data class Failed(
            val failure: SyncFailure,
        ) : SegmentRead
    }

    private suspend fun readSegment(
        device: DeviceId,
        sequence: Long,
    ): SegmentRead =
        when (val result = remote.read(RepositoryLayout.segmentPath(device, sequence))) {
            is RemoteResult.Ok -> decodeSegment(result.value, device)
            RemoteResult.NotFound -> SegmentRead.Rejected(StallReason.MISSING_SEGMENT)
            else -> SegmentRead.Failed(result.toFailure())
        }

    private fun decodeSegment(
        bytes: ByteArray,
        device: DeviceId,
    ): SegmentRead {
        if (bytes.size > SyncEngine.MAX_SEGMENT_BYTES) return SegmentRead.Rejected(StallReason.SEGMENT_TOO_LARGE)
        return when (val decoded = OpCodec.decode(bytes)) {
            is SegmentDecodeResult.Valid if decoded.ops.all { it.hlc.node == device } -> SegmentRead.Ok(decoded.ops)
            is SegmentDecodeResult.Valid -> SegmentRead.Rejected(StallReason.FOREIGN_OPERATION)
            is SegmentDecodeResult.Invalid -> SegmentRead.Rejected(StallReason.INVALID_SEGMENT)
            is SegmentDecodeResult.Unsupported -> SegmentRead.Rejected(StallReason.UNSUPPORTED_OPERATION)
        }
    }
}
