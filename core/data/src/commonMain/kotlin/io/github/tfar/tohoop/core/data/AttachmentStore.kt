package io.github.tfar.tohoop.core.data

import io.github.tfar.tohoop.core.model.Attachment
import io.github.tfar.tohoop.core.model.AttachmentId
import io.github.tfar.tohoop.core.model.PickedFile
import io.github.tfar.tohoop.core.model.TaskId
import io.github.tfar.tohoop.core.sync.AttachmentCodec
import io.github.tfar.tohoop.core.sync.EntityRef
import io.github.tfar.tohoop.core.sync.EntityType
import io.github.tfar.tohoop.core.sync.Fields
import io.github.tfar.tohoop.core.sync.RemoteResult
import io.github.tfar.tohoop.core.sync.RepositoryLayout
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlin.time.Clock

/** Result of adding a file (ADR-0029). */
public sealed interface AddAttachmentResult {
    public data class Added(
        val attachment: Attachment,
    ) : AddAttachmentResult

    /** Over [Attachment.MAX_SIZE] after scaling. */
    public data object TooLarge : AddAttachmentResult

    /** The file could not be read. */
    public data object Unreadable : AddAttachmentResult
}

/** Result of opening an attachment. */
public sealed interface OpenAttachmentResult {
    /** The file is on this device at [path]. */
    public data class Ready(
        val path: String,
    ) : OpenAttachmentResult

    /** The server does not have the file yet: its device has not uploaded it. */
    public data object NotYetAvailable : OpenAttachmentResult

    /** No connection; try again later. */
    public data object Offline : OpenAttachmentResult
}

/**
 * Attachments of one shared folder (ADR-0029): add (with scaling for images), remove, and
 * thumbnails and files on demand with a device cache.
 */
public class AttachmentStore internal constructor(
    private val coordinator: SyncCoordinator,
    private val sync: AttachmentSync,
    private val images: ImageShrinker,
    private val clock: Clock,
    private val ids: IdGenerator,
    private val io: CoroutineDispatcher,
) {
    private val files = sync.files
    private val cache = AttachmentCache(files, clock)

    /** Adds [file] to [task]. Images are scaled and get a thumbnail. Undo removes it again. */
    public suspend fun add(
        task: TaskId,
        file: PickedFile,
    ): AddAttachmentResult {
        val known = file.size
        // A large photo can shrink below the limit; other files cannot.
        val refusedEarly = known != null && known > Attachment.MAX_SIZE && !file.mimeType.startsWith("image/")
        val prepared = if (refusedEarly) null else withContext(io) { prepare(file) }
        return when {
            refusedEarly -> AddAttachmentResult.TooLarge
            prepared == null -> AddAttachmentResult.Unreadable
            prepared.content.size > Attachment.MAX_SIZE -> AddAttachmentResult.TooLarge
            else -> AddAttachmentResult.Added(store(task, prepared))
        }
    }

    private suspend fun store(
        task: TaskId,
        prepared: Prepared,
    ): Attachment {
        val id = AttachmentId.create(clock.now(), ids.next())
        val attachment =
            Attachment(
                id,
                prepared.name,
                prepared.mimeType,
                prepared.content.size.toLong(),
                prepared.thumbnail != null,
            )
        withContext(io) {
            files.write(FileArea.OUTBOX, id.value, prepared.content)
            prepared.thumbnail?.let { files.write(FileArea.OUTBOX, thumbName(id), it) }
        }
        coordinator.change { addToSet(ref(task), Fields.ATTACHMENTS, AttachmentCodec.encode(attachment)) }
        return attachment
    }

    /** Removes [attachment] from [task]. The server file goes with the cleanup (ADR-0029). */
    public suspend fun remove(
        task: TaskId,
        attachment: Attachment,
    ): Unit = coordinator.change { removeFromSet(ref(task), Fields.ATTACHMENTS, AttachmentCodec.encode(attachment)) }

    /** The thumbnail of an image: from this device or the server. Null if there is none (yet). */
    public suspend fun thumbnail(attachment: Attachment): ByteArray? {
        if (!attachment.hasThumbnail) return null
        val name = thumbName(attachment.id)
        return local(name) ?: downloadThumbnail(attachment.id, name)
    }

    private suspend fun downloadThumbnail(
        id: AttachmentId,
        name: String,
    ): ByteArray? =
        (sync.download(RepositoryLayout.thumbnailPath(id)) as? RemoteResult.Ok)?.value?.also {
            withContext(io) { cache.put(name, it) }
        }

    /** Makes the file available on this device and returns where it is. */
    public suspend fun open(attachment: Attachment): OpenAttachmentResult {
        val name = attachment.id.value
        val local = withContext(io) { files.path(FileArea.OUTBOX, name) ?: cache.touch(name) }
        return if (local != null) OpenAttachmentResult.Ready(local) else download(attachment.id)
    }

    private suspend fun download(id: AttachmentId): OpenAttachmentResult =
        when (val download = sync.download(RepositoryLayout.attachmentPath(id))) {
            is RemoteResult.Ok -> withContext(io) { OpenAttachmentResult.Ready(cache.put(id.value, download.value)) }
            RemoteResult.NotFound -> OpenAttachmentResult.NotYetAvailable
            else -> OpenAttachmentResult.Offline
        }

    private suspend fun local(name: String): ByteArray? =
        withContext(io) {
            files.read(FileArea.OUTBOX, name)
                ?: files.read(FileArea.CACHE, name)?.also { cache.touch(name) }
        }

    /** The file as it is stored: images scaled to JPEG with a thumbnail; others unchanged. */
    private suspend fun prepare(file: PickedFile): Prepared? {
        val bytes = runCatching { file.read() }.getOrNull() ?: return null
        val scaled = if (file.mimeType.startsWith("image/")) images.shrink(bytes, MAX_SIDE, QUALITY) else null
        return if (scaled == null) {
            Prepared(file.name, file.mimeType.ifBlank { DEFAULT_TYPE }, bytes, null)
        } else {
            Prepared(jpegName(file.name), JPEG, scaled, images.shrink(bytes, THUMB_SIDE, THUMB_QUALITY))
        }
    }

    private class Prepared(
        val name: String,
        val mimeType: String,
        val content: ByteArray,
        val thumbnail: ByteArray?,
    )

    private fun ref(task: TaskId) = EntityRef(EntityType.TASK, task.value)

    private companion object {
        const val MAX_SIDE = 2048
        const val QUALITY = 85
        const val THUMB_SIDE = 256
        const val THUMB_QUALITY = 80
        const val JPEG = "image/jpeg"
        const val DEFAULT_TYPE = "application/octet-stream"

        fun thumbName(id: AttachmentId) = id.value + RepositoryLayout.THUMBNAIL_SUFFIX

        /**
         * "IMG_1234.HEIC" becomes "IMG_1234.jpg": the content is JPEG now. The Android Photo
         * Picker names pictures by their media id ("25"); such names become "picture.jpg".
         */
        fun jpegName(name: String): String {
            val base = name.substringBeforeLast('.')
            return (if (base.isBlank() || base.all(Char::isDigit)) "picture" else base) + ".jpg"
        }
    }
}
