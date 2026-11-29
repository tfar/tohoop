package io.github.tfar.tohoop.core.ui

import androidx.compose.ui.window.DialogProperties

// Desktop has no software keyboard: the defaults.
internal actual fun keyboardAwareDialogProperties(): DialogProperties = DialogProperties()
