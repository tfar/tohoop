package io.github.tfar.tohoop.feature.stats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.tfar.tohoop.core.model.Award
import io.github.tfar.tohoop.core.model.EarnedAward
import io.github.tfar.tohoop.core.ui.AppAlertDialog
import io.github.tfar.tohoop.core.ui.CelebrationBurst
import io.github.tfar.tohoop.core.ui.TaskStatsBlock
import io.github.tfar.tohoop.core.ui.durationText
import io.github.tfar.tohoop.core.ui.formatMedium
import io.github.tfar.tohoop.core.ui.label
import io.github.tfar.tohoop.core.ui.resources.award_new
import io.github.tfar.tohoop.core.ui.resources.awards_none
import io.github.tfar.tohoop.core.ui.resources.awards_title
import io.github.tfar.tohoop.core.ui.resources.my_awards_hint
import io.github.tfar.tohoop.core.ui.resources.my_awards_title
import io.github.tfar.tohoop.feature.stats.resources.Res
import io.github.tfar.tohoop.feature.stats.resources.stats_task_time
import io.github.tfar.tohoop.feature.stats.resources.stats_task_time_average
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Duration
import io.github.tfar.tohoop.core.ui.resources.Res as UiRes
import io.github.tfar.tohoop.core.ui.resources.action_close as uiClose

/** "Awards" for everyone and "My awards" only for me (ADR-0038 rule 3). */
internal fun LazyListScope.awards(state: StatsUiState) {
    item(key = "h-awards") { AwardHeading(stringResource(UiRes.string.awards_title)) }
    if (state.awards.isEmpty()) {
        item(key = "awards-none") { Text(stringResource(UiRes.string.awards_none)) }
    }
    items(state.awards, key = { "a-" + it.award.name }) { AwardRow(it) }
    item(key = "h-my-awards") {
        Column {
            AwardHeading(stringResource(UiRes.string.my_awards_title))
            Text(
                stringResource(UiRes.string.my_awards_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    if (state.myAwards.isEmpty()) {
        item(key = "my-awards-none") { Text(stringResource(UiRes.string.awards_none)) }
    }
    items(state.myAwards, key = { "m-" + it.award.name }) { AwardRow(it) }
}

@Composable
private fun AwardHeading(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(top = 12.dp).semantics { heading() },
    )
}

@Composable
private fun AwardRow(earned: EarnedAward) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Decorative: the award name says it.
        Text("🏅", modifier = Modifier.clearAndSetSemantics { })
        Column(Modifier.weight(1f)) {
            Text(stringResource(earned.award.label()), style = MaterialTheme.typography.bodyLarge)
            Text(
                earned.on.formatMedium(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** A new award: the milestone burst once, and its name for everyone, screen readers too (ADR-0023). */
@Composable
internal fun NewAward(
    award: Award,
    onDone: () -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        Surface(
            color = MaterialTheme.colorScheme.tertiaryContainer,
            shape = MaterialTheme.shapes.large,
            modifier =
                Modifier
                    .align(Alignment.TopCenter)
                    .padding(16.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
        ) {
            Text(
                stringResource(UiRes.string.award_new, stringResource(award.label())),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            )
        }
        CelebrationBurst(award.ordinal, null, {})
    }
    // The name stays long enough to read, also after the burst; then the next award may show.
    LaunchedEffect(award) {
        delay(SHOWN_MILLIS)
        onDone()
    }
}

private const val SHOWN_MILLIS = 3_000L

/** One repeating task's statistics, from "Per task" (ADR-0038 rule 1). */
@Composable
internal fun TaskDetailDialog(
    detail: TaskDetail,
    onClose: () -> Unit,
) {
    AppAlertDialog(
        onDismissRequest = onClose,
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(UiRes.string.uiClose)) } },
        title = { Text(detail.title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                with(detail.stats) {
                    TaskStatsBlock(
                        total = total,
                        currentStreak = streak.current,
                        bestStreak = streak.best,
                        recentOnTime = recentOnTime,
                        recentDue = recentDue,
                        averageDays = averageDays,
                        plannedDays = plannedDays,
                        people = detail.people.map { it.person to it.count },
                        days = heatMap,
                    )
                }
                // Tracked time of the chore (ADR-0053 rule 3).
                if (detail.time > Duration.ZERO) {
                    val time = durationText(detail.time)
                    Text(
                        detail.averageTime?.let {
                            stringResource(
                                Res.string.stats_task_time_average,
                                time,
                                durationText(it),
                            )
                        }
                            ?: stringResource(Res.string.stats_task_time, time),
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        },
    )
}
