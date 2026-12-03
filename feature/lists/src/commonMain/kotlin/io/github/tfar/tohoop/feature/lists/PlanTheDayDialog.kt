package io.github.tfar.tohoop.feature.lists

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.tfar.tohoop.core.ui.AppAlertDialog
import io.github.tfar.tohoop.core.ui.PostponeMenu
import io.github.tfar.tohoop.core.ui.countText
import io.github.tfar.tohoop.core.ui.formatMedium
import io.github.tfar.tohoop.core.ui.resources.action_close
import io.github.tfar.tohoop.core.ui.resources.plan_done
import io.github.tfar.tohoop.core.ui.resources.plan_later
import io.github.tfar.tohoop.core.ui.resources.plan_left_one
import io.github.tfar.tohoop.core.ui.resources.plan_left_other
import io.github.tfar.tohoop.core.ui.resources.plan_nothing_left
import io.github.tfar.tohoop.core.ui.resources.plan_the_day
import io.github.tfar.tohoop.core.ui.resources.postpone
import io.github.tfar.tohoop.core.ui.resources.skip_this_time
import io.github.tfar.tohoop.feature.lists.resources.Res
import io.github.tfar.tohoop.feature.lists.resources.all_tasks_list_due
import io.github.tfar.tohoop.feature.lists.resources.list_in_folder
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.stringResource
import io.github.tfar.tohoop.core.ui.resources.Res as UiRes

/**
 * "Plan the day" (ADR-0040 rule 5): the overdue and today's chores, one card at a time, oldest
 * first. Each button writes only its own action; "Later" leaves the task as it is.
 */
@Composable
internal fun PlanTheDayDialog(
    plan: PlanUi,
    today: LocalDate,
    viewModel: AllTasksViewModel,
) {
    AppAlertDialog(
        onDismissRequest = viewModel::onPlanClose,
        title = { Text(stringResource(UiRes.string.plan_the_day)) },
        text = {
            // The next card is announced, so screen reader users hear that it changed.
            Column(
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val card = plan.card
                if (card == null) {
                    Text(stringResource(UiRes.string.plan_nothing_left))
                } else {
                    Card(card, plan.left)
                    Actions(card, today, viewModel)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = viewModel::onPlanClose,
            ) { Text(stringResource(UiRes.string.action_close)) }
        },
    )
}

@Composable
private fun Card(
    card: AllTaskRow,
    left: Int,
) {
    Text(listOfNotNull(card.quantity, card.title).joinToString(" "), style = MaterialTheme.typography.headlineSmall)
    val list = card.mark?.let { stringResource(Res.string.list_in_folder, card.listName, it.name) } ?: card.listName
    val due = card.due
    Text(
        if (due != null) stringResource(Res.string.all_tasks_list_due, list, due.formatMedium()) else list,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(
        countText(left, UiRes.string.plan_left_one, UiRes.string.plan_left_other),
        style = MaterialTheme.typography.labelLarge,
    )
}

@Composable
private fun Actions(
    card: AllTaskRow,
    today: LocalDate,
    viewModel: AllTasksViewModel,
) {
    // German and Low German labels are longer: the buttons wrap.
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { viewModel.onCheck(card) }) { Text(stringResource(UiRes.string.plan_done)) }
        // A one-time task has no "Skip" (ADR-0040 rule 6).
        if (card.repeating) {
            OutlinedButton(onClick = { viewModel.onSkip(card) }) { Text(stringResource(UiRes.string.skip_this_time)) }
        }
        PostponeMenu(today, onSkip = null, onPostpone = { viewModel.onPostponeTo(card, it) }) { open ->
            OutlinedButton(onClick = open) { Text(stringResource(UiRes.string.postpone)) }
        }
        TextButton(onClick = { viewModel.onPlanLater(card) }) { Text(stringResource(UiRes.string.plan_later)) }
    }
}
