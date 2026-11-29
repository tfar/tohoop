package io.github.tfar.tohoop.feature.tasks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.tfar.tohoop.core.ui.AppAlertDialog
import io.github.tfar.tohoop.core.ui.LocalNotificationPermission
import io.github.tfar.tohoop.core.ui.formatShort
import io.github.tfar.tohoop.feature.tasks.resources.Res
import io.github.tfar.tohoop.feature.tasks.resources.action_close
import io.github.tfar.tohoop.feature.tasks.resources.notify_blocked
import io.github.tfar.tohoop.feature.tasks.resources.notify_follow
import io.github.tfar.tohoop.feature.tasks.resources.notify_mine
import io.github.tfar.tohoop.feature.tasks.resources.notify_off
import io.github.tfar.tohoop.feature.tasks.resources.notify_on
import io.github.tfar.tohoop.feature.tasks.resources.notify_rationale
import io.github.tfar.tohoop.feature.tasks.resources.notify_shared
import io.github.tfar.tohoop.feature.tasks.resources.notify_time
import io.github.tfar.tohoop.feature.tasks.resources.notify_title
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalTime
import org.jetbrains.compose.resources.stringResource

/** Daily summary settings of one list (ADR-0013). Turning a setting on asks for the permission in context. */
@Composable
internal fun NotificationDialogView(
    dialog: NotificationDialog,
    events: ListDetailViewModel.NotificationEvents,
) {
    val permission = LocalNotificationPermission.current
    val scope = rememberCoroutineScope()
    var granted by remember { mutableStateOf(permission.isGranted()) }
    // Ask only when the user turns something on, never on screen start (AGENTS.md §7.4).
    val askThen: (() -> Unit) -> Unit = { action ->
        scope.launch {
            granted = permission.request()
            action()
        }
    }
    AppAlertDialog(
        onDismissRequest = events::onClose,
        title = { Text(stringResource(Res.string.notify_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(Res.string.notify_rationale), style = MaterialTheme.typography.bodyMedium)
                SharedSwitch(
                    dialog.listNotify,
                ) { on -> if (on) askThen { events.onSetShared(true) } else events.onSetShared(false) }
                MyOverride(dialog.myOverride) { value ->
                    if (value ==
                        true
                    ) {
                        askThen { events.onSetMine(true) }
                    } else {
                        events.onSetMine(value)
                    }
                }
                SummaryTime(dialog.summaryTime, events::onSetTime)
                if (!granted) Text(stringResource(Res.string.notify_blocked), color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = { TextButton(onClick = events::onClose) { Text(stringResource(Res.string.action_close)) } },
    )
}

@Composable
private fun SharedSwitch(
    on: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(
                    min = 48.dp,
                ).toggleable(on, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(Res.string.notify_shared), modifier = Modifier.weight(1f))
        // The row handles the click, so the switch itself has no handler.
        Switch(checked = on, onCheckedChange = null)
    }
}

@Composable
private fun MyOverride(
    value: Boolean?,
    onChange: (Boolean?) -> Unit,
) {
    Text(stringResource(Res.string.notify_mine), style = MaterialTheme.typography.titleSmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OVERRIDE_CHOICES.forEach { (choice, label) ->
            FilterChip(value == choice, { onChange(choice) }, { Text(stringResource(label)) })
        }
    }
}

@Composable
private fun SummaryTime(
    time: LocalTime,
    onChange: (LocalTime) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Text(stringResource(Res.string.notify_time), style = MaterialTheme.typography.titleSmall)
    Box {
        OutlinedButton(onClick = { open = true }) { Text(time.formatShort()) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            SUMMARY_HOURS.map { LocalTime(it, 0) }.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option.formatShort()) },
                    onClick = {
                        open = false
                        onChange(option)
                    },
                )
            }
        }
    }
}

private val SUMMARY_HOURS = 6..22

private val OVERRIDE_CHOICES =
    listOf(
        null to Res.string.notify_follow,
        true to Res.string.notify_on,
        false to Res.string.notify_off,
    )
