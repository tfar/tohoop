package io.github.tfar.tohoop.feature.tasks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.tfar.tohoop.core.ui.PersonName
import io.github.tfar.tohoop.core.ui.countText
import io.github.tfar.tohoop.feature.tasks.resources.Res
import io.github.tfar.tohoop.feature.tasks.resources.action_undo
import io.github.tfar.tohoop.feature.tasks.resources.history_days_ago_one
import io.github.tfar.tohoop.feature.tasks.resources.history_days_ago_other
import io.github.tfar.tohoop.feature.tasks.resources.history_title
import io.github.tfar.tohoop.feature.tasks.resources.history_today
import org.jetbrains.compose.resources.stringResource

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
            // Wraps at large font scales instead of squeezing the text.
            FlowRow(
                Modifier.weight(1f).semantics(mergeDescendants = true) {},
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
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
