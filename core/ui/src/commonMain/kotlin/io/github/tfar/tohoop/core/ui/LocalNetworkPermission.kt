package io.github.tfar.tohoop.core.ui

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import io.github.tfar.tohoop.core.ui.resources.Res
import io.github.tfar.tohoop.core.ui.resources.action_not_now
import io.github.tfar.tohoop.core.ui.resources.local_network_allow
import io.github.tfar.tohoop.core.ui.resources.local_network_rationale
import io.github.tfar.tohoop.core.ui.resources.local_network_title
import org.jetbrains.compose.resources.stringResource

/**
 * The system permission to connect to the local network. Android 17 blocks home servers
 * (ADR-0012) without it. Ask in context, with [LocalNetworkDialog] as the rationale.
 */
public interface LocalNetworkPermission {
    /** True if the app must ask before it can reach [host]. May resolve the host name. */
    public suspend fun isNeededFor(host: String): Boolean

    /** Shows the system prompt. Returns true if the app may use the local network. */
    public suspend fun request(): Boolean
}

/** Platforms without this permission, such as desktop and Android 16 and earlier. */
public object NoLocalNetworkPermission : LocalNetworkPermission {
    override suspend fun isNeededFor(host: String): Boolean = false

    override suspend fun request(): Boolean = true
}

/** The platform's local network permission. The Android activity provides its own. */
public val LocalLocalNetworkPermission: ProvidableCompositionLocal<LocalNetworkPermission> =
    staticCompositionLocalOf { NoLocalNetworkPermission }

/** Explains why the app asks for the local network before the system prompt (AGENTS.md §7.4). */
@Composable
public fun LocalNetworkDialog(
    onAllow: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.local_network_title)) },
        text = { Text(stringResource(Res.string.local_network_rationale)) },
        confirmButton = { TextButton(onClick = onAllow) { Text(stringResource(Res.string.local_network_allow)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.action_not_now)) } },
    )
}
