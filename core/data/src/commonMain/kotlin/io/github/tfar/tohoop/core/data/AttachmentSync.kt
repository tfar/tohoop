package io.github.tfar.tohoop.core.data

import io.github.tfar.tohoop.core.model.AttachmentId
import io.github.tfar.tohoop.core.sync.RemoteResult
import io.github.tfar.tohoop.core.sync.RemoteStore
import io.github.tfar.tohoop.core.sync.RepositoryLayout
import io.github.tfar.tohoop.core.sync.RepositoryView
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days

/**
 * The attachment side of a sync (ADR-0029): uploads waiting files before the segments, and
 * deletes orphan files after a compaction while "Clean up old sync files" is on.
 */
public class AttachmentSync internal constructor(
    private val remote: RemoteStore,
    internal val files: AttachmentFiles,
    private val clock: Clock,
    private val io: CoroutineDispatcher,
) {
    /** Uploads every waiting file. Stops at the first network error; the next sync goes on. */
    internal suspend fun uploadPending(): Unit =
        withContext(io) {
            files.names(FileArea.OUTBOX).all { uploadOne(it) }
        }

    /** True if [name] is on the server now (or no longer waits); false on a network error. */
    private suspend fun uploadOne(name: String): Boolean {
        val bytes = files.read(FileArea.OUTBOX, name) ?: return true
        // Already there: a lost response to an earlier upload. Files never change (ADR-0029).
        val uploaded =
            when (remote.createNew("${RepositoryLayout.ATTACHMENTS}/$name", bytes)) {
                is RemoteResult.Ok, RemoteResult.AlreadyExists -> true
                else -> false
            }
        if (uploaded) {
            files.write(FileArea.CACHE, name, bytes)
            files.delete(FileArea.OUTBOX, name)
        }
        return uploaded
    }

    /** Deletes server files that no task of [view] references and that are older than [MIN_AGE]. */
    internal suspend fun deleteOrphans(view: RepositoryView): Unit =
        withContext(io) {
            val used =
                view.tasks.values
                    .flatMap { it.attachments }
                    .map { it.id.value }
                    .toSet()
            val listed = (remote.list(RepositoryLayout.ATTACHMENTS) as? RemoteResult.Ok)?.value ?: return@withContext
            val now = clock.now()
            listed.filterNot { it.isDirectory }.map { it.name }.forEach { name ->
                val id = AttachmentId(name.removeSuffix(RepositoryLayout.THUMBNAIL_SUFFIX))
                val created = id.createdAt
                if (id.value !in used && created != null && now - created > MIN_AGE) {
                    remote.delete("${RepositoryLayout.ATTACHMENTS}/$name")
                }
            }
        }

    internal suspend fun download(path: String): RemoteResult<ByteArray> = withContext(io) { remote.read(path) }

    public companion object {
        /** Orphans younger than this stay: their reference may still be on the way (ADR-0029). */
        public val MIN_AGE: Duration = 30.days
    }
}
