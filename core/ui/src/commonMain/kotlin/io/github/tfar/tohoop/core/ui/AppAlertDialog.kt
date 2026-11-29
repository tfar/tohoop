package io.github.tfar.tohoop.core.ui

import androidx.compose.foundation.layout.imePadding
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.DialogProperties

/**
 * [AlertDialog] that stays above the software keyboard: the dialog ends at the top of the
 * keyboard, its body scrolls, and the buttons stay reachable (AGENTS.md §7.4). Use it for every
 * dialog, also without text fields, so all dialogs behave the same.
 */
@Composable
public fun AppAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = confirmButton,
        // The dialog window must receive the keyboard insets, then the padding moves it above them.
        modifier = modifier.imePadding(),
        dismissButton = dismissButton,
        title = title,
        text = text,
        properties = keyboardAwareDialogProperties(),
    )
}

/** Dialog properties under which the dialog content receives the keyboard (IME) insets. */
internal expect fun keyboardAwareDialogProperties(): DialogProperties
