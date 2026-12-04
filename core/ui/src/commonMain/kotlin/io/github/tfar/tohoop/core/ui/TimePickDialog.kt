package io.github.tfar.tohoop.core.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import io.github.tfar.tohoop.core.ui.resources.Res
import io.github.tfar.tohoop.core.ui.resources.action_cancel
import kotlinx.datetime.LocalTime
import org.jetbrains.compose.resources.stringResource

/**
 * Material's time picker in a dialog: for reminders (ADR-0044) and the daily summary time
 * (ADR-0013). The format follows the device: 24 hours or AM/PM.
 *
 * `TimePicker` is still `@ExperimentalMaterial3Api` in Material 3 1.9. The maintainer approved
 * it on 2026-12-04 ("use official UI components" for every time input, AGENTS.md §7.2). It
 * stays inside this function; no public API exposes an experimental type.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
public fun TimePickDialog(
    title: String,
    confirm: String,
    initial: LocalTime,
    onDismiss: () -> Unit,
    onPick: (LocalTime) -> Unit,
) {
    val state =
        rememberTimePickerState(initialHour = initial.hour, initialMinute = initial.minute, is24Hour = uses24Hours())
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    title,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.align(Alignment.Start).padding(bottom = 20.dp),
                )
                TimePicker(state)
                Row(Modifier.align(Alignment.End)) {
                    TextButton(onClick = onDismiss) { Text(stringResource(Res.string.action_cancel)) }
                    TextButton(onClick = { onPick(LocalTime(state.hour, state.minute)) }) { Text(confirm) }
                }
            }
        }
    }
}

/** True if the device shows times with 24 hours, as [formatShort] does. */
private fun uses24Hours(): Boolean = !LocalTime(HOUR_PM, 0).formatShort().any { it.isLetter() }

private const val HOUR_PM = 13
