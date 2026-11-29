package io.github.tfar.tohoop.feature.tasks

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import io.github.tfar.tohoop.core.ui.IconAction
import io.github.tfar.tohoop.core.ui.resources.ic_add
import io.github.tfar.tohoop.core.ui.resources.ic_drive_file_move
import io.github.tfar.tohoop.feature.tasks.resources.Res
import io.github.tfar.tohoop.feature.tasks.resources.action_add_sub_task
import io.github.tfar.tohoop.feature.tasks.resources.action_move_to
import io.github.tfar.tohoop.feature.tasks.resources.editor_sub_tasks
import io.github.tfar.tohoop.feature.tasks.resources.new_sub_task
import io.github.tfar.tohoop.feature.tasks.resources.sub_task_no_repeat
import io.github.tfar.tohoop.feature.tasks.resources.sub_task_of
import io.github.tfar.tohoop.feature.tasks.resources.task_mark_done
import io.github.tfar.tohoop.feature.tasks.resources.task_mark_open
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import io.github.tfar.tohoop.core.ui.resources.Res as UiRes

/** The sub-tasks of the task in the editor, and a field to add one (ADR-0022). */
@Composable
internal fun SubTaskSection(
    editor: TaskEditor,
    lines: List<SubTaskLine>,
    events: ListDetailViewModel.TreeEvents,
) {
    Text(stringResource(Res.string.editor_sub_tasks), style = MaterialTheme.typography.titleSmall)
    // The field comes first: it stays in place while new sub-tasks appear below it.
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            editor.newSubTaskTitle,
            events::onNewSubTaskTitleChange,
            label = { Text(stringResource(Res.string.new_sub_task)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { events.onAddSubTask() }),
            modifier = Modifier.weight(1f),
        )
        IconAction(
            UiRes.drawable.ic_add,
            stringResource(Res.string.action_add_sub_task),
            events::onAddSubTask,
            enabled = editor.newSubTaskTitle.isNotBlank(),
        )
    }
    lines.forEach { line ->
        val label = stringResource(if (line.done) Res.string.task_mark_open else Res.string.task_mark_done, line.title)
        Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Checkbox(
                checked = line.done,
                onCheckedChange = { events.onToggleSubTaskDone(line) },
                modifier = Modifier.semantics { contentDescription = label },
            )
            Text(
                line.title,
                style = MaterialTheme.typography.bodyLarge,
                textDecoration = if (line.done) TextDecoration.LineThrough else null,
            )
        }
    }
}

/** For a sub-task: names the parent and says why it cannot repeat. */
@Composable
internal fun ParentNote(parentTitle: String) {
    Text(stringResource(Res.string.sub_task_of, parentTitle), style = MaterialTheme.typography.titleSmall)
    Text(
        stringResource(Res.string.sub_task_no_repeat),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** Opens "Move to…" for the task in the editor. */
@Composable
internal fun MoveButton(onClick: () -> Unit) {
    OutlinedButton(onClick = onClick) {
        Icon(painterResource(UiRes.drawable.ic_drive_file_move), contentDescription = null)
        Spacer(Modifier.width(8.dp))
        Text(stringResource(Res.string.action_move_to))
    }
}
