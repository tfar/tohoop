package io.github.tfar.tohoop.feature.tasks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.tfar.tohoop.core.model.Effort
import io.github.tfar.tohoop.core.model.GrocerySection
import io.github.tfar.tohoop.core.model.PersonLabel
import io.github.tfar.tohoop.core.model.Reminder
import io.github.tfar.tohoop.core.model.Rotation
import io.github.tfar.tohoop.core.model.RotationMode
import io.github.tfar.tohoop.core.ui.LocalNotificationPermission
import io.github.tfar.tohoop.core.ui.formatMedium
import io.github.tfar.tohoop.core.ui.formatShort
import io.github.tfar.tohoop.core.ui.label
import io.github.tfar.tohoop.core.ui.resources.Res
import io.github.tfar.tohoop.core.ui.resources.effort_label
import io.github.tfar.tohoop.core.ui.resources.effort_normal
import io.github.tfar.tohoop.core.ui.resources.price_hint
import io.github.tfar.tohoop.core.ui.resources.price_label
import io.github.tfar.tohoop.core.ui.resources.reminder_label
import io.github.tfar.tohoop.core.ui.resources.reminder_none
import io.github.tfar.tohoop.core.ui.resources.reminder_on_due
import io.github.tfar.tohoop.core.ui.resources.reminder_once
import io.github.tfar.tohoop.core.ui.resources.reminder_remove
import io.github.tfar.tohoop.core.ui.resources.reminder_set
import io.github.tfar.tohoop.core.ui.resources.rotation_after_done
import io.github.tfar.tohoop.core.ui.resources.rotation_label
import io.github.tfar.tohoop.core.ui.resources.rotation_weekly
import io.github.tfar.tohoop.core.ui.resources.section_label
import io.github.tfar.tohoop.feature.tasks.resources.notify_blocked
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.stringResource
import io.github.tfar.tohoop.feature.tasks.resources.Res as TasksRes

/** My own reminder of the task in the task editor (ADR-0044). */
@Composable
internal fun ReminderEditor(
    editor: TaskEditor,
    today: LocalDate,
    events: ListDetailViewModel.HouseholdEvents,
) {
    // A task with a due date reminds on that day; any other task once on a chosen date (ADR-0044).
    val onDueDate = editor.canPostpone || editor.due != null
    ReminderPart(editor.household.reminder, onDueDate, today) { events.onReminder(editor.id, it) }
}

/** Section, effort, price and rotation in the task editor (ADR-0045 to ADR-0052). */
@Composable
internal fun HouseholdEditor(
    editor: TaskEditor,
    today: LocalDate,
    events: ListDetailViewModel.HouseholdEvents,
) {
    val household = editor.household
    if (household.shopping) {
        SectionPart(household.section) { events.onSection(editor.id, it) }
        PricePart(household.price) { events.onPrice(editor.id, it) }
    }
    EffortPart(household.effort) { events.onEffort(editor.id, it) }
    if (editor.canPostpone) {
        RotationPart(
            household.rotation,
            household.people,
            today,
        ) { events.onRotation(editor.id, it) }
    }
}

@Composable
private fun Heading(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
}

@Composable
private fun ReminderPart(
    reminder: Reminder?,
    onDueDate: Boolean,
    today: LocalDate,
    onChange: (Reminder?) -> Unit,
) {
    var picking by remember { mutableStateOf(false) }
    val permission = LocalNotificationPermission.current
    val scope = rememberCoroutineScope()
    var granted by remember { mutableStateOf(true) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Heading(stringResource(Res.string.reminder_label))
        Text(
            when (reminder) {
                null -> {
                    stringResource(Res.string.reminder_none)
                }

                is Reminder.OnDueDate -> {
                    stringResource(Res.string.reminder_on_due, reminder.time.formatShort())
                }

                is Reminder.Once -> {
                    stringResource(
                        Res.string.reminder_once,
                        reminder.at.date.formatMedium(),
                        reminder.at.time.formatShort(),
                    )
                }
            },
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { picking = true }) { Text(stringResource(Res.string.reminder_set)) }
            if (reminder !=
                null
            ) {
                TextButton(onClick = { onChange(null) }) { Text(stringResource(Res.string.reminder_remove)) }
            }
        }
    }
    if (!granted) Text(stringResource(TasksRes.string.notify_blocked), color = MaterialTheme.colorScheme.error)
    if (picking) {
        ReminderDialog(reminder, onDueDate, today, onDismiss = { picking = false }) {
            picking = false
            // Ask in context, when the user sets a reminder (AGENTS.md §7.4).
            scope.launch {
                granted = permission.request()
                onChange(it)
            }
        }
    }
}

@Composable
private fun SectionPart(
    section: GrocerySection?,
    onChange: (GrocerySection?) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Heading(stringResource(Res.string.section_label))
        Box {
            OutlinedButton(onClick = { open = true }) {
                Text(stringResource((section ?: GrocerySection.OTHER).label()))
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                GrocerySection.entries.forEach { choice ->
                    DropdownMenuItem(text = { Text(stringResource(choice.label())) }, onClick = {
                        open = false
                        onChange(choice)
                    })
                }
            }
        }
    }
}

@Composable
private fun PricePart(
    price: Long?,
    onChange: (String) -> Unit,
) {
    val stored = price?.let { "${it / CENTS}.${(it % CENTS).toString().padStart(2, '0')}" }.orEmpty()
    var text by remember(stored) { mutableStateOf(stored) }
    // The price is saved when the field loses focus, not on each key.
    OutlinedTextField(
        value = text,
        onValueChange = { text = it.filter { c -> c.isDigit() || c == ',' || c == '.' }.take(MAX_PRICE_CHARS) },
        label = { Text(stringResource(Res.string.price_label)) },
        supportingText = { Text(stringResource(Res.string.price_hint)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = Modifier.fillMaxWidth().onFocusChanged { if (!it.isFocused && text != stored) onChange(text) },
    )
}

@Composable
private fun EffortPart(
    effort: Effort?,
    onChange: (Effort?) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Heading(stringResource(Res.string.effort_label))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                effort == Effort.QUICK,
                { onChange(Effort.QUICK) },
                { Text(stringResource(Effort.QUICK.label())) },
            )
            FilterChip(effort == null, { onChange(null) }, { Text(stringResource(Res.string.effort_normal)) })
            FilterChip(effort == Effort.BIG, { onChange(Effort.BIG) }, { Text(stringResource(Effort.BIG.label())) })
        }
    }
}

/** People in the order chosen; a tap adds or removes one. Then the mode (ADR-0048). */
@Composable
private fun RotationPart(
    rotation: Rotation?,
    people: List<PersonLabel>,
    today: LocalDate,
    onChange: (Rotation?) -> Unit,
) {
    if (people.size < 2) return
    val chosen = rotation?.people.orEmpty()
    val mode = rotation?.mode ?: RotationMode.AFTER_DONE

    fun update(
        order: List<io.github.tfar.tohoop.core.model.UserId>,
        newMode: RotationMode,
    ) = onChange(
        Rotation(order, newMode, if (newMode == RotationMode.WEEKLY) rotation?.start ?: today else null)
            .takeIf { order.isNotEmpty() },
    )
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Heading(stringResource(Res.string.rotation_label))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            people.forEach { person ->
                val place = chosen.indexOf(person.id)
                FilterChip(
                    selected = place >= 0,
                    onClick = { update(if (place >= 0) chosen - person.id else chosen + person.id, mode) },
                    label = { Text(if (place >= 0) "${place + 1}. ${person.text}" else person.text) },
                )
            }
        }
        if (chosen.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(mode == RotationMode.AFTER_DONE, { update(chosen, RotationMode.AFTER_DONE) }, {
                    Text(stringResource(Res.string.rotation_after_done))
                })
                FilterChip(mode == RotationMode.WEEKLY, { update(chosen, RotationMode.WEEKLY) }, {
                    Text(stringResource(Res.string.rotation_weekly))
                })
            }
        }
    }
}

private const val CENTS = 100
private const val MAX_PRICE_CHARS = 9
