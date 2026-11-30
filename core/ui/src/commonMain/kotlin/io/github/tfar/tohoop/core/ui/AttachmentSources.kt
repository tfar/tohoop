package io.github.tfar.tohoop.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import io.github.tfar.tohoop.core.model.PickedFile

/** Starts the platform's pickers for attachments (ADR-0029). */
public interface AttachmentPicker {
    /** A camera is there (Android). */
    public val canTakePhoto: Boolean

    public fun takePhoto()

    public fun pickPicture()

    public fun pickFile()
}

/** The platform's sources for attachments: camera, pictures and documents (ADR-0029). */
public interface AttachmentSources {
    /** A picker that passes every picked or taken file to [onPicked]. */
    @Composable
    public fun rememberPicker(onPicked: (PickedFile) -> Unit): AttachmentPicker
}

/** Opens a stored file with another app, the system viewer. Returns false if no app can. */
public fun interface FileOpener {
    public fun open(
        path: String,
        mimeType: String,
    ): Boolean
}

/** Null where the platform has no sources (previews and tests). The apps provide one. */
public val LocalAttachmentSources: ProvidableCompositionLocal<AttachmentSources?> = staticCompositionLocalOf { null }

/** Null where nothing can open files (previews and tests). */
public val LocalFileOpener: ProvidableCompositionLocal<FileOpener?> = staticCompositionLocalOf { null }
