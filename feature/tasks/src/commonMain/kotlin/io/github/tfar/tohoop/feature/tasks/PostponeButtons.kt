package io.github.tfar.tohoop.feature.tasks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import io.github.tfar.tohoop.core.model.TaskId
import io.github.tfar.tohoop.core.ui.IconAction
import io.github.tfar.tohoop.core.ui.PostponeMenu
import io.github.tfar.tohoop.core.ui.resources.Res
import io.github.tfar.tohoop.core.ui.resources.ic_more_vert
import io.github.tfar.tohoop.core.ui.resources.postpone
import io.github.tfar.tohoop.core.ui.resources.skip_this_time
import io.github.tfar.tohoop.core.ui.resources.task_more_actions
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.stringResource

/** "Skip this time" and "Postpone" in the editor of a repeating task (ADR-0040 rule 4). */
@Composable
internal fun PostponeButtons(
    id: TaskId,
    today: LocalDate,
    events: ListDetailViewModel.PostponeEvents,
) {
    // German and Low German labels are longer: the buttons wrap instead of shrinking.
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { events.onSkip(id) }) { Text(stringResource(Res.string.skip_this_time)) }
        PostponeMenu(today, onSkip = null, onPostpone = { events.onPostponeTo(id, it) }) { open ->
            OutlinedButton(onClick = open) { Text(stringResource(Res.string.postpone)) }
        }
    }
}

/** Skip and postpone for a repeating task, behind a "More actions" button (ADR-0040). */
@Composable
internal fun RowPostponeMenu(
    row: TaskRow,
    today: LocalDate?,
    events: ListDetailViewModel.PostponeEvents,
) {
    // Skip and postpone for a repeating task, postpone for a dated one-time task (ADR-0040).
    if (today == null || (row.schedule == null && row.dueInDays == null)) return
    val skip = if (row.schedule != null) ({ events.onSkip(row.id) }) else null
    PostponeMenu(today, skip, { events.onPostponeTo(row.id, it) }) { open ->
        IconAction(Res.drawable.ic_more_vert, stringResource(Res.string.task_more_actions, row.title), open)
    }
}
