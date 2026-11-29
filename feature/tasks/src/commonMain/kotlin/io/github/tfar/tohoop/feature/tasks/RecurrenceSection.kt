package io.github.tfar.tohoop.feature.tasks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.tfar.tohoop.core.ui.PersonName
import io.github.tfar.tohoop.core.ui.countText
import io.github.tfar.tohoop.feature.tasks.resources.Res
import io.github.tfar.tohoop.feature.tasks.resources.action_undo
import io.github.tfar.tohoop.feature.tasks.resources.editor_repeat
import io.github.tfar.tohoop.feature.tasks.resources.history_days_ago_one
import io.github.tfar.tohoop.feature.tasks.resources.history_days_ago_other
import io.github.tfar.tohoop.feature.tasks.resources.history_title
import io.github.tfar.tohoop.feature.tasks.resources.history_today
import io.github.tfar.tohoop.feature.tasks.resources.repeat_after_done
import io.github.tfar.tohoop.feature.tasks.resources.repeat_days
import io.github.tfar.tohoop.feature.tasks.resources.repeat_days_error
import io.github.tfar.tohoop.feature.tasks.resources.repeat_every_n
import io.github.tfar.tohoop.feature.tasks.resources.repeat_none
import io.github.tfar.tohoop.feature.tasks.resources.repeat_weekdays
import io.github.tfar.tohoop.feature.tasks.resources.weekday_friday
import io.github.tfar.tohoop.feature.tasks.resources.weekday_monday
import io.github.tfar.tohoop.feature.tasks.resources.weekday_saturday
import io.github.tfar.tohoop.feature.tasks.resources.weekday_sunday
import io.github.tfar.tohoop.feature.tasks.resources.weekday_thursday
import io.github.tfar.tohoop.feature.tasks.resources.weekday_tuesday
import io.github.tfar.tohoop.feature.tasks.resources.weekday_wednesday
import kotlinx.datetime.DayOfWeek
import org.jetbrains.compose.resources.stringResource

/** Recurrence choice in the task editor (ADR-0011). */
@Composable
internal fun RecurrenceSection(
    draft: RecurrenceDraft,
    onChange: (RecurrenceDraft) -> Unit,
) {
    Text(stringResource(Res.string.editor_repeat), style = MaterialTheme.typography.titleSmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        REPEAT_LABELS.forEach { (kind, label) ->
            FilterChip(draft.kind == kind, { onChange(draft.copy(kind = kind)) }, { Text(stringResource(label)) })
        }
    }
    when (draft.kind) {
        RepeatKind.NONE -> {}

        RepeatKind.AFTER_DONE, RepeatKind.EVERY_N_DAYS -> {
            val valid =
                draft.days
                    .trim()
                    .toIntOrNull()
                    ?.let { it in 1..MAX_DAYS } == true
            OutlinedTextField(
                value = draft.days,
                onValueChange = { onChange(draft.copy(days = it.filter(Char::isDigit).take(MAX_DIGITS))) },
                label = { Text(stringResource(Res.string.repeat_days)) },
                isError = !valid,
                supportingText = { if (!valid) Text(stringResource(Res.string.repeat_days_error)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        RepeatKind.WEEKDAYS -> {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WEEKDAY_LABELS.forEach { (day, label) ->
                    FilterChip(
                        selected = day in draft.weekdays,
                        onClick = {
                            onChange(
                                draft.copy(
                                    weekdays =
                                        if (day in
                                            draft.weekdays
                                        ) {
                                            draft.weekdays - day
                                        } else {
                                            draft.weekdays + day
                                        },
                                ),
                            )
                        },
                        label = { Text(stringResource(label)) },
                    )
                }
            }
        }
    }
}

/** Who did the task and when, newest first, with undo for the user's own newest completion. */
@Composable
internal fun HistorySection(
    history: List<HistoryEntry>,
    onUndo: (HistoryEntry) -> Unit,
) {
    if (history.isEmpty()) return
    Text(stringResource(Res.string.history_title), style = MaterialTheme.typography.titleSmall)
    history.forEach { entry ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).semantics(mergeDescendants = true) {},
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PersonName(entry.by)
                Text(
                    if (entry.daysAgo <= 0) {
                        stringResource(Res.string.history_today)
                    } else {
                        countText(entry.daysAgo, Res.string.history_days_ago_one, Res.string.history_days_ago_other)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            if (entry.canUndo) TextButton(onClick = { onUndo(entry) }) { Text(stringResource(Res.string.action_undo)) }
        }
    }
}

private val REPEAT_LABELS =
    listOf(
        RepeatKind.NONE to Res.string.repeat_none,
        RepeatKind.AFTER_DONE to Res.string.repeat_after_done,
        RepeatKind.EVERY_N_DAYS to Res.string.repeat_every_n,
        RepeatKind.WEEKDAYS to Res.string.repeat_weekdays,
    )

private val WEEKDAY_LABELS =
    listOf(
        DayOfWeek.MONDAY to Res.string.weekday_monday,
        DayOfWeek.TUESDAY to Res.string.weekday_tuesday,
        DayOfWeek.WEDNESDAY to Res.string.weekday_wednesday,
        DayOfWeek.THURSDAY to Res.string.weekday_thursday,
        DayOfWeek.FRIDAY to Res.string.weekday_friday,
        DayOfWeek.SATURDAY to Res.string.weekday_saturday,
        DayOfWeek.SUNDAY to Res.string.weekday_sunday,
    )

private const val MAX_DAYS = 3650
private const val MAX_DIGITS = 4
