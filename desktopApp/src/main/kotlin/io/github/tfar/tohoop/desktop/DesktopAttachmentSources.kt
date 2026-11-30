package io.github.tfar.tohoop.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import io.github.tfar.tohoop.core.model.PickedFile
import io.github.tfar.tohoop.core.ui.AttachmentPicker
import io.github.tfar.tohoop.core.ui.AttachmentSources
import io.github.tfar.tohoop.core.ui.FileOpener
import io.github.tfar.tohoop.core.ui.pickedFile
import java.awt.Desktop
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.io.IOException

/** Attachment sources on desktop (ADR-0029): the system file chooser; no webcam. */
internal object DesktopAttachmentSources : AttachmentSources {
    @Composable
    override fun rememberPicker(onPicked: (PickedFile) -> Unit): AttachmentPicker {
        val deliver by rememberUpdatedState(onPicked)
        return remember {
            object : AttachmentPicker {
                override val canTakePhoto = false

                override fun takePhoto() = Unit

                override fun pickPicture() = choose(pictures = true).forEach { deliver(pickedFile(it)) }

                override fun pickFile() = choose(pictures = false).forEach { deliver(pickedFile(it)) }
            }
        }
    }

    /** The native file chooser. It blocks until the user picks or cancels. */
    private fun choose(pictures: Boolean): List<File> {
        val dialog = FileDialog(null as Frame?, "", FileDialog.LOAD)
        dialog.isMultipleMode = true
        if (pictures) dialog.setFilenameFilter { _, name -> name.substringAfterLast('.').lowercase() in PICTURES }
        dialog.isVisible = true
        return dialog.files.orEmpty().filter { it.isFile }
    }

    private val PICTURES = setOf("jpg", "jpeg", "png", "heic", "webp", "gif")
}

/** Opens a stored attachment with the default application. */
internal object DesktopFileOpener : FileOpener {
    override fun open(
        path: String,
        mimeType: String,
    ): Boolean =
        Desktop.isDesktopSupported() &&
            Desktop.getDesktop().isSupported(Desktop.Action.OPEN) &&
            try {
                Desktop.getDesktop().open(File(path))
                true
            } catch (_: IOException) {
                false
            }
}
