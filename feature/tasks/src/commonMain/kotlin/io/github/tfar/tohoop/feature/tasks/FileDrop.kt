package io.github.tfar.tohoop.feature.tasks

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.tfar.tohoop.core.model.PickedFile

/** Accepts files dragged onto this element: desktop only; other platforms change nothing (ADR-0029). */
@Composable
internal expect fun Modifier.fileDropTarget(onFile: (PickedFile) -> Unit): Modifier
