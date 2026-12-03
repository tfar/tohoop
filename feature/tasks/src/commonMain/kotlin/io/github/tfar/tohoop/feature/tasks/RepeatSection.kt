package io.github.tfar.tohoop.feature.tasks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.tfar.tohoop.core.ui.DatePickDialog
import io.github.tfar.tohoop.core.ui.formatMedium
import io.github.tfar.tohoop.feature.tasks.resources.Res
import io.github.tfar.tohoop.feature.tasks.resources.editor_repeat
import io.github.tfar.tohoop.feature.tasks.resources.repeat_after_done
import io.github.tfar.tohoop.feature.tasks.resources.repeat_count_error
import io.github.tfar.tohoop.feature.tasks.resources.repeat_every
import io.github.tfar.tohoop.feature.tasks.resources.repeat_every_n
import io.github.tfar.tohoop.feature.tasks.resources.repeat_none
import io.github.tfar.tohoop.feature.tasks.resources.repeat_start
import io.github.tfar.tohoop.feature.tasks.resources.repeat_start_change
import io.github.tfar.tohoop.feature.tasks.resources.repeat_unit
import io.github.tfar.tohoop.feature.tasks.resources.repeat_unit_days
import io.github.tfar.tohoop.feature.tasks.resources.repeat_unit_months
import io.github.tfar.tohoop.feature.tasks.resources.repeat_unit_weeks
import io.github.tfar.tohoop.feature.tasks.resources.repeat_weekdays
import io.github.tfar.tohoop.feature.tasks.resources.repeat_weeks
import io.github.tfar.tohoop.feature.tasks.resources.repeat_weeks_error
import io.github.tfar.tohoop.feature.tasks.resources.weekday_friday
import io.github.tfar.tohoop.feature.tasks.resources.weekday_monday
import io.github.tfar.tohoop.feature.tasks.resources.weekday_saturday
import io.github.tfar.tohoop.feature.tasks.resources.weekday_sunday
import io.github.tfar.tohoop.feature.tasks.resources.weekday_thursday
import io.github.tfar.tohoop.feature.tasks.resources.weekday_tuesday
import io.github.tfar.tohoop.feature.tasks.resources.weekday_wednesday
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.stringResource

/**
 * Recurrence choice in the task editor (ADR-0011): an interval in days, weeks or calendar
 * months, weekdays with a week rhythm, and the start date of a fixed schedule (ADR-0042).
 */
@Composable
internal fun RecurrenceSection(
    draft: RecurrenceDraft,
    today: LocalDate?,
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
            IntervalField(draft, onChange)
        }

        RepeatKind.WEEKDAYS -> {
            WeekdayChoice(draft, onChange)
        }
    }
    if (draft.hasStart && today != null) StartDate(draft, today, onChange)
}

/** "Every [2] [Days | Weeks | Months]". */
@Composable
private fun IntervalField(
    draft: RecurrenceDraft,
    onChange: (RecurrenceDraft) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedTextField(
            value = draft.count,
            onValueChange = { onChange(draft.copy(count = it.filter(Char::isDigit).take(MAX_DIGITS))) },
            label = { Text(stringResource(Res.string.repeat_every)) },
            isError = !draft.countValid,
            supportingText = {
                if (!draft.countValid) {
                    Text(
                        stringResource(Res.string.repeat_count_error, draft.unit.max),
                    )
                }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )
        val unitLabel = stringResource(Res.string.repeat_unit)
        FlowRow(
            Modifier.semantics { contentDescription = unitLabel },
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            UNIT_LABELS.forEach { (unit, label) ->
                FilterChip(draft.unit == unit, { onChange(draft.copy(unit = unit)) }, { Text(stringResource(label)) })
            }
        }
    }
}

/** The weekdays, and "Every how many weeks" (ADR-0042 rule 3). */
@Composable
private fun WeekdayChoice(
    draft: RecurrenceDraft,
    onChange: (RecurrenceDraft) -> Unit,
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        WEEKDAY_LABELS.forEach { (day, label) ->
            val chosen = day in draft.weekdays
            FilterChip(
                selected = chosen,
                onClick = {
                    onChange(
                        draft.copy(weekdays = if (chosen) draft.weekdays - day else draft.weekdays + day),
                    )
                },
                label = { Text(stringResource(label)) },
            )
        }
    }
    OutlinedTextField(
        value = draft.weeks,
        onValueChange = { onChange(draft.copy(weeks = it.filter(Char::isDigit).take(2))) },
        label = { Text(stringResource(Res.string.repeat_weeks)) },
        isError = !draft.weeksValid,
        supportingText = { if (!draft.weeksValid) Text(stringResource(Res.string.repeat_weeks_error)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.fillMaxWidth(),
    )
}

/** "Starts Dec 15, 2026" with "Change start": a fixed schedule counts from it (ADR-0042 rule 4). */
@Composable
private fun StartDate(
    draft: RecurrenceDraft,
    today: LocalDate,
    onChange: (RecurrenceDraft) -> Unit,
) {
    var picking by remember { mutableStateOf(false) }
    val start = draft.anchor ?: today
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(Res.string.repeat_start, start.formatMedium()), modifier = Modifier.weight(1f))
        TextButton(onClick = { picking = true }) { Text(stringResource(Res.string.repeat_start_change)) }
    }
    if (picking) {
        val title = stringResource(Res.string.repeat_start_change)
        DatePickDialog(title, title, today, start, onDismiss = { picking = false }) {
            picking = false
            onChange(draft.copy(anchor = it))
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

private val UNIT_LABELS =
    listOf(
        IntervalUnit.DAYS to Res.string.repeat_unit_days,
        IntervalUnit.WEEKS to Res.string.repeat_unit_weeks,
        IntervalUnit.MONTHS to Res.string.repeat_unit_months,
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

private const val MAX_DIGITS = 4
