package io.github.tfar.tohoop.feature.tasks

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.tfar.tohoop.core.model.TaskId
import io.github.tfar.tohoop.core.model.TimeEntry
import io.github.tfar.tohoop.core.ui.AppAlertDialog
import io.github.tfar.tohoop.core.ui.TimePickDialog
import io.github.tfar.tohoop.core.ui.durationText
import io.github.tfar.tohoop.core.ui.formatShort
import io.github.tfar.tohoop.core.ui.resources.Res
import io.github.tfar.tohoop.core.ui.resources.action_cancel
import io.github.tfar.tohoop.core.ui.resources.time_delete
import io.github.tfar.tohoop.core.ui.resources.time_edit_title
import io.github.tfar.tohoop.core.ui.resources.time_end
import io.github.tfar.tohoop.core.ui.resources.time_end_before_start
import io.github.tfar.tohoop.core.ui.resources.time_end_in_future
import io.github.tfar.tohoop.core.ui.resources.time_entry
import io.github.tfar.tohoop.core.ui.resources.time_entry_running
import io.github.tfar.tohoop.core.ui.resources.time_log_title
import io.github.tfar.tohoop.core.ui.resources.time_pick_end
import io.github.tfar.tohoop.core.ui.resources.time_pick_start
import io.github.tfar.tohoop.core.ui.resources.time_save
import io.github.tfar.tohoop.core.ui.resources.time_start
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * The timed stretches of a task in the editor, newest first (ADR-0053 rule 2). Each opens a
 * dialog to change its start and end with the time picker, or to delete it.
 */
@Composable
internal fun TimeLogPart(
    task: TaskId,
    log: List<TimeEntryUi>,
    events: ListDetailViewModel.TimeEvents,
) {
    if (log.isEmpty()) return
    var editing by remember { mutableStateOf<TimeEntry?>(null) }
    val zone = TimeZone.currentSystemDefault()
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            stringResource(Res.string.time_log_title),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.semantics { heading() },
        )
        log.forEach { (entry, person) ->
            val start = entry.start.toLocalDateTime(zone)
            val end = entry.end
            val line =
                if (end == null) {
                    stringResource(Res.string.time_entry_running, person.text, start.time.formatShort())
                } else {
                    stringResource(
                        Res.string.time_entry,
                        person.text,
                        start.time.formatShort(),
                        end.toLocalDateTime(zone).time.formatShort(),
                        durationText(entry.length(end)),
                    )
                }
            Text(
                line,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable(onClickLabel = stringResource(Res.string.time_edit_title)) { editing = entry }
                        .padding(vertical = 12.dp),
            )
        }
    }
    editing?.let { entry ->
        TimeEntryDialog(entry, zone, onDismiss = { editing = null }, onDelete = {
            editing = null
            events.onDelete(task, entry)
        }) { start, end ->
            editing = null
            events.onFix(task, entry, start, end)
        }
    }
}

/** Start and end of one stretch, on the day it started; each opens Material's time picker. */
@Composable
private fun TimeEntryDialog(
    entry: TimeEntry,
    zone: TimeZone,
    onDismiss: () -> Unit,
    onDelete: () -> Unit,
    onSave: (Instant, Instant?) -> Unit,
) {
    val day = entry.start.toLocalDateTime(zone).date
    var start by remember { mutableStateOf(entry.start.toLocalDateTime(zone).time) }
    var end by remember { mutableStateOf(entry.end?.toLocalDateTime(zone)?.time) }
    var picking by remember { mutableStateOf<Boolean?>(null) } // true: start, false: end

    fun at(time: LocalTime): Instant = day.atTime(time).toInstant(zone)
    val ordered = end?.let { at(it) >= at(start) } ?: true
    val past = (end?.let(::at) ?: at(start)) <= Clock.System.now()
    val valid = ordered && past
    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.time_edit_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { picking = true },
                ) { Text(stringResource(Res.string.time_start, start.formatShort())) }
                end?.let {
                    OutlinedButton(
                        onClick = { picking = false },
                    ) { Text(stringResource(Res.string.time_end, it.formatShort())) }
                }
                if (!ordered) {
                    Text(
                        stringResource(Res.string.time_end_before_start),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                if (!past) Text(stringResource(Res.string.time_end_in_future), color = MaterialTheme.colorScheme.error)
                TextButton(
                    onClick = onDelete,
                ) { Text(stringResource(Res.string.time_delete), color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(at(start), end?.let(::at)) },
                enabled = valid,
            ) { Text(stringResource(Res.string.time_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.action_cancel)) } },
    )
    picking?.let { forStart ->
        TimePickDialog(
            title = stringResource(if (forStart) Res.string.time_pick_start else Res.string.time_pick_end),
            confirm = stringResource(Res.string.time_save),
            initial = if (forStart) start else end ?: start,
            onDismiss = { picking = null },
        ) {
            if (forStart) start = it else end = it
            picking = null
        }
    }
}
