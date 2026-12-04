package io.github.tfar.tohoop.feature.lists

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tfar.tohoop.core.ui.AppAlertDialog
import io.github.tfar.tohoop.core.ui.DatePickDialog
import io.github.tfar.tohoop.core.ui.countText
import io.github.tfar.tohoop.core.ui.formatMedium
import io.github.tfar.tohoop.core.ui.formatShort
import io.github.tfar.tohoop.core.ui.resources.Res
import io.github.tfar.tohoop.core.ui.resources.action_close
import io.github.tfar.tohoop.core.ui.resources.action_sync_now
import io.github.tfar.tohoop.core.ui.resources.pause_action
import io.github.tfar.tohoop.core.ui.resources.pause_banner
import io.github.tfar.tohoop.core.ui.resources.pause_banner_in
import io.github.tfar.tohoop.core.ui.resources.pause_end
import io.github.tfar.tohoop.core.ui.resources.pause_title
import io.github.tfar.tohoop.core.ui.resources.sync_details
import io.github.tfar.tohoop.core.ui.resources.sync_last
import io.github.tfar.tohoop.core.ui.resources.sync_not_yet
import io.github.tfar.tohoop.core.ui.resources.sync_problem
import io.github.tfar.tohoop.core.ui.resources.sync_title
import io.github.tfar.tohoop.core.ui.resources.sync_waiting_one
import io.github.tfar.tohoop.core.ui.resources.sync_waiting_other
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Instant

/**
 * Above the lists: the household pause with "End pause" (ADR-0047), and the sync line with
 * "Pause chores…". A tap on the sync line opens the sync details (ADR-0050).
 */
@Composable
internal fun FolderStatusBar(status: FolderStatus) {
    val state by status.state.collectAsStateWithLifecycle()
    var details by remember { mutableStateOf(false) }
    var pausing by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        state.pauses.forEach { PauseBanner(it, state.syncs.size > 1, status::onEndPause) }
        Row(Modifier.padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                syncLine(state.lastSuccess, state.waiting),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier =
                    Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clickable(onClickLabel = stringResource(Res.string.sync_details), role = Role.Button) {
                            details =
                                true
                        }.padding(vertical = 14.dp),
            )
            if (state.pauses.isEmpty()) {
                TextButton(
                    onClick = { pausing = true },
                ) { Text(stringResource(Res.string.pause_action)) }
            }
        }
    }
    if (details) SyncDialog(state, status::onSyncNow) { details = false }
    val today = state.today
    if (pausing && today != null) {
        val title = stringResource(Res.string.pause_title)
        DatePickDialog(
            title,
            title,
            today,
            today.plus(DatePeriod(days = WEEK)),
            onDismiss = { pausing = false },
        ) { until ->
            pausing = false
            // One pause per shared folder; the overview pauses all its folders (ADR-0047).
            state.syncs.forEach { status.onPause(it.folder, until) }
        }
    }
}

/** "Chores paused until Jan 6" with "End pause" (ADR-0047). */
@Composable
private fun PauseBanner(
    paused: FolderPause,
    many: Boolean,
    onEnd: (String) -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val until = paused.pause.until.formatMedium()
            Text(
                if (many) {
                    stringResource(Res.string.pause_banner_in, paused.name, until)
                } else {
                    stringResource(Res.string.pause_banner, until)
                },
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = { onEnd(paused.folder) },
            ) { Text(stringResource(Res.string.pause_end)) }
        }
    }
}

@Composable
private fun syncLine(
    lastSuccess: Instant?,
    waiting: Int,
): String {
    val last =
        lastSuccess?.let {
            val local = it.toLocalDateTime(TimeZone.currentSystemDefault())
            stringResource(Res.string.sync_last, local.date.formatMedium(), local.time.formatShort())
        } ?: stringResource(Res.string.sync_not_yet)
    return if (waiting >
        0
    ) {
        "$last · ${countText(waiting, Res.string.sync_waiting_one, Res.string.sync_waiting_other)}"
    } else {
        last
    }
}

/** Per shared folder: last sync, waiting changes and the last problem (ADR-0050). */
@Composable
private fun SyncDialog(
    state: FolderStatusUiState,
    onSyncNow: () -> Unit,
    onClose: () -> Unit,
) {
    AppAlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(Res.string.sync_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                state.syncs.forEach { folder ->
                    Column {
                        if (state.syncs.size > 1) Text(folder.name, style = MaterialTheme.typography.titleSmall)
                        Text(syncLine(folder.lastSuccess, folder.waiting))
                        if (folder.failed) {
                            Text(
                                stringResource(Res.string.sync_problem),
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(Res.string.action_close)) } },
        dismissButton = { TextButton(onClick = onSyncNow) { Text(stringResource(Res.string.action_sync_now)) } },
    )
}

private const val WEEK = 7
