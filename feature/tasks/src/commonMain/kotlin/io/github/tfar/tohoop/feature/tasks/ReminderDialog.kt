package io.github.tfar.tohoop.feature.tasks

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import io.github.tfar.tohoop.core.model.Reminder
import io.github.tfar.tohoop.core.ui.DatePickDialog
import io.github.tfar.tohoop.core.ui.TimePickDialog
import io.github.tfar.tohoop.core.ui.resources.Res
import io.github.tfar.tohoop.core.ui.resources.reminder_date
import io.github.tfar.tohoop.core.ui.resources.reminder_set
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import org.jetbrains.compose.resources.stringResource

/**
 * Picks a reminder with Material's pickers (ADR-0044): the date first for a task without a due
 * date, then the time.
 */
@Composable
internal fun ReminderDialog(
    current: Reminder?,
    onDueDate: Boolean,
    today: LocalDate,
    onDismiss: () -> Unit,
    onPick: (Reminder) -> Unit,
) {
    val time =
        when (current) {
            is Reminder.OnDueDate -> current.time
            is Reminder.Once -> current.at.time
            null -> LocalTime(DEFAULT_HOUR, 0)
        }
    var date by remember { mutableStateOf<LocalDate?>(if (onDueDate) today else null) }
    val chosen = date
    if (chosen == null) {
        val title = stringResource(Res.string.reminder_date)
        DatePickDialog(title, title, today, (current as? Reminder.Once)?.at?.date ?: today, onDismiss = onDismiss) {
            date =
                it
        }
    } else {
        val title = stringResource(Res.string.reminder_set)
        TimePickDialog(title, title, time, onDismiss = onDismiss) {
            onPick(if (onDueDate) Reminder.OnDueDate(it) else Reminder.Once(LocalDateTime(chosen, it)))
        }
    }
}

private const val DEFAULT_HOUR = 18
