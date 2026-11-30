package io.github.tfar.tohoop.core.ui

import io.github.tfar.tohoop.core.model.PickedFile
import java.io.File
import java.nio.file.Files

/** A file from the desktop file system as an attachment source (ADR-0029). Read on demand. */
public fun pickedFile(file: File): PickedFile =
    PickedFile(file.name, mimeTypeOf(file), file.length()) { file.readBytes() }

/** The system's MIME type for [file], or one from its extension; "application/octet-stream" if unknown. */
private fun mimeTypeOf(file: File): String =
    runCatching { Files.probeContentType(file.toPath()) }.getOrNull()
        ?: BY_EXTENSION[file.extension.lowercase()]
        ?: "application/octet-stream"

private val BY_EXTENSION =
    mapOf(
        "jpg" to "image/jpeg",
        "jpeg" to "image/jpeg",
        "png" to "image/png",
        "heic" to "image/heic",
        "webp" to "image/webp",
        "gif" to "image/gif",
        "pdf" to "application/pdf",
        "txt" to "text/plain",
    )
