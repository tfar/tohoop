package io.github.tfar.tohoop.feature.tasks

import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.awtTransferable
import io.github.tfar.tohoop.core.model.PickedFile
import io.github.tfar.tohoop.core.ui.pickedFile
import java.awt.datatransfer.DataFlavor
import java.io.File

/**
 * Files dropped on the task editor become attachments (ADR-0029). Reading the dropped files
 * needs `awtTransferable`, which is experimental in Compose Multiplatform 1.12.2. The
 * maintainer approved the opt-in on 2026-11-30 (AGENTS.md §7.2); it stays in this function.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal actual fun Modifier.fileDropTarget(onFile: (PickedFile) -> Unit): Modifier {
    val current by rememberUpdatedState(onFile)
    val target =
        remember {
            object : DragAndDropTarget {
                override fun onDrop(event: DragAndDropEvent): Boolean {
                    val files = event.awtTransferable.getTransferData(DataFlavor.javaFileListFlavor) as? List<*>
                    val dropped = files.orEmpty().filterIsInstance<File>().filter { it.isFile }
                    dropped.forEach { current(pickedFile(it)) }
                    return dropped.isNotEmpty()
                }
            }
        }
    return dragAndDropTarget(
        shouldStartDragAndDrop = { event ->
            event.awtTransferable.isDataFlavorSupported(DataFlavor.javaFileListFlavor)
        },
        target = target,
    )
}
