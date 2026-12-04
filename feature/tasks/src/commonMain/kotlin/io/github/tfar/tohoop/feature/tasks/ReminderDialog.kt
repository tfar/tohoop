package io.github.tfar.tohoop.feature.tasks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import io.github.tfar.tohoop.core.model.Reminder
import io.github.tfar.tohoop.core.ui.AppAlertDialog
import io.github.tfar.tohoop.core.ui.DatePickDialog
import io.github.tfar.tohoop.core.ui.formatMedium
import io.github.tfar.tohoop.core.ui.formatShort
import io.github.tfar.tohoop.core.ui.resources.Res
import io.github.tfar.tohoop.core.ui.resources.action_cancel
import io.github.tfar.tohoop.core.ui.resources.reminder_date
import io.github.tfar.tohoop.core.ui.resources.reminder_hour
import io.github.tfar.tohoop.core.ui.resources.reminder_minute
import io.github.tfar.tohoop.core.ui.resources.reminder_set
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import org.jetbrains.compose.resources.stringResource

/**
 * Picks the time of a reminder, and the date for a task without a due date (ADR-0044). Hours and
 * quarter hours in menus: Material's time picker is still experimental.
 */
@Composable
internal fun ReminderDialog(
    current: Reminder?,
    onDueDate: Boolean,
    today: LocalDate,
    onDismiss: () -> Unit,
    onPick: (Reminder) -> Unit,
) {
    val start =
        when (current) {
            is Reminder.OnDueDate -> current.time
            is Reminder.Once -> current.at.time
            null -> LocalTime(DEFAULT_HOUR, 0)
        }
    var hour by remember { mutableStateOf(start.hour) }
    var minute by remember { mutableStateOf(start.minute - start.minute % QUARTER) }
    var date by remember { mutableStateOf((current as? Reminder.Once)?.at?.date ?: today) }
    var pickingDate by remember { mutableStateOf(false) }
    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.reminder_set)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!onDueDate) {
                    OutlinedButton(onClick = { pickingDate = true }) {
                        Text("${stringResource(Res.string.reminder_date)}: ${date.formatMedium()}")
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberMenu(stringResource(Res.string.reminder_hour), (0 until HOURS).toList(), hour, { "$it" }) {
                        hour =
                            it
                    }
                    NumberMenu(
                        stringResource(Res.string.reminder_minute),
                        MINUTES,
                        minute,
                        { it.toString().padStart(2, '0') },
                    ) {
                        minute = it
                    }
                }
                Text(LocalTime(hour, minute).formatShort())
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val time = LocalTime(hour, minute)
                onPick(if (onDueDate) Reminder.OnDueDate(time) else Reminder.Once(LocalDateTime(date, time)))
            }) { Text(stringResource(Res.string.reminder_set)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.action_cancel)) } },
    )
    if (pickingDate) {
        val title = stringResource(Res.string.reminder_date)
        DatePickDialog(title, title, today, date, onDismiss = { pickingDate = false }) {
            date = it
            pickingDate = false
        }
    }
}

@Composable
private fun NumberMenu(
    label: String,
    values: List<Int>,
    value: Int,
    format: (Int) -> String,
    onPick: (Int) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { open = true }) { Text("$label: ${format(value)}") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            values.forEach { v ->
                DropdownMenuItem(text = { Text(format(v)) }, onClick = {
                    open = false
                    onPick(v)
                })
            }
        }
    }
}

private const val HOURS = 24
private const val QUARTER = 15
private const val DEFAULT_HOUR = 18
private val MINUTES = listOf(0, 15, 30, 45)
