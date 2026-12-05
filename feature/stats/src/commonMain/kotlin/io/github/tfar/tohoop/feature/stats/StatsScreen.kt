package io.github.tfar.tohoop.feature.stats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tfar.tohoop.core.model.StatsPeriod
import io.github.tfar.tohoop.core.ui.IconAction
import io.github.tfar.tohoop.core.ui.ScreenHeader
import io.github.tfar.tohoop.core.ui.itemMotion
import io.github.tfar.tohoop.core.ui.resources.ic_arrow_back
import io.github.tfar.tohoop.feature.stats.resources.Res
import io.github.tfar.tohoop.feature.stats.resources.period_month
import io.github.tfar.tohoop.feature.stats.resources.period_week
import io.github.tfar.tohoop.feature.stats.resources.period_year
import io.github.tfar.tohoop.feature.stats.resources.section_calendar
import io.github.tfar.tohoop.feature.stats.resources.section_folder
import io.github.tfar.tohoop.feature.stats.resources.section_lists
import io.github.tfar.tohoop.feature.stats.resources.section_people
import io.github.tfar.tohoop.feature.stats.resources.section_tasks
import io.github.tfar.tohoop.feature.stats.resources.stats_empty
import io.github.tfar.tohoop.feature.stats.resources.stats_title
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import io.github.tfar.tohoop.core.ui.resources.Res as UiRes
import io.github.tfar.tohoop.core.ui.resources.action_back as uiBack

/** Statistics: people, lists, tasks and a calendar heat map (G6). [onBack] is null when not needed. */
@Composable
public fun StatsScreen(
    viewModel: StatsViewModel,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Scaffold(
        modifier = modifier,
        topBar = {
            ScreenHeader(
                title = stringResource(Res.string.stats_title),
                navigation = {
                    if (onBack !=
                        null
                    ) {
                        IconAction(UiRes.drawable.ic_arrow_back, stringResource(UiRes.string.uiBack), onBack)
                    }
                },
            )
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            StatsList(state, viewModel)
            state.newAward?.let { NewAwardBurst(it) }
        }
    }
    state.task?.let { TaskDetailDialog(it, viewModel::onCloseTask) }
}

@Composable
private fun StatsList(
    state: StatsUiState,
    viewModel: StatsViewModel,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        state.newAward?.let { award ->
            item(key = "award-${award.name}") {
                NewAwardBanner(award, { viewModel.onCelebrated(award) }, Modifier.itemMotion(this))
            }
        }
        // The period counts people, lists and tasks, so they follow the chips at once. The heat
        // map always covers the last 13 weeks and comes after them, under its own heading.
        item(key = "period") { PeriodChips(state.period, viewModel::onPeriod) }
        if (state.people.isEmpty()) {
            item(
                key = "empty",
            ) { Text(stringResource(Res.string.stats_empty), style = MaterialTheme.typography.bodyLarge) }
        } else {
            section("people", Res.string.section_people)
            items(state.people, key = { "p-" + it.key }) { BarRow(it, state.people.first().count, isPerson = true) }
            section("lists", Res.string.section_lists)
            items(state.lists, key = { "l-" + it.key }) { BarRow(it, state.lists.first().count, isPerson = false) }
        }
        if (state.tasks.isNotEmpty()) {
            section("tasks", Res.string.section_tasks)
            items(state.tasks, key = { "t-" + it.id.value }) { TaskCountRow(it) { viewModel.onOpenTask(it.id) } }
        }
        state.heatMap?.let { heatMap ->
            section("calendar", Res.string.section_calendar)
            item(key = "heatmap") { HeatMap(heatMap) }
        }
        timeSection(state.time, viewModel.time)
        awards(state)
        state.facts?.let { facts ->
            section("folder", Res.string.section_folder)
            item(key = "folder") { FolderFactsSection(facts, state.files) }
        }
    }
}

private fun LazyListScope.section(
    key: String,
    title: StringResource,
) {
    item(key = "h-$key") {
        Text(
            stringResource(title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(top = 12.dp).semantics { heading() },
        )
    }
}

@Composable
private fun PeriodChips(
    selected: StatsPeriod,
    onSelect: (StatsPeriod) -> Unit,
) {
    val labels =
        mapOf(
            StatsPeriod.WEEK to Res.string.period_week,
            StatsPeriod.MONTH to Res.string.period_month,
            StatsPeriod.YEAR to Res.string.period_year,
        )
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        StatsPeriod.entries.forEach { period ->
            FilterChip(
                selected = period == selected,
                onClick = { onSelect(period) },
                label = { Text(stringResource(labels.getValue(period))) },
            )
        }
    }
}
