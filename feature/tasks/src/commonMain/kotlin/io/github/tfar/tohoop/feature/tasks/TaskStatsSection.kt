package io.github.tfar.tohoop.feature.tasks

import androidx.compose.runtime.Composable
import io.github.tfar.tohoop.core.ui.TaskStatsBlock

/** The "Statistics" section of a repeating task in the editor (ADR-0038 rule 1). */
@Composable
internal fun TaskStatsSection(stats: TaskStatsUi) {
    TaskStatsBlock(
        total = stats.total,
        currentStreak = stats.currentStreak,
        bestStreak = stats.bestStreak,
        recentOnTime = stats.recentOnTime,
        recentDue = stats.recentDue,
        averageDays = stats.averageDays,
        plannedDays = stats.plannedDays,
        people = stats.people.map { it.person to it.count },
        days = stats.heatMap,
    )
}
