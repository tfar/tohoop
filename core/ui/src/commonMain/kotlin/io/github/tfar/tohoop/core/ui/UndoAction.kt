package io.github.tfar.tohoop.core.ui

import androidx.compose.runtime.Composable
import io.github.tfar.tohoop.core.ui.resources.Res
import io.github.tfar.tohoop.core.ui.resources.ic_redo
import io.github.tfar.tohoop.core.ui.resources.ic_undo
import io.github.tfar.tohoop.core.ui.resources.redo_last_change
import io.github.tfar.tohoop.core.ui.resources.undo_last_change
import org.jetbrains.compose.resources.stringResource

/** Header action that undoes the user's newest change (ADR-0036). Shown only when there is one. */
@Composable
public fun UndoAction(
    visible: Boolean,
    onUndo: () -> Unit,
) {
    if (visible) IconAction(Res.drawable.ic_undo, stringResource(Res.string.undo_last_change), onUndo)
}

/** Header action that applies the newest undone change again (ADR-0036). Shown only when there is one. */
@Composable
public fun RedoAction(
    visible: Boolean,
    onRedo: () -> Unit,
) {
    if (visible) IconAction(Res.drawable.ic_redo, stringResource(Res.string.redo_last_change), onRedo)
}
