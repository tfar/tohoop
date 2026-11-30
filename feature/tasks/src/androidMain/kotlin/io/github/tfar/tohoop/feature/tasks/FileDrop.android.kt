package io.github.tfar.tohoop.feature.tasks

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.tfar.tohoop.core.model.PickedFile

/** Android adds files through the camera and the pickers. */
@Composable
internal actual fun Modifier.fileDropTarget(onFile: (PickedFile) -> Unit): Modifier = this
