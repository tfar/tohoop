package io.github.tfar.tohoop.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.tfar.tohoop.core.model.Award
import io.github.tfar.tohoop.core.model.HeatMapDay
import io.github.tfar.tohoop.core.model.PersonLabel
import io.github.tfar.tohoop.core.model.TaskHistory
import io.github.tfar.tohoop.core.ui.resources.Res
import io.github.tfar.tohoop.core.ui.resources.award_completions_100
import io.github.tfar.tohoop.core.ui.resources.award_completions_1000
import io.github.tfar.tohoop.core.ui.resources.award_completions_500
import io.github.tfar.tohoop.core.ui.resources.award_early_bird
import io.github.tfar.tohoop.core.ui.resources.award_first_completion
import io.github.tfar.tohoop.core.ui.resources.award_first_timed
import io.github.tfar.tohoop.core.ui.resources.award_first_together
import io.github.tfar.tohoop.core.ui.resources.award_hours_10
import io.github.tfar.tohoop.core.ui.resources.award_hours_100
import io.github.tfar.tohoop.core.ui.resources.award_hours_50
import io.github.tfar.tohoop.core.ui.resources.award_own_1000
import io.github.tfar.tohoop.core.ui.resources.award_own_250
import io.github.tfar.tohoop.core.ui.resources.award_own_50
import io.github.tfar.tohoop.core.ui.resources.award_own_hours_10
import io.github.tfar.tohoop.core.ui.resources.award_perfect_week
import io.github.tfar.tohoop.core.ui.resources.award_seven_days
import io.github.tfar.tohoop.core.ui.resources.award_streak_10
import io.github.tfar.tohoop.core.ui.resources.award_streak_25
import io.github.tfar.tohoop.core.ui.resources.award_top_month
import io.github.tfar.tohoop.core.ui.resources.award_top_week
import io.github.tfar.tohoop.core.ui.resources.streak_one
import io.github.tfar.tohoop.core.ui.resources.streak_other
import io.github.tfar.tohoop.core.ui.resources.task_stats_average
import io.github.tfar.tohoop.core.ui.resources.task_stats_best
import io.github.tfar.tohoop.core.ui.resources.task_stats_on_time
import io.github.tfar.tohoop.core.ui.resources.task_stats_people
import io.github.tfar.tohoop.core.ui.resources.task_stats_times_one
import io.github.tfar.tohoop.core.ui.resources.task_stats_times_other
import io.github.tfar.tohoop.core.ui.resources.task_stats_title
import io.github.tfar.tohoop.core.ui.resources.task_stats_total_one
import io.github.tfar.tohoop.core.ui.resources.task_stats_total_other
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/**
 * The on-time streak of a chore on its row, from [TaskHistory.SHOWN_STREAK] on (ADR-0038 rule 2).
 * The flame and number are short; screen readers hear the full text.
 */
@Composable
public fun StreakBadge(
    streak: Int,
    modifier: Modifier = Modifier,
) {
    if (streak < TaskHistory.SHOWN_STREAK) return
    val text = countText(streak, Res.string.streak_one, Res.string.streak_other)
    Text(
        "🔥 $streak",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.clearAndSetSemantics { contentDescription = text },
    )
}

/** Statistics of one repeating task (ADR-0038 rule 1): in the task editor and in Statistics. */
@Composable
public fun TaskStatsBlock(
    total: Int,
    currentStreak: Int,
    bestStreak: Int,
    recentOnTime: Int,
    recentDue: Int,
    averageDays: Double?,
    plannedDays: Double,
    people: List<Pair<PersonLabel, Int>>,
    days: List<HeatMapDay>,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            stringResource(Res.string.task_stats_title),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.semantics { heading() },
        )
        Text(countText(total, Res.string.task_stats_total_one, Res.string.task_stats_total_other))
        if (currentStreak > 0) Text(countText(currentStreak, Res.string.streak_one, Res.string.streak_other))
        if (bestStreak > currentStreak) Text(stringResource(Res.string.task_stats_best, bestStreak))
        if (recentDue > 0) Text(stringResource(Res.string.task_stats_on_time, recentOnTime, recentDue))
        averageDays?.let { Text(stringResource(Res.string.task_stats_average, it.days(), plannedDays.days())) }
        ActivityGrid(days)
        if (people.isNotEmpty()) {
            Text(stringResource(Res.string.task_stats_people), style = MaterialTheme.typography.titleSmall)
            people.forEach { (person, count) ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PersonName(person)
                    Text(countText(count, Res.string.task_stats_times_one, Res.string.task_stats_times_other))
                }
            }
        }
    }
}

/** "7" for whole days, else one decimal in the locale's format, for example "3,5". */
private fun Double.days(): String = if (this % 1.0 == 0.0) toInt().toString() else formatDecimal(1)

/**
 * A small 13-week grid of one task: a column per week, a row per weekday. Decorative: the texts
 * above carry the numbers, so screen readers skip it (AGENTS.md §8.2).
 */
@Composable
public fun ActivityGrid(days: List<HeatMapDay>) {
    val weeks = days.chunked(DAYS_PER_WEEK)
    Row(Modifier.clearAndSetSemantics { }, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        weeks.forEach { week ->
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                week.forEach { day ->
                    val color =
                        if (day.count >
                            0
                        ) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHighest
                        }
                    Box(Modifier.size(CELL).background(color, RoundedCornerShape(2.dp)))
                }
            }
        }
    }
}

/** The name of an award in the current language (ADR-0038 rule 3). */
public fun Award.label(): StringResource = checkNotNull(AWARD_LABELS[this]) { "No label for award $this" }

private val AWARD_LABELS: Map<Award, StringResource> =
    mapOf(
        Award.FIRST_TOGETHER to Res.string.award_first_together,
        Award.COMPLETIONS_100 to Res.string.award_completions_100,
        Award.COMPLETIONS_500 to Res.string.award_completions_500,
        Award.COMPLETIONS_1000 to Res.string.award_completions_1000,
        Award.PERFECT_WEEK to Res.string.award_perfect_week,
        Award.STREAK_10 to Res.string.award_streak_10,
        Award.STREAK_25 to Res.string.award_streak_25,
        Award.FIRST_COMPLETION to Res.string.award_first_completion,
        Award.OWN_50 to Res.string.award_own_50,
        Award.OWN_250 to Res.string.award_own_250,
        Award.OWN_1000 to Res.string.award_own_1000,
        Award.EARLY_BIRD to Res.string.award_early_bird,
        Award.SEVEN_DAYS to Res.string.award_seven_days,
        Award.HOURS_10 to Res.string.award_hours_10,
        Award.HOURS_50 to Res.string.award_hours_50,
        Award.HOURS_100 to Res.string.award_hours_100,
        Award.FIRST_TIMED to Res.string.award_first_timed,
        Award.OWN_HOURS_10 to Res.string.award_own_hours_10,
        Award.TOP_WEEK to Res.string.award_top_week,
        Award.TOP_MONTH to Res.string.award_top_month,
    )

private const val DAYS_PER_WEEK = 7
private val CELL = 8.dp
