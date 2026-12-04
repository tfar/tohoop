package io.github.tfar.tohoop.core.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.tfar.tohoop.core.ui.resources.Res
import io.github.tfar.tohoop.core.ui.resources.action_cancel
import io.github.tfar.tohoop.core.ui.resources.postpone
import io.github.tfar.tohoop.core.ui.resources.postpone_in_3_days
import io.github.tfar.tohoop.core.ui.resources.postpone_pick_date
import io.github.tfar.tohoop.core.ui.resources.postpone_title
import io.github.tfar.tohoop.core.ui.resources.postpone_tomorrow
import io.github.tfar.tohoop.core.ui.resources.skip_this_time
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Instant

/**
 * "Skip this time" and "Postpone" of a repeating task (ADR-0040), as a menu at [anchor].
 * [onSkip] is null where skipping is not possible. "Pick a date" opens a date picker.
 */
@Composable
public fun PostponeMenu(
    today: LocalDate,
    onSkip: (() -> Unit)?,
    onPostpone: (LocalDate) -> Unit,
    anchor: @Composable (open: () -> Unit) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    Box {
        anchor { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            onSkip?.let { skip ->
                DropdownMenuItem(text = { Text(stringResource(Res.string.skip_this_time)) }, onClick = {
                    open = false
                    skip()
                })
                HorizontalDivider()
            }
            // A heading for the three choices; it is not a button.
            Text(
                stringResource(Res.string.postpone),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            )
            val choices = listOf(Res.string.postpone_tomorrow to 1, Res.string.postpone_in_3_days to IN_THREE_DAYS)
            choices.forEach { (label, days) ->
                DropdownMenuItem(text = { Text(stringResource(label)) }, onClick = {
                    open = false
                    onPostpone(today.plus(DatePeriod(days = days)))
                })
            }
            DropdownMenuItem(text = { Text(stringResource(Res.string.postpone_pick_date)) }, onClick = {
                open = false
                picking = true
            })
        }
    }
    if (picking) {
        PostponeDateDialog(today, onDismiss = { picking = false }) {
            picking = false
            onPostpone(it)
        }
    }
}

/** A date picker for "Postpone": from today on, tomorrow chosen at first (ADR-0040). */
@Composable
private fun PostponeDateDialog(
    today: LocalDate,
    onDismiss: () -> Unit,
    onPick: (LocalDate) -> Unit,
) {
    DatePickDialog(
        title = stringResource(Res.string.postpone_title),
        confirm = stringResource(Res.string.postpone),
        today = today,
        initial = today.plus(DatePeriod(days = 1)),
        onDismiss = onDismiss,
        onPick = onPick,
    )
}

/**
 * A date picker from [today] on, with [initial] chosen: for "Postpone" (ADR-0040) and the due
 * date of a one-time task (ADR-0041). With [pastOnly], it offers [today] and the days before
 * instead, for the day of a timed stretch (ADR-0053).
 */
@Composable
public fun DatePickDialog(
    title: String,
    confirm: String,
    today: LocalDate,
    initial: LocalDate,
    onDismiss: () -> Unit,
    pastOnly: Boolean = false,
    onPick: (LocalDate) -> Unit,
) {
    // The picker counts in UTC midnights.
    val first = today.utcMillis()
    val state =
        rememberDatePickerState(
            initialSelectedDateMillis = (if (pastOnly) minOf(initial, today) else maxOf(initial, today)).utcMillis(),
            selectableDates =
                object : SelectableDates {
                    override fun isSelectableDate(utcTimeMillis: Long): Boolean =
                        if (pastOnly) utcTimeMillis <= first else utcTimeMillis >= first

                    override fun isSelectableYear(year: Int): Boolean =
                        if (pastOnly) {
                            year <= today.year
                        } else {
                            year >=
                                today.year
                        }
                },
        )
    // An alert dialog is narrower than the 360 dp calendar, so this is a plain dialog of that
    // width, as Material's date picker dialog. There is no text field: no keyboard insets.
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.width(PICKER_WIDTH),
        ) {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    title,
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.padding(start = 24.dp, top = 24.dp, end = 24.dp),
                )
                DatePicker(state, title = null, headline = null, showModeToggle = false)
                Row(Modifier.align(Alignment.End).padding(end = 12.dp, bottom = 12.dp)) {
                    TextButton(onClick = onDismiss) { Text(stringResource(Res.string.action_cancel)) }
                    TextButton(
                        onClick = {
                            state.selectedDateMillis?.let {
                                onPick(Instant.fromEpochMilliseconds(it).toLocalDateTime(TimeZone.UTC).date)
                            }
                        },
                        enabled = state.selectedDateMillis != null,
                    ) { Text(confirm) }
                }
            }
        }
    }
}

private fun LocalDate.utcMillis(): Long = atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds()

private const val IN_THREE_DAYS = 3
private val PICKER_WIDTH = 360.dp
