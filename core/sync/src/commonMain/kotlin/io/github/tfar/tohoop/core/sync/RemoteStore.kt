package io.github.tfar.tohoop.core.sync

import io.github.tfar.tohoop.core.model.AttachmentId
import io.github.tfar.tohoop.core.model.DeviceId
import kotlin.time.Duration
import kotlin.time.Instant

/** Result of one remote request. Expected failures are values, not exceptions. */
public sealed interface RemoteResult<out T> {
    public data class Ok<T>(
        val value: T,
    ) : RemoteResult<T>

    public data object NotFound : RemoteResult<Nothing>

    /** [RemoteStore.createNew] found an existing file. */
    public data object AlreadyExists : RemoteResult<Nothing>

    /** [RemoteStore.replace] found another version of the file than expected (HTTP 412). */
    public data object PreconditionFailed : RemoteResult<Nothing>

    /** Network error, server error or missing permission. The caller may retry later. */
    public data class Unavailable(
        val message: String,
    ) : RemoteResult<Nothing>
}

/** File content with its entity tag. [tag] is null if the server sent none. */
public class TaggedContent(
    public val content: ByteArray,
    public val tag: String?,
)

public data class RemoteEntry(
    val name: String,
    val isDirectory: Boolean,
    /** File size in bytes; null for folders and when the server does not say (ADR-0034). */
    val size: Long? = null,
)

/**
 * The shared repository folder (ADR-0002). Paths are relative to the repository root and use
 * `/` as separator. The WebDAV client in M2 implements it; tests use an in-memory fake.
 */
public interface RemoteStore {
    /** A tag that changes whenever anything below [path] changes (WebDAV folder ETag). */
    public suspend fun folderTag(path: String): RemoteResult<String>

    public suspend fun list(path: String): RemoteResult<List<RemoteEntry>>

    public suspend fun read(path: String): RemoteResult<ByteArray>

    /** Creates a file only if it does not exist yet (`If-None-Match: *`). */
    public suspend fun createNew(
        path: String,
        content: ByteArray,
    ): RemoteResult<Unit>

    /** Reads a file and its entity tag, for a later [replace]. */
    public suspend fun readTagged(path: String): RemoteResult<TaggedContent>

    /**
     * Writes [path] only if it still has the tag [ifMatch] (`If-Match`). With [ifMatch] null,
     * it writes only if the file does not exist (`If-None-Match: *`). Otherwise the result is
     * [RemoteResult.PreconditionFailed]. ADR-0003 uses it for `HEAD.json`.
     */
    public suspend fun replace(
        path: String,
        content: ByteArray,
        ifMatch: String?,
    ): RemoteResult<Unit>

    /** Deletes a file. A missing file gives [RemoteResult.NotFound]. */
    public suspend fun delete(path: String): RemoteResult<Unit>

    /** The server clock at the newest response, for skew detection (ADR-0027). Null if unknown. */
    public val serverClock: ServerClock? get() = null
}

/** The server's `Date` at a response, and the local time the response arrived (ADR-0027). */
public data class ServerClock(
    val server: Instant,
    val receivedAt: Instant,
) {
    /** How far the local clock is ahead of the server; negative when behind. */
    val offset: Duration get() = receivedAt - server
}

/** File names in the repository (ADR-0002). */
public object RepositoryLayout {
    public const val ROOT: String = ""
    public const val MARKER: String = "tohoop.json"
    public const val OPS: String = "ops"
    public const val SNAPSHOTS: String = "snapshots"

    /** Points to the current snapshot (ADR-0003). */
    public const val HEAD: String = "HEAD.json"

    private const val SEQUENCE_DIGITS = 10
    private const val SEGMENT_SUFFIX = ".jsonl.zst"
    private const val SNAPSHOT_SUFFIX = ".json.zst"

    /** Attached files and their thumbnails (ADR-0029). */
    public const val ATTACHMENTS: String = "attachments"
    public const val THUMBNAIL_SUFFIX: String = ".thumb.jpg"

    public fun attachmentPath(id: AttachmentId): String = "$ATTACHMENTS/${id.value}"

    public fun thumbnailPath(id: AttachmentId): String = "$ATTACHMENTS/${id.value}$THUMBNAIL_SUFFIX"

    public fun deviceFolder(device: DeviceId): String = "$OPS/${device.value}"

    public fun segmentPath(
        device: DeviceId,
        sequence: Long,
    ): String = "${deviceFolder(device)}/${segmentName(sequence)}"

    public fun segmentName(sequence: Long): String = sequence.toString().padStart(SEQUENCE_DIGITS, '0') + SEGMENT_SUFFIX

    /** `snapshots/<hlc>-<deviceId>.json.zst`. The HLC sorts the names in clock order. */
    public fun snapshotPath(
        hlc: Hlc,
        device: DeviceId,
    ): String = "$SNAPSHOTS/${hlc.encode()}-${device.value}$SNAPSHOT_SUFFIX"

    /** Parses a segment file name. Returns null for other files. */
    public fun parseSegmentName(name: String): Long? {
        val digits = name.removeSuffix(SEGMENT_SUFFIX)
        if (digits.length != SEQUENCE_DIGITS || digits == name || !digits.all(Char::isDigit)) return null
        return digits.toLong().takeIf { it > 0 }
    }
}
