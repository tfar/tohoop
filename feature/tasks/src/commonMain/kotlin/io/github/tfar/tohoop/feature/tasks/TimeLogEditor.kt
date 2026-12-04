package io.github.tfar.tohoop.feature.tasks

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.unit.dp
import io.github.tfar.tohoop.core.model.TaskId
import io.github.tfar.tohoop.core.model.TimeEntry
import io.github.tfar.tohoop.core.ui.AppAlertDialog
import io.github.tfar.tohoop.core.ui.Avatar
import io.github.tfar.tohoop.core.ui.DatePickDialog
import io.github.tfar.tohoop.core.ui.TimePickDialog
import io.github.tfar.tohoop.core.ui.durationText
import io.github.tfar.tohoop.core.ui.formatMedium
import io.github.tfar.tohoop.core.ui.formatShort
import io.github.tfar.tohoop.core.ui.resources.Res
import io.github.tfar.tohoop.core.ui.resources.action_cancel
import io.github.tfar.tohoop.core.ui.resources.time_day
import io.github.tfar.tohoop.core.ui.resources.time_delete
import io.github.tfar.tohoop.core.ui.resources.time_edit_title
import io.github.tfar.tohoop.core.ui.resources.time_end
import io.github.tfar.tohoop.core.ui.resources.time_end_in_future
import io.github.tfar.tohoop.core.ui.resources.time_end_next_day
import io.github.tfar.tohoop.core.ui.resources.time_length
import io.github.tfar.tohoop.core.ui.resources.time_log_title
import io.github.tfar.tohoop.core.ui.resources.time_meta
import io.github.tfar.tohoop.core.ui.resources.time_pick_day
import io.github.tfar.tohoop.core.ui.resources.time_pick_end
import io.github.tfar.tohoop.core.ui.resources.time_pick_start
import io.github.tfar.tohoop.core.ui.resources.time_save
import io.github.tfar.tohoop.core.ui.resources.time_since
import io.github.tfar.tohoop.core.ui.resources.time_span
import io.github.tfar.tohoop.core.ui.resources.time_start
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * The timed stretches of a task, newest first, in their own group of the editor (ADR-0053
 * rule 2). Fixing a forgotten timer is common, so the group is not hidden in "Activity". Each
 * row opens a dialog to change the day, start and end, or to delete the stretch.
 */
@Composable
internal fun TimeGroup(
    task: TaskId,
    log: List<TimeEntryUi>,
    events: ListDetailViewModel.TimeEvents,
) {
    if (log.isEmpty()) return
    var editing by remember { mutableStateOf<TimeEntry?>(null) }
    val zone = TimeZone.currentSystemDefault()
    EditorGroup(stringResource(Res.string.time_log_title)) {
        Column {
            log.forEach { TimeRow(it, zone) { editing = it.entry } }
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

/** One stretch: who, from and to, then the day and the length. The whole row opens the dialog. */
@Composable
private fun TimeRow(
    item: TimeEntryUi,
    zone: TimeZone,
    onOpen: () -> Unit,
) {
    val (entry, person) = item
    val start = entry.start.toLocalDateTime(zone)
    val end = entry.end
    val span =
        if (end == null) {
            stringResource(Res.string.time_since, start.time.formatShort())
        } else {
            stringResource(Res.string.time_span, start.time.formatShort(), end.toLocalDateTime(zone).time.formatShort())
        }
    val meta =
        stringResource(
            Res.string.time_meta,
            person.text,
            start.date.formatMedium(),
            durationText(entry.length(end ?: Clock.System.now())),
        )
    val editLabel = stringResource(Res.string.time_edit_title)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(onClickLabel = editLabel, onClick = onOpen)
            .clearAndSetSemantics {
                contentDescription = "$span, $meta"
                role = Role.Button
                onClick(editLabel) {
                    onOpen()
                    true
                }
            }.padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Avatar(person, size = 28.dp)
        Column(Modifier.weight(1f)) {
            Text(span, style = MaterialTheme.typography.bodyLarge)
            Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** What the dialog's picker changes. */
private enum class Picking { DAY, START, END }

/**
 * Day, start and end of one stretch, each with Material's picker. An end before the start ends
 * on the next day; the dialog says so and shows the length.
 */
@Composable
private fun TimeEntryDialog(
    entry: TimeEntry,
    zone: TimeZone,
    onDismiss: () -> Unit,
    onDelete: () -> Unit,
    onSave: (Instant, Instant?) -> Unit,
) {
    var draft by remember { mutableStateOf(TimeEntryDraft.of(entry, zone)) }
    var picking by remember { mutableStateOf<Picking?>(null) }
    val now = Clock.System.now()
    val today = now.toLocalDateTime(zone).date
    val past = draft.isPast(zone, now)
    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.time_edit_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { picking = Picking.DAY }) {
                    Text(stringResource(Res.string.time_day, draft.day.formatMedium()))
                }
                OutlinedButton(onClick = { picking = Picking.START }) {
                    Text(stringResource(Res.string.time_start, draft.start.formatShort()))
                }
                draft.end?.let {
                    OutlinedButton(onClick = { picking = Picking.END }) {
                        val label = if (draft.endsNextDay) Res.string.time_end_next_day else Res.string.time_end
                        Text(stringResource(label, it.formatShort()))
                    }
                }
                Text(stringResource(Res.string.time_length, durationText(draft.length(zone, now))))
                if (!past) Text(stringResource(Res.string.time_end_in_future), color = MaterialTheme.colorScheme.error)
                TextButton(
                    onClick = onDelete,
                ) { Text(stringResource(Res.string.time_delete), color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(draft.startAt(zone), draft.endAt(zone)) },
                enabled = past,
            ) { Text(stringResource(Res.string.time_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.action_cancel)) } },
    )
    picking?.let { what ->
        DraftPicker(what, draft, today, onDismiss = { picking = null }) {
            draft = it
            picking = null
        }
    }
}

/** The day, start or end picker of the dialog; [onPick] gets the changed draft. */
@Composable
private fun DraftPicker(
    what: Picking,
    draft: TimeEntryDraft,
    today: LocalDate,
    onDismiss: () -> Unit,
    onPick: (TimeEntryDraft) -> Unit,
) {
    val save = stringResource(Res.string.time_save)
    when (what) {
        Picking.DAY -> {
            DatePickDialog(
                stringResource(Res.string.time_pick_day),
                save,
                today,
                draft.day,
                onDismiss,
                pastOnly = true,
            ) {
                onPick(draft.copy(day = it))
            }
        }

        Picking.START -> {
            TimePickDialog(stringResource(Res.string.time_pick_start), save, draft.start, onDismiss) {
                onPick(draft.copy(start = it))
            }
        }

        Picking.END -> {
            TimePickDialog(stringResource(Res.string.time_pick_end), save, draft.end ?: draft.start, onDismiss) {
                onPick(draft.copy(end = it))
            }
        }
    }
}
