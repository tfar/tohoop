package io.github.tfar.tohoop.main

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tfar.tohoop.core.data.SessionState
import io.github.tfar.tohoop.core.ui.clockOffsetText
import io.github.tfar.tohoop.core.ui.resources.ic_schedule
import io.github.tfar.tohoop.resources.Res
import io.github.tfar.tohoop.resources.clock_notice
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import io.github.tfar.tohoop.core.ui.resources.Res as UiRes

/** Shown while this device's clock is off by more than 10 minutes against the server (ADR-0027). */
@Composable
internal fun ClockNotice(session: SessionState.Connected) {
    val view by session.coordinator.view.collectAsStateWithLifecycle()
    val minutes = view.devices[session.account.deviceId]?.clockOffsetMinutes ?: 0
    if (minutes == 0) return
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            // Icon and text: the color is not the only sign (AGENTS.md §8.2).
            Icon(painterResource(UiRes.drawable.ic_schedule), contentDescription = null)
            Spacer(Modifier.width(12.dp))
            Text(
                stringResource(Res.string.clock_notice, clockOffsetText(minutes)),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}
