package io.github.tfar.tohoop.main

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import io.github.tfar.tohoop.core.data.SessionState
import io.github.tfar.tohoop.core.data.SyncTrigger
import io.github.tfar.tohoop.core.ui.LocalLocalNetworkPermission
import io.github.tfar.tohoop.core.ui.LocalNetworkDialog
import io.ktor.http.parseUrl
import kotlinx.coroutines.launch

/**
 * A connected home server can lose the local network permission, for example after an update
 * to Android 17 or when the user revokes it. Sync cannot work then, so explain and ask once per
 * app start (ADR-0012, AGENTS.md §7.4).
 */
@Composable
internal fun LocalNetworkCheck(session: SessionState.Connected) {
    val permission = LocalLocalNetworkPermission.current
    val scope = rememberCoroutineScope()
    var explain by rememberSaveable { mutableStateOf(false) }
    var checked by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(session.account.serverUrl) {
        if (checked) return@LaunchedEffect
        checked = true
        val host = parseUrl(session.account.serverUrl)?.host ?: return@LaunchedEffect
        explain = permission.isNeededFor(host)
    }
    if (explain) {
        LocalNetworkDialog(
            onAllow = {
                explain = false
                scope.launch { if (permission.request()) session.coordinator.sync(SyncTrigger.MANUAL) }
            },
            onDismiss = { explain = false },
        )
    }
}
