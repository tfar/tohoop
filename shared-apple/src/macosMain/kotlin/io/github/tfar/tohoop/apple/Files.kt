package io.github.tfar.tohoop.apple

import io.github.tfar.tohoop.core.model.PickedFile
import io.github.tfar.tohoop.feature.tasks.Thumbnail
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Foundation.NSData
import platform.Foundation.NSFileManager
import platform.Foundation.dataWithBytes
import platform.Foundation.dataWithContentsOfFile
import platform.posix.memcpy

// Files between Swift and the shared code (ADR-0029). Foundation is C interop, which
// Kotlin/Native marks as experimental.

/**
 * A file the user picked or dropped, for AttachmentEvents.onAdd. The bytes are read only when
 * the shared code needs them; [size] lets it refuse a large file first.
 */
public fun pickedFile(
    path: String,
    name: String,
    mimeType: String,
    size: Long,
): PickedFile = PickedFile(name, mimeType, size) { readFile(path) }

/** The thumbnail as NSData for NSImage. */
@OptIn(ExperimentalForeignApi::class)
public fun Thumbnail.data(): NSData =
    bytes.usePinned { pinned -> NSData.dataWithBytes(pinned.addressOf(0), bytes.size.toULong()) }

@OptIn(ExperimentalForeignApi::class)
private fun readFile(path: String): ByteArray {
    val data = NSData.dataWithContentsOfFile(path) ?: return ByteArray(0)
    val bytes = ByteArray(data.length.toInt())
    if (bytes.isNotEmpty()) bytes.usePinned { memcpy(it.addressOf(0), data.bytes, data.length) }
    return bytes
}

/** True if a file exists at [path], for a drop that is not a file. */
public fun fileExists(path: String): Boolean = NSFileManager.defaultManager.fileExistsAtPath(path)
