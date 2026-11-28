package io.github.tfar.tohoop.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf

/** A camera QR scanner. Platforms without a camera provide none (ADR-0015). */
public interface QrScanner {
    /** Full-screen scanner. Calls [onResult] once with the decoded text, or [onCancel]. */
    @Composable
    public fun Content(
        onResult: (String) -> Unit,
        onCancel: () -> Unit,
    )
}

/** The platform's QR scanner, or null if there is none (desktop). */
public val LocalQrScanner: ProvidableCompositionLocal<QrScanner?> = staticCompositionLocalOf { null }
