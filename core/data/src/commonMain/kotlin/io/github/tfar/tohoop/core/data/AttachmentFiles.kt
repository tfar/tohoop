package io.github.tfar.tohoop.core.data

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readByteArray

/** Where an attachment file lives on this device (ADR-0029). */
public enum class FileArea {
    /** Waits for upload. Kept until the server has it. */
    OUTBOX,

    /** Downloaded or uploaded files; trimmed to the cache limit. */
    CACHE,
}

/** Attachment files of one shared folder on this device. Tests use [InMemory]. */
public interface AttachmentFiles {
    public fun write(
        area: FileArea,
        name: String,
        bytes: ByteArray,
    )

    public fun read(
        area: FileArea,
        name: String,
    ): ByteArray?

    public fun delete(
        area: FileArea,
        name: String,
    )

    public fun names(area: FileArea): List<String>

    public fun size(
        area: FileArea,
        name: String,
    ): Long?

    /** The absolute path of a stored file, to open it with another app. Null if not on disk. */
    public fun path(
        area: FileArea,
        name: String,
    ): String?

    /** Keeps files in memory, for tests. */
    public class InMemory : AttachmentFiles {
        private val files = mutableMapOf<Pair<FileArea, String>, ByteArray>()

        override fun write(
            area: FileArea,
            name: String,
            bytes: ByteArray,
        ) {
            files[area to name] = bytes
        }

        override fun read(
            area: FileArea,
            name: String,
        ): ByteArray? = files[area to name]

        override fun delete(
            area: FileArea,
            name: String,
        ) {
            files.remove(area to name)
        }

        override fun names(area: FileArea): List<String> =
            files.keys
                .filter { it.first == area }
                .map { it.second }
                .sorted()

        override fun size(
            area: FileArea,
            name: String,
        ): Long? = files[area to name]?.size?.toLong()

        override fun path(
            area: FileArea,
            name: String,
        ): String? = files[area to name]?.let { "memory:${area.name}/$name" }
    }
}

/** Files below [root]: one folder per [FileArea]. Names are attachment ids, safe as file names. */
public class DirectoryAttachmentFiles(
    private val root: String,
) : AttachmentFiles {
    private fun file(
        area: FileArea,
        name: String,
    ): Path = Path(root, area.name.lowercase(), name)

    override fun write(
        area: FileArea,
        name: String,
        bytes: ByteArray,
    ) {
        val target = file(area, name)
        target.parent?.let(SystemFileSystem::createDirectories)
        // Write to a temporary name first, so a crash never leaves half a file under the real name.
        val temporary = Path(root, area.name.lowercase(), "$name.part")
        SystemFileSystem.sink(temporary).buffered().use { it.write(bytes) }
        SystemFileSystem.atomicMove(temporary, target)
    }

    override fun read(
        area: FileArea,
        name: String,
    ): ByteArray? {
        val path = file(area, name)
        if (!SystemFileSystem.exists(path)) return null
        return SystemFileSystem.source(path).buffered().use { it.readByteArray() }
    }

    override fun delete(
        area: FileArea,
        name: String,
    ) {
        SystemFileSystem.delete(file(area, name), mustExist = false)
    }

    override fun names(area: FileArea): List<String> {
        val dir = Path(root, area.name.lowercase())
        if (!SystemFileSystem.exists(dir)) return emptyList()
        return SystemFileSystem
            .list(dir)
            .map { it.name }
            .filterNot { it.endsWith(".part") }
            .sorted()
    }

    override fun size(
        area: FileArea,
        name: String,
    ): Long? = SystemFileSystem.metadataOrNull(file(area, name))?.size

    override fun path(
        area: FileArea,
        name: String,
    ): String? = file(area, name).takeIf(SystemFileSystem::exists)?.let { SystemFileSystem.resolve(it).toString() }
}

/** Gives each shared folder its own attachment files (ADR-0017). Platforms bind it. */
public fun interface AttachmentStorage {
    public fun forFolder(localId: String): AttachmentFiles
}

/**
 * Scales an image to at most [maxSide] pixels on the long side, upright by its orientation tag,
 * as JPEG with [quality]. Re-encoding drops the metadata (ADR-0029). Null if the bytes are no
 * image this platform can decode.
 */
public fun interface ImageShrinker {
    public fun shrink(
        bytes: ByteArray,
        maxSide: Int,
        quality: Int,
    ): ByteArray?
}

/** A file the user picked or took, before it becomes an attachment. */
public class PickedFile(
    public val name: String,
    public val mimeType: String,
    /** The size if the platform knows it before reading, to refuse large files early. */
    public val size: Long?,
    public val read: suspend () -> ByteArray,
)

/** The platform parts that attachments need (ADR-0029). Platforms bind it. */
public class AttachmentPlatform(
    public val storage: AttachmentStorage,
    public val images: ImageShrinker,
    /** For file and image work, never the main thread. */
    public val io: CoroutineDispatcher,
)
