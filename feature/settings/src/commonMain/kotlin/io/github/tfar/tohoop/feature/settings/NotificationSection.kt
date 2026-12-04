package io.github.tfar.tohoop.feature.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tfar.tohoop.core.ui.LocalNotificationPermission
import io.github.tfar.tohoop.core.ui.TimePickDialog
import io.github.tfar.tohoop.core.ui.formatShort
import io.github.tfar.tohoop.core.ui.resources.ic_check
import io.github.tfar.tohoop.core.ui.resources.time_save
import io.github.tfar.tohoop.feature.settings.resources.Res
import io.github.tfar.tohoop.feature.settings.resources.notify_behind
import io.github.tfar.tohoop.feature.settings.resources.notify_behind_detail
import io.github.tfar.tohoop.feature.settings.resources.notify_blocked
import io.github.tfar.tohoop.feature.settings.resources.notify_lists
import io.github.tfar.tohoop.feature.settings.resources.notify_lists_detail
import io.github.tfar.tohoop.feature.settings.resources.notify_time
import io.github.tfar.tohoop.feature.settings.resources.notify_time_detail
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalTime
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import io.github.tfar.tohoop.core.ui.resources.Res as UiRes

/**
 * My notifications of each shared folder: summary time, the "behind" reminder and the lists in
 * my summary (ADR-0013, ADR-0053 rule 5). Turning something on asks for the permission in context.
 */
@Composable
internal fun NotificationSection(viewModel: NotificationSettingsViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val permission = LocalNotificationPermission.current
    val scope = rememberCoroutineScope()
    var granted by remember { mutableStateOf(permission.isGranted()) }
    // Ask only when the user turns something on, never on screen start (AGENTS.md §7.4). The
    // choice applies at once; the system question must not hold it back.
    val askThen: (Boolean, () -> Unit) -> Unit = { on, action ->
        action()
        if (on) scope.launch { granted = permission.request() }
    }
    val named = state.folders.size > 1
    state.folders.forEach { folder ->
        if (named) {
            Text(
                folder.name,
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(top = 4.dp).semantics { heading() },
            )
        }
        SummaryTimeRow(folder.summaryTime) { viewModel.onSummaryTime(folder.folder, it) }
        SwitchRow(Res.string.notify_behind, Res.string.notify_behind_detail, folder.behindReminder) { on ->
            askThen(on) { viewModel.onBehindReminder(folder.folder, on) }
        }
        if (folder.lists.isNotEmpty()) {
            ListChoice(folder) { list, on -> askThen(on) { viewModel.onListNotify(folder.folder, list.id, on) } }
        }
    }
    if (!granted) Text(stringResource(Res.string.notify_blocked), color = MaterialTheme.colorScheme.error)
}

/** The summary time with its explanation; the whole row opens the time picker. */
@Composable
private fun SummaryTimeRow(
    time: LocalTime,
    onChange: (LocalTime) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val title = stringResource(Res.string.notify_time)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClickLabel = title) { open = true },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                stringResource(Res.string.notify_time_detail),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(time.formatShort(), style = MaterialTheme.typography.titleMedium)
    }
    if (open) {
        TimePickDialog(title, stringResource(UiRes.string.time_save), time, onDismiss = { open = false }) {
            open = false
            onChange(it)
        }
    }
}

/** One chip per list; a selected chip is in my summary. Chips wrap at large font scales. */
@Composable
private fun ListChoice(
    folder: FolderNotifications,
    onChange: (ListNotifyRow, Boolean) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(Res.string.notify_lists), style = MaterialTheme.typography.bodyLarge)
        Text(
            stringResource(Res.string.notify_lists_detail),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            folder.lists.forEach { list ->
                FilterChip(
                    list.on,
                    { onChange(list, !list.on) },
                    { Text(list.name) },
                    // The check mark shows the choice without color alone (AGENTS.md §8.2).
                    leadingIcon =
                        if (list.on) {
                            { Icon(painterResource(UiRes.drawable.ic_check), null, Modifier.size(18.dp)) }
                        } else {
                            null
                        },
                )
            }
        }
    }
}
