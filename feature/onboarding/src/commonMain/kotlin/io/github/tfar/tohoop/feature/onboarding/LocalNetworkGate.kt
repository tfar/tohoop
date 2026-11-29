package io.github.tfar.tohoop.feature.onboarding

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import io.github.tfar.tohoop.core.ui.LocalLocalNetworkPermission
import io.github.tfar.tohoop.core.ui.LocalNetworkDialog
import kotlinx.coroutines.launch

/**
 * Asks for the local network permission before the login starts, if the server needs it
 * (Android 17, ADR-0012). [content] gets the submit action to use.
 */
@Composable
internal fun LocalNetworkGate(
    server: OnboardingViewModel.ServerEvents,
    content: @Composable (onSubmit: () -> Unit) -> Unit,
) {
    val permission = LocalLocalNetworkPermission.current
    val scope = rememberCoroutineScope()
    var explain by remember { mutableStateOf(false) }
    content {
        scope.launch {
            val host = server.hostToCheck()
            if (host != null && permission.isNeededFor(host)) explain = true else server.onSubmit()
        }
    }
    if (explain) {
        LocalNetworkDialog(
            onAllow = {
                explain = false
                scope.launch { if (permission.request()) server.onSubmit() else server.onLocalNetworkDenied() }
            },
            onDismiss = {
                explain = false
                server.onLocalNetworkDenied()
            },
        )
    }
}
