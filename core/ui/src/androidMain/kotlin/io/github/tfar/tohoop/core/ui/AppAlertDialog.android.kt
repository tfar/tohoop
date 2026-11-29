package io.github.tfar.tohoop.core.ui

import androidx.compose.ui.window.DialogProperties

// With decorFitsSystemWindows, the dialog window does not get the IME insets, so imePadding()
// sees none and the keyboard covers the dialog buttons.
internal actual fun keyboardAwareDialogProperties(): DialogProperties = DialogProperties(decorFitsSystemWindows = false)
