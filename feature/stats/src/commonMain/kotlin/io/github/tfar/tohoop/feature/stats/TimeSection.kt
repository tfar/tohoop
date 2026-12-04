package io.github.tfar.tohoop.feature.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.tfar.tohoop.core.model.TimePeriod
import io.github.tfar.tohoop.core.ui.Avatar
import io.github.tfar.tohoop.core.ui.durationText
import io.github.tfar.tohoop.feature.stats.resources.Res
import io.github.tfar.tohoop.feature.stats.resources.period_day
import io.github.tfar.tohoop.feature.stats.resources.period_month
import io.github.tfar.tohoop.feature.stats.resources.period_quarter
import io.github.tfar.tohoop.feature.stats.resources.period_week
import io.github.tfar.tohoop.feature.stats.resources.stats_behind_reminder
import io.github.tfar.tohoop.feature.stats.resources.stats_compare
import io.github.tfar.tohoop.feature.stats.resources.stats_compare_text
import io.github.tfar.tohoop.feature.stats.resources.stats_highscores
import io.github.tfar.tohoop.feature.stats.resources.stats_highscores_empty
import io.github.tfar.tohoop.feature.stats.resources.stats_rank
import io.github.tfar.tohoop.feature.stats.resources.stats_time_average
import io.github.tfar.tohoop.feature.stats.resources.stats_time_empty
import io.github.tfar.tohoop.feature.stats.resources.stats_time_people
import io.github.tfar.tohoop.feature.stats.resources.stats_time_tasks
import io.github.tfar.tohoop.feature.stats.resources.stats_time_title
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/**
 * Tracked time (ADR-0053): time per person by name and per chore for the chosen period, the
 * household's "Compare time" switch, and with it the high scores and my "behind" reminder.
 */
internal fun LazyListScope.timeSection(
    time: TimeStatsUi,
    events: StatsViewModel.TimeEvents,
) {
    heading("time", Res.string.stats_time_title)
    if (time.people.isEmpty()) {
        item(key = "time-empty") {
            Text(stringResource(Res.string.stats_time_empty), style = MaterialTheme.typography.bodyLarge)
        }
    } else {
        heading("time-people", Res.string.stats_time_people, small = true)
        val max = time.people.maxOf { it.time }
        items(time.people, key = { "tp-" + it.person.id.value }) { TimeRow(it, it.time / max) }
        heading("time-tasks", Res.string.stats_time_tasks, small = true)
        items(time.tasks, key = { "tt-" + it.id.value }) { TaskTimeRow(it) }
    }
    item(key = "compare") {
        SwitchRow(
            stringResource(Res.string.stats_compare),
            stringResource(Res.string.stats_compare_text),
            time.compare,
            events::onCompareTime,
        )
    }
    if (time.compare) {
        heading("highscores", Res.string.stats_highscores)
        item(key = "hs-period") { HighscorePeriods(time.highscorePeriod, events::onHighscorePeriod) }
        if (time.highscores.isEmpty()) {
            item(key = "hs-empty") { Text(stringResource(Res.string.stats_highscores_empty)) }
        }
        items(time.highscores.withIndex().toList(), key = { "hs-" + it.value.person.id.value }) { (index, score) ->
            TimeRow(score, score.time / time.highscores.first().time, rank = index + 1)
        }
        item(key = "behind") {
            SwitchRow(
                stringResource(Res.string.stats_behind_reminder),
                null,
                time.behindReminder,
                events::onBehindReminder,
            )
        }
    }
}

private fun LazyListScope.heading(
    key: String,
    title: StringResource,
    small: Boolean = false,
) {
    item(key = "h-$key") {
        Text(
            stringResource(title),
            style = if (small) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(top = if (small) 4.dp else 12.dp).semantics { heading() },
        )
    }
}

/** A person with their time; the time is text, so the bar never carries meaning alone (§8.2). */
@Composable
private fun TimeRow(
    entry: PersonTime,
    fraction: Double,
    rank: Int? = null,
) {
    val name = entry.person.text
    val shown = rank?.let { stringResource(Res.string.stats_rank, it, name) } ?: name
    val time = durationText(entry.time)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clearAndSetSemantics { contentDescription = "$shown: $time" },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Avatar(entry.person)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row {
                Text(shown, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Text(time, style = MaterialTheme.typography.bodyMedium)
            }
            Box(
                Modifier
                    .fillMaxWidth(fraction.toFloat().coerceIn(MIN_FRACTION, 1f))
                    .height(8.dp)
                    .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(4.dp)),
            )
        }
    }
}

@Composable
private fun TaskTimeRow(task: TaskTime) {
    val time = durationText(task.time)
    val average = task.average?.let { durationText(it) }
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(task.title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Text(
            average?.let { stringResource(Res.string.stats_time_average, time, it) } ?: time,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
private fun SwitchRow(
    title: String,
    text: String?,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            text?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun HighscorePeriods(
    selected: TimePeriod,
    onSelect: (TimePeriod) -> Unit,
) {
    val labels =
        mapOf(
            TimePeriod.DAY to Res.string.period_day,
            TimePeriod.WEEK to Res.string.period_week,
            TimePeriod.MONTH to Res.string.period_month,
            TimePeriod.QUARTER to Res.string.period_quarter,
        )
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TimePeriod.entries.forEach { period ->
            FilterChip(
                selected = period == selected,
                onClick = { onSelect(period) },
                label = { Text(stringResource(labels.getValue(period))) },
            )
        }
    }
}

private const val MIN_FRACTION = 0.02f
