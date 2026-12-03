package io.github.tfar.tohoop.feature.tasks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import io.github.tfar.tohoop.core.ui.DatePickDialog
import io.github.tfar.tohoop.core.ui.countText
import io.github.tfar.tohoop.core.ui.formatMedium
import io.github.tfar.tohoop.core.ui.resources.due_date
import io.github.tfar.tohoop.core.ui.resources.due_date_pick
import io.github.tfar.tohoop.core.ui.resources.due_on
import io.github.tfar.tohoop.core.ui.resources.no_due_date
import io.github.tfar.tohoop.feature.tasks.resources.Res
import io.github.tfar.tohoop.feature.tasks.resources.due_in_one
import io.github.tfar.tohoop.feature.tasks.resources.due_in_other
import io.github.tfar.tohoop.feature.tasks.resources.due_today
import io.github.tfar.tohoop.feature.tasks.resources.overdue_one
import io.github.tfar.tohoop.feature.tasks.resources.overdue_other
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.stringResource
import io.github.tfar.tohoop.core.ui.resources.Res as UiRes

/**
 * "Due today", "Due in 3 days" or "2 days overdue", for repeating and dated one-time tasks
 * (ADR-0041 rule 4). The text carries the meaning; color only supports it (AGENTS.md §8.2).
 */
@Composable
internal fun DueLine(dueInDays: Int) {
    val due =
        when {
            dueInDays < 0 -> countText(-dueInDays, Res.string.overdue_one, Res.string.overdue_other)
            dueInDays == 0 -> stringResource(Res.string.due_today)
            else -> countText(dueInDays, Res.string.due_in_one, Res.string.due_in_other)
        }
    Text(
        due,
        style = MaterialTheme.typography.bodyMedium,
        color = if (dueInDays < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** "Due date" in the editor of a one-time task: a date picker and "No due date" (ADR-0041 rule 2). */
@Composable
internal fun DueDateSection(
    editor: TaskEditor,
    today: LocalDate,
    events: ListDetailViewModel.PostponeEvents,
) {
    var picking by remember { mutableStateOf(false) }
    val title = stringResource(UiRes.string.due_date)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
        val due = editor.due
        val text = due?.let { stringResource(UiRes.string.due_on, it.formatMedium()) }
        Text(text ?: stringResource(UiRes.string.no_due_date))
        // German and Low German labels are longer: the buttons wrap.
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { picking = true }) { Text(stringResource(UiRes.string.due_date_pick)) }
            if (due != null) {
                TextButton(
                    onClick = { events.onDueChange(editor.id, null) },
                ) { Text(stringResource(UiRes.string.no_due_date)) }
            }
        }
    }
    if (picking) {
        DatePickDialog(
            title = title,
            confirm = title,
            today = today,
            initial = editor.due ?: today,
            onDismiss = { picking = false },
        ) {
            picking = false
            events.onDueChange(editor.id, it)
        }
    }
}
