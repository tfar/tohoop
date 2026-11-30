package io.github.tfar.tohoop.core.ui

import androidx.compose.runtime.Composable

/** The JVM has no reliable system setting; the app setting "Reduce motion" is the way (ADR-0023). */
@Composable
public actual fun systemReducesMotion(): Boolean = false
