package io.github.tfar.tohoop.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tfar.tohoop.core.data.SessionState
import io.github.tfar.tohoop.core.data.SyncOutcome
import io.github.tfar.tohoop.core.data.SyncTrigger
import io.github.tfar.tohoop.core.sync.SyncResult
import io.github.tfar.tohoop.resources.Res
import io.github.tfar.tohoop.resources.action_sync_now
import io.github.tfar.tohoop.resources.app_name
import io.github.tfar.tohoop.resources.home_connected
import io.github.tfar.tohoop.resources.home_lists_count
import io.github.tfar.tohoop.resources.sync_status_failed
import io.github.tfar.tohoop.resources.sync_status_never
import io.github.tfar.tohoop.resources.sync_status_ok
import io.github.tfar.tohoop.resources.sync_status_power_save
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Duration.Companion.minutes

/** Placeholder home screen until the lists UI (M3). Shows the connection and sync state. */
@Composable
internal fun HomeScreen(session: SessionState.Connected) {
    val coordinator = session.coordinator
    val view by coordinator.view.collectAsStateWithLifecycle()
    val outcome by coordinator.lastOutcome.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    // Automatic sync while the screen is visible. It is skipped in power save mode.
    LaunchedEffect(coordinator) {
        while (true) {
            coordinator.sync(SyncTrigger.AUTOMATIC)
            delay(FOREGROUND_SYNC_INTERVAL)
        }
    }

    Scaffold { padding ->
        Column(
            modifier =
                Modifier
                    .padding(padding)
                    .padding(24.dp)
                    .widthIn(max = 560.dp)
                    .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                stringResource(Res.string.app_name),
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                stringResource(Res.string.home_connected, session.account.repositoryPath),
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(pluralStringResource(Res.plurals.home_lists_count, view.lists.size, view.lists.size))
            Text(
                stringResource(outcome.statusText()),
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            Button(onClick = { scope.launch { coordinator.sync(SyncTrigger.MANUAL) } }) {
                Text(stringResource(Res.string.action_sync_now))
            }
        }
    }
}

private fun SyncOutcome?.statusText(): StringResource =
    when (this) {
        null -> Res.string.sync_status_never
        SyncOutcome.SkippedPowerSave -> Res.string.sync_status_power_save
        is SyncOutcome.Completed ->
            if (result is SyncResult.Success) Res.string.sync_status_ok else Res.string.sync_status_failed
    }

private val FOREGROUND_SYNC_INTERVAL = 5.minutes
